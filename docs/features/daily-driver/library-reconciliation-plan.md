---
type: plan
feature: daily-driver
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/daily-driver
---

# Library reconciliation — plan (B1 + B2, issues #91 and #92)

> **Implemented.** Merged via PR #121 (`5998ddd`), landing `LibraryReconciler`, the reconciliation
> DAO primitives, and refresh-time reconciliation in place of per-row upserting.

**Written**: 2026-09-07, against `2ad39ac`. Covers Phase B items **B1 (#91)** and **B2 (#92)** of
[[daily-driver-roadmap]] in one diff.

---

## Summary

`SongRepositoryImpl.refreshLibrary()` is two lines: scan MediaStore, `upsertSongs`. Everything
wrong with the library follows from that.

**#92 — the scan writes 1,376 rows it did not need to touch.** `SongDao.upsertSongs`
(`SongDao.kt:135`) is `insertAllIgnore(songs)` followed by `songs.forEach { updateAudioMetadata(…) }`
— one `UPDATE` per track, on every manual refresh and on every 24-hour resume check, including for
the overwhelming majority of rows where nothing changed. SQLite still rewrites the row and all five
of its indices when every column is byte-identical.

A plain Room `@Upsert` is **not** a safe substitute. `MediaStoreScanner` never populates
`rating`, `playCount`, `lastPlayed` or `lastModified`, so a scanned `Song` carries the data-class
defaults `0/0/0/0`. An unconditional upsert would clobber exactly the user data this app exists to
protect — which is why the `insertAllIgnore` + targeted-update shape exists in the first place.

**#91 — nothing ever removes a song row.** `SongDao.deleteAll()` is called from exactly two places
in the whole repo, both of them tests (`SongDaoTest.kt:200` and the `FakeSongDao` in
`SyncOrchestratorTest.kt:444`). No production path deletes a song, ever. Consequences, worst first:

1. **Duplicate albums.** When MediaStore re-IDs a file — a move, a rename, an SD remount, a
   re-index — the new `_ID` is inserted while the old row survives. `getAllAlbums` groups by
   `albumId`, so one album carrying two IDs renders as two tiles with disagreeing counts.
   [[status]] calls this "the worst; it makes the library look broken" and lists it as a defect
   with no known cause. This is almost certainly it.
2. **Dead tracks.** A file deleted from the phone stays in the library forever and fails on play.
3. **Stranded metadata.** Play counts and ratings sit on orphan rows, and `SyncOrchestrator.push`
   uploads Firestore documents for songs that no longer exist.

**Why one change.** Both fixes need the same computation: the scanned set diffed against the
stored set. Doing them separately means writing that diff twice and shipping the expensive version
first. One pass produces both the "update only what changed" answer (#92) and the "what
disappeared" answer (#91).

---

## Goals

- The scan becomes **authoritative**: what MediaStore reports is what the library shows.
- **Steady state ≈ zero writes.** A rescan of an unchanged library issues no `UPDATE` at all.
- A file **deleted** from the device leaves the library, after a grace period.
- A file **moved** (re-IDed) keeps its `playCount`, `rating` and `lastPlayed`, and keeps its
  playlist membership and listening history.
- **No album appears twice** on a real library.
- A **partial or failed scan can never destroy the library** — two independent protections.
- Every scan logs a **reconciliation summary** so the behaviour is observable on device.

## Non-goals

Each of these is deliberately excluded; do not fold any of them in.

- **No hard prune, no TTL purge.** Unmatched disappeared rows become tombstones and stay
  tombstones. The reasoning: tombstone growth is dominated by whole-library re-index events, and
  those are handled by re-link (which hard-deletes the matched old row immediately, see step 6).
  What is left is the ordinary deletion rate — tens of tracks a year — against a live-row count of
  ~1,400, which is where query cost actually starts to matter. A purge would add a retention
  policy, a clock dependency and a "how do I get my song back" failure mode to buy nothing
  measurable. It is a separate future issue if the tombstone count ever becomes visible.
- **No deletion-tombstone sync propagation.** `deletedAt` is stored and is sync-*visible* from day
  one (see [Sync-layer interactions](#sync-layer-interactions)), but this change does not push
  tombstones to Firestore or apply remote tombstones locally. The column shape must not preclude
  that later — and it does not, because it mirrors `PlaylistEntity.deletedAt` exactly.
- **No new indices.** `Song` already carries `@Index` on `albumId`, `artist`, `albumArtist`,
  `rating` and `playCount` (landed with `MIGRATION_8_9`). FTS4 for the leading-wildcard `LIKE`
  search stays with #89.
- **No disc/track work beyond the one-line gap this change closes.** #96 landed the `disc` column
  and `decodeDiscAndTrack`; the remaining `disc` fix here is incidental (see the note under
  [Affected files](#affected-files-and-new-methods)) and is not a re-open of #96.
- **No library-hygiene tooling** (B5 / #93): no artist-alias merge, no tag editing, no hide-a-file.
- **No WorkManager / background scan** (B6 / #94). The scan still runs from `HomeScreen`.

---

## The reconciliation algorithm

Ten decisions were taken before this plan was written; they are recorded inline where they apply.

### Vocabulary

| Term | Meaning |
|------|---------|
| **Provider-owned columns** | The 13 columns MediaStore is the authority for: `title`, `artist`, `albumArtist`, `album`, `albumId`, `duration`, `trackNumber`, `disc`, `year`, `dateAdded`, `contentUri`, `albumArtUri`, `displayName`. |
| **User-owned columns** | `playCount`, `rating`, `lastPlayed`, `lastModified`. Never written by a scan except during re-link. |
| **Live row** | `deletedAt = 0`. |
| **Tombstone** | `deletedAt > 0`. Invisible to every read query; still present for a future re-link. |
| **Miss streak** | A run of consecutive scans in which a stored id was absent. Started by stamping `firstMissedAt`, ended by clearing it. |

### Steps

**0 · Scan, outside the transaction.** `mediaStoreScanner.scanSongs()` already runs on
`Dispatchers.IO` and takes ~hundreds of ms on a 1,376-track library. It must not hold a write
transaction open. It returns `List<Song>` with user-owned columns at their defaults.

**1 · Load stored rows, including tombstones.** One `SELECT * FROM songs` (no `deletedAt` filter —
tombstones are re-link candidates and their miss streaks may need clearing). ~1,400 rows, one
query, well under a frame's worth of work off the main thread.

**2 · Guard check (decision 3a — the cheap protection).**

```
if (scanned.isEmpty() || scanned.size < storedLive.size * MIN_SCAN_RATIO)   // MIN_SCAN_RATIO = 0.5
```

When the guard trips, run the insert and update-if-changed branches **only** and skip the entire
missing/re-link/soft-delete branch, then log at `logW`. A revoked permission, an unmounted SD card
or a MediaStore re-index in progress all present as a short scan, and none of them is evidence that
the user deleted anything. Note the asymmetry: inserts still happen, because a short scan can never
be evidence *against* a file it did report.

**3 · Diff.** Key both sides by `id` (the MediaStore `_ID`, which is the `songs` primary key).

- `scanned.id ∉ stored` → **insert** (`insertAllIgnore`, one batched statement).
- `scanned.id ∈ stored` and `stored.audioMetadataEquals(scanned)` → **unchanged**, write nothing.
  This is the #92 fix: on a settled library this branch takes every row.
- `scanned.id ∈ stored` and differs → **update-if-changed**: `updateAudioMetadata(…)` for that row
  only. Also clears any miss streak and resurrects a tombstone (`firstMissedAt = 0, deletedAt = 0`)
  — a row that reappears is alive again.
- `scanned.id ∈ stored`, unchanged, but carrying a miss streak or a tombstone → **clear** the
  streak / resurrect. This is the only write an otherwise-unchanged row can attract.
- `stored.id ∉ scanned` and the row is live → **disappeared**, feeds steps 4 and 5.

**4 · Strict 1:1 re-link (decisions 5, 6, 7).** Build a match key for every disappeared row and
every row inserted in step 3. Re-link fires **only** where exactly one disappeared row and exactly
one newly-inserted row share a key. Any N:M on either side — two disappeared rows with the same
key, or one disappeared row matching two new rows — produces **no re-link at all**; those
disappeared rows simply fall through to step 5.

The match key is **tags + filename**, not `SongFingerprint` alone:

```
relinkKey = SongFingerprint.compute(title, artist, album, duration) + "|" + displayName.lowercase()
```

`SongFingerprint` is documented to collide on identical tags at the same 2-second duration bucket —
which is exactly what a duplicated file or two pressings of one track look like. Adding the
filename makes those cases distinguishable and so makes a false 1:1 match much rarer. When either
side's `displayName` is blank (a row stored before this migration, see
[Schema changes](#schema-changes)), fall back to the fingerprint alone — still under the same
strict-1:1 rule, so a blank-name ambiguity produces no re-link rather than a wrong one.

On a successful re-link, inside the same transaction:

1. `applySyncDelta(newId, old.playCount, old.rating, old.lastPlayed, modifiedAt = now)` — the
   existing DAO method already writes exactly these four columns; reuse it rather than adding a
   near-identical `applyRelink`.
2. `listeningHistoryDao.repointSongId(oldId, newId)`.
3. `playlistDao.repointSongId(oldId, newId)`.
4. **Hard-delete the old row** (decision 6). Its user data and both child tables have already been
   moved, so nothing is orphaned and the child tables stay clean without any FK-cascade work. This
   is also what keeps tombstone growth bounded: a whole-library re-index produces re-links, not
   1,376 tombstones.

`queue.songId` is **not** repointed (Q2, resolved): a re-IDed track that is currently queued drops
from the queue on the next restore. Queue coherence — the Room table and the DataStore mirror both
— is left to A7/#90, which is rewriting that persistence path end to end. See R6.

**5 · Soft-delete with grace, for unmatched disappeared rows (decisions 3b, 8).** Never delete on
first miss — removable and transient storage routinely drops out for a scan or two.

- `firstMissedAt == 0` → stamp it with `now`. No other change; the row stays live and visible.
- `firstMissedAt != 0 && now - firstMissedAt >= MISS_GRACE_MS` (24 h) → `deletedAt = now`,
  `lastModified = now`. The row leaves every read query.
- Otherwise → leave it alone; the streak continues.

One column carries both halves of "2 consecutive misses **and** ~24 hours" (decision 8's
`missCount` vs `firstMissedAt` choice, resolved in favour of `firstMissedAt`): the stamp is set on
miss #1, so any scan that clears the elapsed threshold is necessarily miss #2 or later.
`missCount` would not do this. The app's real scan cadence is "once per `HomeScreen` composition
plus manual refresh" — a user who pulls-to-refresh twice in ten seconds with the SD card out would
hit `missCount >= 2` immediately and get no grace at all, while `firstMissedAt` correctly measures
how long the file has actually been gone.

**6 · Summary log (decision 9).** One line per scan:

```
reconcile: scanned=1376 stored=1376 inserted=0 updated=0 unchanged=1376 relinked=0
           missing=0 softDeleted=0 skippedByGuard=false tookMs=41
```

`logD` on the normal path, `logW` when the guard trips. The same counts are returned as a
`ReconcileSummary` value so tests assert on data rather than on log output.

### Pseudocode

```kotlin
suspend fun reconcile(scanned: List<Song>, now: Long): ReconcileSummary {
    val stored = songDao.getAllSongRowsIncludingDeleted()          // one SELECT, outside-ish
    val storedById = stored.associateBy { it.id }
    val liveCount = stored.count { it.deletedAt == 0L }
    val guardTripped = scanned.isEmpty() || scanned.size < liveCount * MIN_SCAN_RATIO

    val toInsert = mutableListOf<Song>()
    val toUpdate = mutableListOf<Song>()
    val toClearMiss = mutableListOf<Long>()
    var unchanged = 0

    for (s in scanned) {
        val existing = storedById[s.id]
        when {
            existing == null -> toInsert += s
            !existing.audioMetadataEquals(s) -> toUpdate += s          // #92: only real diffs
            else -> unchanged++
        }
        if (existing != null && (existing.firstMissedAt != 0L || existing.deletedAt != 0L)) {
            toClearMiss += s.id                                         // seen again -> alive
        }
    }

    val scannedIds = scanned.mapTo(HashSet()) { it.id }
    val disappeared =
        if (guardTripped) emptyList()
        else stored.filter { it.deletedAt == 0L && it.id !in scannedIds }

    db.withTransaction {
        songDao.insertAllIgnore(toInsert)
        toUpdate.forEach { songDao.updateAudioMetadata(/* 13 provider columns */) }
        songDao.clearMissing(toClearMiss.chunkedIds())

        // strict 1:1 only -- any N:M on either side means no re-link
        val newByKey = toInsert.groupBy { it.relinkKey() }
        val goneByKey = disappeared.groupBy { it.relinkKey() }
        val relinked = mutableListOf<Long>()                            // old ids, hard-deleted

        for ((key, gone) in goneByKey) {
            val candidates = newByKey[key] ?: continue
            if (gone.size != 1 || candidates.size != 1) continue        // decision 5
            val old = gone.single(); val new = candidates.single()
            songDao.applySyncDelta(new.id, old.playCount, old.rating, old.lastPlayed, now)
            listeningHistoryDao.repointSongId(old.id, new.id)
            playlistDao.repointSongId(old.id, new.id)
            relinked += old.id
        }
        songDao.deleteByIds(relinked.chunkedIds())                      // decision 6

        val unmatched = disappeared.filter { it.id !in relinked }
        val firstMiss  = unmatched.filter { it.firstMissedAt == 0L }.map { it.id }
        val expired    = unmatched.filter {
            it.firstMissedAt != 0L && now - it.firstMissedAt >= MISS_GRACE_MS
        }.map { it.id }
        songDao.markMissing(firstMiss.chunkedIds(), now)                // decision 8
        songDao.softDeleteSongs(expired.chunkedIds(), now)              // decision 3b
    }
    return ReconcileSummary(...).also { it.log(guardTripped) }          // decision 9
}
```

`chunkedIds()` stands for chunking every `IN (:ids)` binding at 500 — see
[Risks](#risks-and-mitigations), R7.

---

## Schema changes

`SyncPlayerDatabase` goes **version 9 → 10** with a new `MIGRATION_9_10`. Three columns, all
`ALTER TABLE … ADD COLUMN` with defaults, all legal in SQLite (which cannot
`ALTER TABLE ADD CONSTRAINT`, but does not need to here — no FK work, per decisions 4 and 6).

| Column | Type | Default | Purpose |
|--------|------|---------|---------|
| `deletedAt` | `INTEGER NOT NULL` | `0` | Tombstone marker. `0` = live. Same shape and semantics as `PlaylistEntity.deletedAt`, which is the soft-delete precedent in this database (`MIGRATION_5_6`). |
| `firstMissedAt` | `INTEGER NOT NULL` | `0` | Start of the current miss streak. `0` = not currently missing. |
| `displayName` | `TEXT NOT NULL` | `''` | MediaStore `DISPLAY_NAME` — the filename. The other half of the re-link match key. |

**`displayName` is a genuine addition to decision 7, confirmed on 2026-09-07** (see
[Resolved questions](#resolved-questions), Q1). Decision 7 said the key is "the `contentUri`
basename plus the fingerprint inputs" — but `contentUri` is
`content://media/external/audio/media/<id>`, built by the scanner from the id itself
(`MediaStoreScanner.kt:85-90`). Its basename **is** the MediaStore `_ID`, so it changes precisely
when a re-ID happens and carries no filename at all. Getting the intended "tags + filename" key
requires projecting `MediaStore.Audio.Media.DISPLAY_NAME` in the scanner and storing it, because
the key must be computable for a *disappeared* row from the database alone.

Note `RELATIVE_PATH` is deliberately not used: a **move** changes the path, and a move is exactly
the case re-link exists to handle. The filename alone is the stable part.

```kotlin
val MIGRATION_9_10 =
    object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE songs ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE songs ADD COLUMN firstMissedAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE songs ADD COLUMN displayName TEXT NOT NULL DEFAULT ''")
        }
    }
```

Wired in `DatabaseModule.kt` alongside the existing chain:

```kotlin
    .addMigrations(MIGRATION_8_9)
    .addMigrations(MIGRATION_9_10)
```

**Expected one-time cost.** Every pre-migration row backfills `displayName = ''`, so the first scan
after the upgrade sees 1,376 rows whose provider columns differ and issues 1,376 updates — once.
Every scan after that is the steady-state zero. This is worth stating in the design doc so the
first post-upgrade measurement is not mistaken for a regression.

### Every query that needs `deletedAt = 0`

Enumerated from the files, not from memory. **28 sites** across three DAOs.

#### `data/local/SongDao.kt` — 19 read queries

| # | Line | Method | Change |
|---|------|--------|--------|
| 1 | 15 | `getSongById` | `WHERE id = :id AND deletedAt = 0` — see Q3 |
| 2 | 18 | `getSongsByIds` | `WHERE id IN (:idList) AND deletedAt = 0` |
| 3 | 21 | `getAllSongs` | `WHERE deletedAt = 0 ORDER BY title ASC` |
| 4 | 24 | `getAllSongsList` | `WHERE deletedAt = 0` — this is `SyncOrchestrator`'s call site; see [Sync](#sync-layer-interactions). A second, unfiltered `getAllSongRowsIncludingDeleted()` is added for the reconciler. |
| 5 | 28 | `getSongCount` | `WHERE deletedAt = 0` |
| 6 | 32 | `getAlbumCount` | `WHERE deletedAt = 0` |
| 7 | 36 | `getArtistCount` | `WHERE deletedAt = 0` |
| 8 | 39 | `getAllAlbums` | `WHERE deletedAt = 0` before `GROUP BY albumId` |
| 9 | 49 | `getAllArtists` | `WHERE deletedAt = 0` on the outer `FROM songs` **and** `AND s2.deletedAt = 0` inside the correlated art subquery (line 53) |
| 10 | 63 | `getArtistByName` | `WHERE albumArtist = :name AND deletedAt = 0`, plus the same subquery fix (line 67) |
| 11 | 78 | `getSongsByAlbum` | `WHERE albumId = :albumId AND deletedAt = 0` |
| 12 | 81 | `getSongsByArtist` | **`WHERE (artist = :artist OR albumArtist = :artist) AND deletedAt = 0`** — the existing `OR` must be parenthesised or the predicate binds to the second disjunct only |
| 13 | 180 | `getSongsByMinRating` | `WHERE rating >= :minRating AND deletedAt = 0` (also serves `getFavoriteSongs`, line 178) |
| 14 | 183 | `getMostPlayedSongs` | `WHERE playCount > 0 AND deletedAt = 0` |
| 15 | 186 | `getRating` | `WHERE id = :songId AND deletedAt = 0` — see Q3 |
| 16 | 207 | `searchSongs` | **`WHERE deletedAt = 0 AND (title LIKE … OR artist LIKE … OR album LIKE …)`** — same `OR`-grouping hazard |
| 17 | 218 | `searchAlbums` | **`WHERE deletedAt = 0 AND (album LIKE … OR artist LIKE …)`** |
| 18 | 237 | `searchArtists` | `WHERE deletedAt = 0 AND albumArtist LIKE …`, plus the subquery fix (line 241) |
| 19 | 252 | `getAlbumsByArtist` | **`WHERE (artist = :artist OR albumArtist = :artist) AND deletedAt = 0`** |

Writes deliberately **not** filtered: `insertAll` (87), `insertAllIgnore` (91), `deleteAll` (94),
`updateAudioMetadata` (97), `incrementPlayCount` (156), `setRating` (171), `applySyncDelta` (189).
A play or a rating landing on a row that a scan has just tombstoned should still record; if the
file comes back, step 3 resurrects the row with that data intact.

#### `data/local/PlaylistDao.kt` — 6 sites

| # | Line | Method | Change |
|---|------|--------|--------|
| 20 | 65 | `getSongsForPlaylist` | `AND songs.deletedAt = 0` |
| 21 | 98 | `getSongsForPlaylistList` | `AND songs.deletedAt = 0` |
| 22 | 108 | `getArtUrisForPlaylist` | `AND s.deletedAt = 0` |
| 23 | 127 | `getAllPlaylistsWithCount` | **The predicate goes in the `LEFT JOIN … ON` clause, not `WHERE`** — in a `WHERE` it degrades the `LEFT JOIN` to an inner join and empty playlists vanish from the list. Also change `COUNT(ps.songId)` → `COUNT(s.id)` so the count counts live songs rather than cross-refs. |
| 24 | 142 | `getPlaylistByIdWithCount` | Same two changes |
| 25 | 75 | `getSongCountForPlaylist` | Counts `playlist_songs` rows only, so it will disagree with the now-filtered list. Join `songs` and filter, or it becomes a new inconsistency. |

#### `data/local/ListeningHistoryDao.kt` — 3 sites

| # | Line | Method | Change |
|---|------|--------|--------|
| 26 | 25 | `getRecentlyPlayed` | `WHERE songs.deletedAt = 0` |
| 27 | 48 | `getRecentlyPlayedAlbums` | `WHERE s.deletedAt = 0`, plus `AND s2.deletedAt = 0` in the art subquery (line 52) |
| 28 | 70 | `getRecentlyPlayedArtists` | `WHERE s.deletedAt = 0`, plus `AND s2.deletedAt = 0` in the art subquery (line 76) |

`getHistorySince` (39) does not touch `songs` — no change. `QueueDao` has no join to `songs` and
is **not touched** by this change (Q2, resolved — queue coherence is #90's).

---

## Affected files and new methods

| File | Change |
|------|--------|
| `app/src/main/java/com/jpishimwe/syncplayer/model/Song.kt` | Add `deletedAt: Long = 0`, `firstMissedAt: Long = 0`, `displayName: String = ""`. Add `fun Song.audioMetadataEquals(other: Song): Boolean` over the 13 provider-owned columns, and `fun Song.relinkKey(): String`. No new `@Index` (non-goal). |
| `.../data/MediaStoreScanner.kt` | Project `MediaStore.Audio.Media.DISPLAY_NAME`; populate `displayName` on each scanned `Song`. Nothing else changes — `decodeDiscAndTrack` and the `IS_MUSIC = 1` filter stay as they are. |
| `.../data/local/SyncPlayerDatabase.kt` | `version = 10`; add `MIGRATION_9_10`. |
| `.../di/DatabaseModule.kt` | `.addMigrations(MIGRATION_9_10)` after line 40. |
| `.../data/local/SongDao.kt` | The 19 predicates above. `updateAudioMetadata` grows from 11 to **13** columns (`disc`, `displayName`). **New**: `getAllSongRowsIncludingDeleted()`, `deleteByIds(ids)`, `markMissing(ids, at)`, `softDeleteSongs(ids, at)`, `clearMissing(ids)`. **Removed**: `upsertSongs` — the reconciler replaces it and it is the exact thing #92 flags. |
| `.../data/local/PlaylistDao.kt` | The 6 changes above. **New**: `repointSongId(fromId, toId)` → `UPDATE playlist_songs SET songId = :toId WHERE songId = :fromId`. |
| `.../data/local/ListeningHistoryDao.kt` | The 3 changes above. **New**: `repointSongId(fromId, toId)`. |
| `.../data/local/QueueDao.kt` | **No change** (Q2, resolved — queue coherence is deferred to A7/#90). |
| `.../data/LibraryReconciler.kt` | **New file.** `@Inject constructor(db, songDao, listeningHistoryDao, playlistDao)`, one public `suspend fun reconcile(scanned: List<Song>, now: Long = System.currentTimeMillis()): ReconcileSummary`. Holds `MIN_SCAN_RATIO`, `MISS_GRACE_MS`, `ID_CHUNK`. Also declares `data class ReconcileSummary`. |
| `.../data/SongRepositoryImpl.kt` | `refreshLibrary()` becomes `reconciler.reconcile(mediaStoreScanner.scanSongs())`. Add `LibraryReconciler` to the constructor. The scan stays outside the transaction. |
| `app/src/test/java/.../data/sync/SyncOrchestratorTest.kt` | `FakeSongDao` (line ~406) implements `SongDao` directly — every new/removed DAO method is a compile error there until updated. Drop `upsertSongs`, add the five new overrides. |
| `app/src/androidTest/java/.../data/local/SongDaoTest.kt` | Drop the two `upsertSongs_*` cases (lines 205-230); add the tombstone/filter cases listed in the [test plan](#test-plan). `testSong` helper (line ~463) gains `displayName`. |
| `app/src/androidTest/java/.../data/local/SyncPlayerDatabaseMigrationTest.kt` | Add a `migration9To10_*` case. The v9 DDL fixture is the existing `V8_SONGS_DDL` plus `disc`. |

**Why a separate `LibraryReconciler` rather than growing `SongRepositoryImpl`.** Two reasons, both
project rules. The reconciler is ~150 lines; `SongRepositoryImpl` is 100 today and the 300-line cap
would be in reach immediately — and unlike `PlayerRepositoryImpl` (the documented exception in
`CLAUDE.md`), there is a clean seam here. More importantly it makes the algorithm **directly
testable**: a test hands it a `List<Song>` and asserts on the returned `ReconcileSummary` and on
real Room state, with no `MediaStoreScanner` stub and no `ContentResolver` anywhere.

**Incidental fix worth naming.** `updateAudioMetadata` writes 11 columns and `disc` is not among
them (`SongDao.kt:97-127`), while `insertAllIgnore` ignores rows that already exist. So after
`MIGRATION_8_9` backfilled every existing row to `disc = 1`, **no scan can ever correct it** — a
multi-disc album on an existing install is wrong permanently, and only a fresh install gets it
right. Adding `disc` to the compare set and to the `UPDATE` closes that as a side effect of the
diff. This is not a re-open of #96; it is the one line #96 left behind.

---

## Sync-layer interactions

**Fingerprints survive a re-ID, so re-link does not orphan anything remote.**
`SongFingerprint.compute(title, artist, album, durationMs)` reads only tags and duration — no id,
no URI. A re-linked row computes the same fingerprint the old row did, so the Firestore document at
`users/{userId}/songs/{fingerprint}` continues to be the right document. Nothing needs migrating
remotely.

**Reconciliation silently fixes an existing pull bug.** `SyncOrchestrator.pull()` builds
`allSongs.associateBy { fingerprint }` (`SyncOrchestrator.kt:153`). Two duplicate rows for one
track share a fingerprint, so `associateBy` keeps one and drops the other — today, one of every
duplicate pair never receives pulled metadata at all. Removing the duplicates removes the
collision.

**`lastModified = now` on re-link, and what LWW does with it.** Setting `lastModified` to the
re-link time is required: without it the merged row's `lastModified` is the old row's, which may
predate `lastSyncTime`, and `push()`'s filter
(`it.lastModified > lastSync || (lastSync == 0L && it.lastModified == 0L)`,
`SyncOrchestrator.kt:114-118`) would never send it. The consequence to accept:
`ConflictResolver.resolveSongMetadata` resolves `rating` by last-write-wins, so a freshly stamped
local row beats any remote rating written since the last sync. `playCount` and `lastPlayed` are
max-wins and lose nothing. The exposure is therefore a *rating* set on another device inside the
window between the last sync and the re-link — narrow, and the alternative (carrying the old
`lastModified` forward) silently drops the re-linked data from sync entirely. Accept it and note it
in the design doc.

**`deletedAt` is sync-visible from day one (decision 10).** `getAllSongsList()` gains
`WHERE deletedAt = 0`, which changes `SyncOrchestrator` in both directions and both are what we
want:

- `push()` (line 100) stops uploading Firestore documents for songs that no longer exist. That is
  #91's third consequence, fixed for free.
- `pull()` (line 152) builds its fingerprint map from live rows only, so a tombstone cannot receive
  a remote delta and cannot be resurrected by sync behind the reconciler's back. Resurrection stays
  the scanner's job, which is the single source of truth for existence.

The column shape does not preclude the later tombstone-propagation work: `Long` epoch ms with `0`
meaning live is exactly `PlaylistEntity.deletedAt`, whose Firestore counterpart
(`FirestoreModels.kt`) already documents the "always written as a non-null `Long`, 0 for live"
invariant. Adding `deletedAt` to `FirestoreSongMetadata` later is a field addition, not a migration.

---

## Implementation phases

Each phase builds and each phase ends with the four offline gates. Windows shell — `.\gradlew.bat`,
never `./gradlew`, and the `--tests` filter flag does not work in this setup, so the whole unit
suite runs every time.

```bash
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

**Phase 0 — branch and baseline measurement.** Branch off `main`. *Before* changing anything,
instrument `refreshLibrary()` with a `System.nanoTime` span and record three cold-start scans and
three back-to-back manual refreshes on the S22 Ultra's 1,376-track library. This is the "before"
half of #92's acceptance criterion and it cannot be recovered later.
**Gate**: `assembleDebug` only (measurement build).

**Phase 1 — schema.** `Song` gains three fields; `MediaStoreScanner` projects `DISPLAY_NAME`;
`SyncPlayerDatabase` → `version = 10` with `MIGRATION_9_10`; `DatabaseModule` wires it;
`SyncPlayerDatabaseMigrationTest` gains its case. Nothing reads the new columns yet, so the app
behaves exactly as before. **Gate**: all four, plus install over an existing debug install to
confirm the migration runs and does not wipe.

**Phase 2 — query predicates.** All 28 sites. `updateAudioMetadata` grows to 13 columns.
`getAllSongsList` gains its filter and `getAllSongRowsIncludingDeleted` is added. `FakeSongDao` in
`SyncOrchestratorTest` is updated to compile. No row is ever tombstoned yet, so every predicate is
trivially true and behaviour is unchanged — which is exactly what makes this a safe phase to land
on its own. **Gate**: all four.

**Phase 3 — DAO primitives.** `deleteByIds`, `markMissing`, `softDeleteSongs`, `clearMissing`, and
`repointSongId` on `PlaylistDao` and `ListeningHistoryDao` (not `QueueDao` — Q2). Still
unreferenced by production code; covered by new `SongDaoTest` / `PlaylistDaoTest` /
`ListeningHistoryDaoTest` cases. **Gate**: all four.

**Phase 4 — the reconciler, unwired.** `Song.audioMetadataEquals`, `Song.relinkKey`,
`ReconcileSummary`, `LibraryReconciler`. `refreshLibrary()` still calls `upsertSongs`. The full
`LibraryReconcilerTest` suite lands here and passes against a real in-memory Room database.
**Gate**: all four.

**Phase 5 — wire it in.** `SongRepositoryImpl.refreshLibrary()` switches to the reconciler; delete
`SongDao.upsertSongs` and its two `SongDaoTest` cases and the `FakeSongDao` override. This is the
first phase where behaviour changes on device. **Gate**: all four, plus an install-and-drive pass.

**Phase 6 — measurement and acceptance.** Re-run the Phase 0 measurements. Walk the acceptance
list below on the device. **Gate**: all four, and the instrumented suite device-run on the S22
Ultra, not component runs.

**Phase 7 — docs.** `docs/features/daily-driver/library-reconciliation-design.md` recording what
was actually built; tick B1/B2 in [[daily-driver-roadmap]]; update [[status]]'s known-defects list
(the duplicate-albums entry, and the stale disc-encoded entry — #96 has in fact landed) and its
test counts.

---

## Test plan

### `LibraryReconcilerTest` — new, instrumented, real in-memory Room

The primary suite. The reconciler takes a `List<Song>` directly, so no MediaStore, no
`ContentResolver` and no scanner fake is needed. `now` is passed in, so the grace period is
testable without a clock abstraction.

| Case | Asserts |
|------|---------|
| `unchangedScan_writesNothingAndCountsAllUnchanged` | `summary.unchanged == n`, `updated == 0`, `inserted == 0`; every row's `lastModified` is untouched |
| `changedTitle_updatesOnlyThatRow` | `updated == 1`; the other rows' `lastModified` unchanged |
| `newFile_isInsertedWithDefaultUserMetadata` | `inserted == 1`, `rating == 0`, `playCount == 0` |
| `scanPreservesRatingPlayCountAndLastPlayed` | #92's acceptance criterion, on the changed *and* unchanged paths |
| `discAndDisplayNameAreUpdatedOnAnExistingRow` | The latent `disc` gap — a stored row at `disc = 1` scanned as `disc = 2` ends at 2 |
| `missingFile_isNotDeletedOnFirstMiss` | Row still live; `firstMissedAt != 0`; `softDeleted == 0` |
| `missingFile_isSoftDeletedAfterGracePeriod` | Second reconcile at `now + 25h` → `deletedAt != 0`, gone from `getAllSongs` |
| `missingFile_reappearingClearsTheMissStreak` | `firstMissedAt == 0`, still live |
| `softDeletedFile_reappearing_isResurrected` | `deletedAt == 0`, visible again, `playCount` intact |
| `reIdedFile_relinksPlayCountRatingAndLastPlayed` | #91's "a moved file keeps its play count" criterion |
| `reIdedFile_relink_hardDeletesTheOldRow` | Old id absent from `getAllSongRowsIncludingDeleted` — not a tombstone (decision 6) |
| `reIdedFile_relink_repointsHistoryAndPlaylistMembership` | History and `playlist_songs` rows now carry the new id; no duplicate membership |
| `relink_requiresStrictOneToOne_twoGoneOneNew_doesNotRelink` | Both old rows soft-delete on schedule; new row keeps default metadata (decision 5) |
| `relink_requiresStrictOneToOne_oneGoneTwoNew_doesNotRelink` | Same, from the other side |
| `relink_distinguishesIdenticalTagsByFilename` | Two tracks sharing a fingerprint but not a filename re-link correctly — the reason for decision 7 |
| `relink_fallsBackToFingerprintWhenDisplayNameIsBlank` | Pre-migration rows can still re-link, still strictly |
| `relink_setsLastModifiedToNow` | The sync consequence above |
| `emptyScan_skipsTheMissingBranchEntirely` | `skippedByGuard`, nothing tombstoned (decision 3a) |
| `scanBelowHalfTheStoredCount_skipsMissingBranchButStillInserts` | Guard is one-sided |
| `duplicateAlbum_collapsesToOneAfterReconcile` | The #91 headline: `getAllAlbums` returns one tile |
| `summaryCountsMatchTheWorkDone` | Every counter, on a mixed scan |

### `SongDaoTest` — additions to the existing instrumented file

`getAllSongs_excludesSoftDeletedRows`, `getAllAlbums_excludesSoftDeletedRows`,
`getAlbumCount_agreesWithGetAllAlbumsAfterSoftDelete`, `getSongsByAlbum_excludesSoftDeletedRows`,
`getSongsByArtist_excludesSoftDeleted_andStillMatchesEitherArtistColumn` (the `OR`-precedence
regression), `searchSongs_excludesSoftDeletedRows_andStillMatchesAnyField`,
`getAllSongsList_excludesSoftDeleted_whileReconcileVariantIncludesThem`,
`softDeleteSongs_setsDeletedAtAndLastModified`, `clearMissing_resurrectsATombstone`,
`deleteByIds_removesOnlyTheGivenRows`, `updateAudioMetadata_writesDiscAndDisplayName`.
The `testSong` helper gains `displayName`. The two `upsertSongs_*` cases are removed with the
method.

Note the standing constraint: `SongDaoTest` is instrumented against real SQLite and **cannot**
assert "N `UPDATE` statements were issued". Every #92 claim here is tested as observable state
(`summary.updated`, untouched `lastModified`) and measured for real on the device.

### `PlaylistDaoTest` / `ListeningHistoryDaoTest`

`getSongsForPlaylist_excludesSoftDeletedSongs`;
`getAllPlaylistsWithCount_countsOnlyLiveSongs_andStillReturnsEmptyPlaylists` (the `ON`-vs-`WHERE`
regression — this one is easy to get wrong and invisible until a playlist disappears);
`repointSongId_movesMembership`. `ListeningHistoryDaoTest` is a **new file**:
`getRecentlyPlayed_excludesSoftDeletedSongs`, `repointSongId_movesHistory`.

### Unit suite (`testDebugUnitTest`) — pure Kotlin, no Android

`SongAudioMetadataEqualsTest`: `equal_whenAllThirteenProviderColumnsMatch`,
`ignoresPlayCountRatingLastPlayedAndLastModified`, and one parameterised case per provider column
proving each difference is detected — that table is the whole correctness of the "unchanged"
branch, and a forgotten column there means silently stale metadata forever.
`SongRelinkKeyTest`: `keyCombinesFingerprintAndLowercasedFilename`,
`identicalTagsDifferentFilenamesProduceDifferentKeys`, `blankDisplayNameFallsBackToFingerprint`.

### `SyncPlayerDatabaseMigrationTest`

`migration9To10_addsThreeColumnsWithDefaults_andPreservesUserMetadata`: build the table at its v9
shape (the existing `V8_SONGS_DDL` plus `disc`), insert a row with a rating and a play count, run
`MIGRATION_9_10`, assert `deletedAt == 0`, `firstMissedAt == 0`, `displayName == ""` and that
`rating` / `playCount` survived. Same `PRAGMA`-based approach the existing 8→9 case uses, since
`exportSchema = false` means there are no schema assets for `MigrationTestHelper`.

### On-device measurement (#92's acceptance)

`assembleDebug` alone does not verify this and no test in the suite can see it. On the S22 Ultra
with the 1,376-track library:

1. Three cold-start `refreshLibrary()` spans on `main` (Phase 0) and three on the branch.
2. Three back-to-back manual refreshes on each — this is the steady-state number that should
   collapse, since the second refresh on the branch should report `updated=0 unchanged=1376`.
3. The first post-migration scan reported separately; it is expected to be a full 1,376-row update
   because of the `displayName` backfill, and must not be averaged into the "after" figure.

Record the table in the design doc, in the same shape as A1's before/after in
[[daily-driver-roadmap]].

### Acceptance walkthrough on device (#91)

- Delete a file from the phone → still present after the next scan, gone after the grace period.
- Move a file to another folder → one row, play count and rating intact, history and playlist
  membership intact.
- Scroll the Albums tab → no album appears twice.
- Open a playlist containing a tombstoned song → the row is gone, the playlist opens, the count
  matches the visible rows, nothing crashes.
- Revoke the audio permission, refresh → guard trips, `logW` line, library intact.

---

## Risks and mitigations

**R1 · Fingerprint + filename can still collide.** Two genuinely different files with identical
tags, the same duration bucket and the same filename would key identically. Mitigated by
strict 1:1 (decision 5): a collision produces two candidates on one side, which suppresses the
re-link entirely rather than mis-assigning. The failure mode is a *missed* re-link — lost play
counts on a moved file — never a wrong one. That is the correct direction to fail in.

**R2 · Guard threshold wrong in either direction.** Too aggressive (50% too high) and a user who
genuinely deletes most of their library gets a permanently blocked prune, silently. Too lax and a
half-completed MediaStore re-index starts tombstoning. Mitigations: the guard only ever suppresses
*deletions*, never inserts or updates, so the blocked case is "stale rows persist" — the status quo
— not data loss; and every trip logs at `logW` with both counts, so a repeated trip is visible on
device. A future "rebuild library" action is the escape hatch if it ever bites; it is not needed to
ship.

**R3 · Grace period vs a genuinely fast delete-then-play.** A user who deletes a file and
immediately taps it in the library still gets the failure they get today: a 24-hour window in which
the row is live but the file is gone. This change does not make it worse, and the playback error
path already exists (`PlaybackErrorMapper`). Shortening the grace to make this window smaller
directly trades against the removable-storage protection that motivates the grace in the first
place — 24 hours is the right side of that trade for a phone.

**R4 · Migration on a large existing database.** Three `ALTER TABLE ADD COLUMN` statements with
constant defaults are metadata-only in SQLite — they do not rewrite rows — so the migration itself
is fast regardless of table size. The cost lands on the *first scan* afterwards (1,376 updates for
the `displayName` backfill), inside one transaction, off the main thread. Verified by installing
over a real existing debug database in Phase 1, not only against a synthetic fixture.

**R5 · `withTransaction` and dispatchers.** `androidx.room.withTransaction` (available —
`room-ktx` is already a dependency, `app/build.gradle.kts:105`) confines its block to Room's own
transaction dispatcher and will deadlock if the block suspends on unrelated work that needs the
same thread. The rule this plan enforces: **the scan is outside**, and nothing inside the block
does I/O other than DAO calls. No `Dispatchers.IO` switch inside, no `scanSongs()`, no
`ContentResolver`.

**R6 · Re-link while the user is mid-playback on that track.** The transaction repoints
`listening_history` and `playlist_songs` from the old id to the new one and hard-deletes the old
row. It deliberately does **not** touch `queue` (Q2), so the re-IDed track's stale id survives in
three places out of this transaction's reach: the Room `queue` table, the in-memory
`MediaController` queue (`PlayerRepositoryImpl` holds it with the old `mediaId`), and the DataStore
mirror that `PlayerRepositoryImpl.persistCurrentState()` writes on its own cadence. Practical
consequence: a scan that re-IDs the currently playing track leaves that track with a dangling id in
the queue — it drops out on the next queue restore, and the *next* `incrementPlayCount` for that
play lands on a deleted id (a no-op `UPDATE`, not a crash). Mitigation: accept and note it; running
the reconcile only when nothing plays is not enforceable today. This is A7/#90's to fix — it is
rewriting the queue-persistence path end to end and is the right place to make re-link and the
queue agree. Do not attempt to coordinate the two here.

**R7 · SQLite bound-variable limit.** `deleteByIds` / `markMissing` / `softDeleteSongs` /
`clearMissing` all bind `IN (:ids)`. Modern SQLite caps parameters at 32,766, older builds at 999,
and the guard-off path could hand a list of hundreds. Chunk every id list at 500 inside the
reconciler. Cheap, and it removes a device-dependent failure entirely.

**R8 · The `OR`-precedence and `LEFT JOIN`-placement traps.** Four of the 28 predicates
(`getSongsByArtist`, `searchSongs`, `searchAlbums`, `getAlbumsByArtist`) sit next to an existing
`OR` and are wrong unless the disjunction is parenthesised; two (`getAllPlaylistsWithCount`,
`getPlaylistByIdWithCount`) are wrong unless the predicate goes in `ON` rather than `WHERE`. All
six failures are silent — wrong rows, no error. Each has a named test case above; that is the
mitigation.

**R9 · Tombstones are invisible with no way to see them.** After this change a user has no UI
telling them a song was hidden, and no way to bring one back other than restoring the file. This is
accepted for this change (the alternative today is a broken-looking library) and is naturally
addressed by B5 / #93's library-hygiene tooling.

---

## Resolved questions

All five were walked and answered on 2026-09-07, before Phase 1. Recorded here with the decision.

**Q1 · `displayName` as a third new column — CONFIRMED, add it.** Decision 7 specified
"`contentUri` basename plus the fingerprint inputs", but `contentUri` is id-derived and carries no
filename (`MediaStoreScanner.kt:85-90`), so it cannot be implemented as written. The plan adds a
`displayName` column fed from `MediaStore.Audio.Media.DISPLAY_NAME`; the re-link key is
`SongFingerprint.compute(…) + "|" + displayName.lowercase()`, falling back to fingerprint-only
(still strict 1:1) when `displayName` is blank. Rejected: fingerprint-only matching — it collides
on identical tags at the same duration bucket, which is exactly what tag-dupes and re-rips look
like, and every collision suppresses a re-link. v10 is therefore three columns.

**Q2 · Re-link does NOT repoint `queue.songId` — deferred to A7/#90.** A re-IDed track that is
currently queued drops from the queue on the next restore, and the queue's DataStore mirror is out
of this transaction's reach anyway. #90 is rewriting the queue-persistence path end to end and owns
making re-link and the queue agree. `QueueDao` is untouched by this change; `LibraryReconciler`
does not take a `queueDao`. See R6.

**Q3 · `getSongById` and `getRating` DO filter tombstones — plan as written.** All 28 read queries
filter uniformly. A restored queue auto-drops tombstoned tracks. Accepted cost: a track tombstoned
while it is the current track shows a blank title and blank star rating in Now Playing until the
file returns — an edge of an edge (the file has been missing across 24h+ of scans yet is still
playing).

**Q4 · `SongDao.upsertSongs` is DELETED — plan as written.** Its one production caller is replaced
by the reconciler; its two `SongDaoTest` cases and the `FakeSongDao` override go with it, and its
behaviour is re-covered by `LibraryReconcilerTest`. No callable dead code carrying the #92 defect.

**Q5 · Grace period stays 24 h — mechanism understood.** Scans fire from `HomeScreen`'s
`LaunchedEffect(Unit)` and from `onAppResumed()`, but `LibraryViewModel` inits `lastScanTimestamp`
to `System.currentTimeMillis()` and never persists it (`LibraryViewModel.kt:123`), so the 24-hour
resume check effectively never fires — the app scans **once per process start** plus manual
refresh. A 24-hour grace therefore means "missing across ≥2 launches spanning at least a day",
which is the intent. Because `firstMissedAt` is a timestamp, the design stays correct if #94 later
adds a background scan (24 h then reads as "missed ~2 background scans"). The `lastScanTimestamp`
persistence gap itself belongs to B6 / #94.

---

## Rollout

Branch off `main` — the current working branch `refactor/77-home-params-tab-split` is unrelated and
must not carry this.

```bash
git checkout main && git pull
git checkout -b fix/91-library-reconciliation
```

One PR closing both **#91** and **#92**, with the phases above as separate commits so the schema,
the predicate sweep and the algorithm are reviewable apart and bisectable:

```
feat(db): add deletedAt, firstMissedAt and displayName to songs (v10)
fix(db): exclude soft-deleted songs from every read query
feat(db): add reconciliation DAO primitives
feat(library): add LibraryReconciler — diff, re-link, soft-delete
fix(library): reconcile on refresh instead of upserting every row
test(library): cover reconciliation, tombstone filtering and the 9→10 migration
docs(library): record the reconciliation design and measurements
```

Merge only with the four offline gates green, the instrumented suite device-run on the S22 Ultra,
and the on-device acceptance walkthrough complete — [[status]]'s standing rule is that a change
like this is not verified until it has run on the device.
