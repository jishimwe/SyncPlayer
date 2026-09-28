---
type: plan
feature: daily-driver
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/daily-driver
---

# Library metadata hygiene — plan (B5, issue #93)

> **Implemented.** #93 was rebuilt on `main` as `feat/93-library-hygiene-v2` and merged in
> `8419c39` (2026-09-26), with its pre-merge blockers fixed first — see
> [[library-hygiene-blockers-plan]] and [[library-hygiene-design]] for what actually shipped.

**Written**: 2026-09-10, against `c1a83c1`, on top of the reconciliation work
([[library-reconciliation-plan]], schema v10, `LibraryReconciler`). Sibling plan to that one;
it does not replace [[daily-driver-roadmap]] or [[status]].

**Revised**: 2026-09-12, against `42dbd28`, branch `feat/93-library-hygiene`. B12 (#129) was
diagnosed against the real device database — it added **Phase 2.5** and closed three of the four
open questions. All four are now closed; see [Decisions closed](#decisions-closed-2026-09-12).

> ### This is a handoff spec — Phases 1–5 only
>
> It is written to be executed by someone, or some agent, with **no access to the conversation that
> produced it**. Read `AGENTS.md` at the repo root before your first tool call.
>
> **Your scope is Phases 1, 2, 2.5, 3, 4 and 5.** Stop when Phase 5's gates pass, and report.
> **Phase 6 (UI) and Phase 7 (docs) are not yours** — they need design calls and a device COMPARE
> that no automated gate can make. Do not start them, do not scaffold for them, and do not write
> any `.md` file.
>
> **Each phase is its own commit**, and every phase ends with the four offline gates:
>
> ```
> .\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
> ```
>
> **Paste the gate output into your report at the end of every phase, including the unit-test
> count.** Not "the gates pass" — the actual output. A phase without pasted output is not done, and
> six phases reported as one block is not reviewable.
>
> If a phase's gates fail for a reason that looks unrelated to your change, **stop and ask** rather
> than working around it. If anything here is ambiguous or looks wrong, **stop and ask** — do not
> fill the gap with your own judgement, and do not write a competing plan. This document is the plan.
>
> **Before you start, read two sections near the end of this document in full**: [Do not
> touch](#do-not-touch), which is binding, and [Decisions closed](#decisions-closed-2026-09-12).
> Several things in this codebase look broken while you work on it and are deliberate; both
> sections exist so you do not spend a phase fixing one of them.

---

## Summary

A real 1,376-track library scanned from MediaStore contains junk the app currently has no way to
fix: an `<unknown>` artist tile covering 20 songs across 15 albums, the same artist split across
two scripts (`(G)I-DLE` / `(여자)아이들`), an album titled `-77.82x-78.29`, and a "Samsung" system
file that passes the `IS_MUSIC = 1` filter. None are scanner bugs — they are what the folder
actually contains — but a daily driver needs local, sync-visible overrides on top of MediaStore.

This plan adds three overrides, all local-first and synced, resolved in one read-only SQL view so
the Artists and Albums grids keep grouping and counting correctly:

1. **Artist alias merge** — `artist_alias(variant → canonical)`, folds a name wherever it appears
   in `artist` *or* `albumArtist`.
2. **Per-song hide** — `songs.hiddenAt`, a new column (it cannot reuse `deletedAt`; the reconciler
   clears that on every rescan). Album/artist detail get a "Hide all" that is just N row writes.
3. **Per-song tag override** — `song_override(songId → title?/artist?/albumArtist?/album?)`, the
   fix for the `<unknown>` songs and any mistag.

All three compose in a `songs_resolved` `@DatabaseView`: override applied first, then alias mapped
over the result, with `deletedAt = 0 AND hiddenAt = 0` in the view's own `WHERE`.

No new dependencies.

---

## Goals

- One `<unknown>` / mistagged song can be re-tagged locally; the change survives a rescan and syncs.
- Two artist-name variants can be merged into one canonical tile that shows the **summed** song and
  album counts, everywhere: Artists grid, `getArtistByName`, artist detail, `getAlbumsByArtist`,
  `getArtistCount`, `searchArtists`, and the library strip's `n of N`.
- One song (the Samsung file, a junk-album track) can be hidden and then disappears from **every**
  browse surface, search, and playlist contents — the same reach `deletedAt` has today.
- Every override participates in sync with last-write-wins semantics and an undo.
- A hidden or overridden song that is re-IDed by MediaStore keeps its hidden state and its override
  (the reconciler carries them across re-link, exactly as it carries `playCount` / `rating`).

## Non-goals

- **MediaStore writeback.** `MediaStore.createWriteRequest` + per-file consent is a separate,
  later decision (issue #93 says so explicitly). Everything here is a local override; the file on
  disk is never touched.
- **Album as a first-class editable entity.** Albums are keyed by MediaStore's `albumId`, which
  drives `getSongsByAlbum` and every album nav arg. Renaming an album *as an album* is out of
  scope; overriding a song's `album` string is in scope, and regroups the Albums grid via the
  view, but the `albumId` grouping key itself is untouched. The `-77.82x-78.29` album is handled
  by hide, or by overriding its tracks' `album`.
- **Automatic treatment of `<unknown>` / blank tags.** No "sink to the end" sort rule. `<unknown>`
  stays a normal tile at its alphabetical spot until the user re-tags or hides those songs. The
  override *is* the fix.
- **Rule-based hide** (hide-by-albumId, hide-by-pattern, glob). Hide is per-row only. A newly
  scanned track under a previously-hidden junk album will reappear and the user hides it too.
- **Refined UI.** This plan ships functional Material-3-default surfaces. The edit-tags sheet and
  the Settings management screen each get their own `.design/` canvas and screen-refinement pass
  as follow-up issues (see [Follow-up issues](#follow-up-issues)).
- **Alias chains.** `A → B` and `B → C` resolving transitively to `C`. Resolution is single-hop by
  design; the write path rejects an alias whose canonical is itself a variant, and vice-versa.
- No new `@Index` beyond what the two new tables need for their own PK / FK lookups.

---

## Decisions locked (2026-09-10)

Resolved interactively before this draft; recorded here so the plan review is about execution, not
re-litigation.

| # | Decision | Rationale |
|---|----------|-----------|
| D1 | **Option 2** — alias merge **+** hide **+** per-song tag override, all in this plan. | The tag override is what actually fixes the `<unknown>` songs; the issue's smaller recommendation left them for "later". |
| D2 | Resolution in a **SQL `@DatabaseView`** (`songs_resolved`), keyed by `songs.id`, that every read query retargets to. | Grouping, sorting and filtering happen in SQL (`GROUP BY albumArtist`, `sortedByLocale` inputs). A Kotlin resolution layer would move the library-wide `GROUP BY` and locale sort back onto the app side — the exact work PERF-A4 (#87) just moved off the main thread. |
| D3 | An alias remaps **both** `artist` and `albumArtist`, independently. | One alias row folds a name wherever it appears — a variant that is the track artist on a compilation whose album-artist is "Various Artists", *and* the ordinary case where both hold the same string. |
| D4 | Hide is **per-song rows** (`songs.hiddenAt`), with batch "Hide all" actions on album/artist detail that write each current track's row. No persistent rule. | Simplest correct model; syncs as one field per song; no second resolution join. |
| D5 | Sync shape: **fold** `hiddenAt` + 4 override columns into the existing per-fingerprint `FirestoreSongMetadata` doc; **new collection** `users/{uid}/artistAliases/{key}`. | Reuses the `lastModified`-keyed push/pull filter and `ConflictResolver`. One new sync branch (aliases), not three. |
| D6 | UI: **functional now, refine later.** Data + sync + working unstyled UI here; `.design` canvases and refinement passes are follow-up issues. | Consistent with how the project treats new surfaces, and it does not stall the data-layer work (the part that unblocks acceptance) behind a design cycle. |

---

## Data model

### New table — `artist_alias`

```kotlin
@Entity(tableName = "artist_alias")
data class ArtistAliasEntity(
    @PrimaryKey val variant: String,      // the name as it appears in songs.artist / .albumArtist
    val canonical: String,                // the name to show and group under
    val lastModified: Long = 0,           // LWW key for sync; bumped on every write
    val deletedAt: Long = 0,              // 0 = live; tombstone on un-merge, same shape as PlaylistEntity
)
```

- PK on `variant`: one variant maps to exactly one canonical, and a re-merge is an upsert.
- No FK to `songs` — a variant may name an artist not currently in the library (all their files
  deleted, then re-added later); the alias should still apply when they come back.
- `deletedAt` rather than a hard delete so an un-merge propagates (a hard-deleted row syncs as
  "absent", which pull cannot distinguish from "never existed on this device").

### New table — `song_override`

```kotlin
@Entity(
    tableName = "song_override",
    foreignKeys = [ForeignKey(
        entity = Song::class, parentColumns = ["id"], childColumns = ["songId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class SongOverrideEntity(
    @PrimaryKey val songId: Long,
    val title: String? = null,            // null = no override for this column → fall through to MediaStore
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val lastModified: Long = 0,
    val deletedAt: Long = 0,              // 0 = live; tombstone on "reset all fields"
)
```

- **Keyed by `songId`, not fingerprint.** A SQL join needs a stored column, and the fingerprint is
  a Kotlin computation over `(title, artist, album, duration)` — not a column. This matches how
  everything else in the codebase works: *local* identity is `songs.id`, *sync* identity is the
  fingerprint, and the reconciler repoints local ids on re-link. `song_override` joins:
  `LEFT JOIN song_override o ON o.songId = songs.id`.
- `ON DELETE CASCADE`: a hard-deleted `songs` row (the losing side of a re-link) takes its override
  with it. The reconciler repoints the override to the winning row *before* the delete (see
  [Reconciler interaction](#reconciler-interaction)), so CASCADE only ever fires on a row with no
  surviving replacement.
- A blank string entered in the edit sheet **clears** that field's override (writes `null`), it
  does not set a literally-empty tag. There is deliberately no way to force an empty title.

### New column — `songs.hiddenAt`

```kotlin
val hiddenAt: Long = 0                    // 0 = visible; epoch-ms when the user hid it
```

Added to `Song`. **Cannot reuse `deletedAt`**: `LibraryReconciler.reconcile` calls
`songDao.clearMissing(ids)` (`UPDATE songs SET firstMissedAt = 0, deletedAt = 0 …`) for every
stored id the scanner reports again — which is every hidden song, every scan. A user-hidden song
would silently un-hide on the next pull-to-refresh. `hiddenAt` is a separate column that no
reconciler path ever clears.

### New view — `songs_resolved`

```kotlin
@DatabaseView(
    """
    SELECT
        s.id                                            AS id,
        COALESCE(o.title,       s.title)                AS title,
        COALESCE(a2.canonical,  o.artist,      s.artist)      AS artist,
        COALESCE(a1.canonical,  o.albumArtist, s.albumArtist) AS albumArtist,
        COALESCE(o.album,       s.album)                AS album,
        s.albumId       AS albumId,
        s.duration      AS duration,
        s.trackNumber   AS trackNumber,
        s.disc          AS disc,
        s.year          AS year,
        s.dateAdded     AS dateAdded,
        s.contentUri    AS contentUri,
        s.albumArtUri   AS albumArtUri,
        s.displayName   AS displayName,
        s.playCount     AS playCount,
        s.rating        AS rating,
        s.lastPlayed    AS lastPlayed,
        s.lastModified  AS lastModified,
        s.deletedAt     AS deletedAt,
        s.firstMissedAt AS firstMissedAt,
        s.hiddenAt      AS hiddenAt
    FROM songs s
    LEFT JOIN song_override o
        ON o.songId = s.id AND o.deletedAt = 0
    LEFT JOIN artist_alias a1
        ON a1.variant = COALESCE(o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
    LEFT JOIN artist_alias a2
        ON a2.variant = COALESCE(o.artist, s.artist) AND a2.deletedAt = 0
    WHERE s.deletedAt = 0 AND s.hiddenAt = 0
    """,
    viewName = "songs_resolved",
)
data class SongResolved( … same 21 columns, mappable to `Song` … )
```

- The column list is **exactly** `songs`' columns, same names and types, so `SELECT * FROM
  songs_resolved` still maps to the `Song` entity and Room's compile-time view validation passes.
- **Composition order**: `song_override` first (`o.*`), then `artist_alias` over the coalesced
  result (`a1.variant = COALESCE(o.albumArtist, s.albumArtist)`). So overriding a song's artist to
  a name that itself has an alias resolves through both hops. Tested.
- The view carries `deletedAt = 0 AND hiddenAt = 0`, so retargeted queries **drop** their own
  `WHERE deletedAt = 0` clause rather than repeating it.
- Room emits `SongResolved` as a distinct type. Options: (a) a thin `SongResolved.toSong()` and
  keep DAO return types as `SongResolved`, or (b) declare the view's row class *as* `Song` by
  matching every column — Room allows a `@DatabaseView` POJO to be the entity type if columns line
  up. **Prefer (b)**: zero call-site churn, DAO signatures stay `Flow<List<Song>>`. Confirm Room
  accepts `Song` (an `@Entity`) as a view projection in Phase 1; fall back to (a) + a mapper if not.

### Schema v11 + `MIGRATION_10_11`

```kotlin
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN hiddenAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS artist_alias (
                variant TEXT NOT NULL PRIMARY KEY,
                canonical TEXT NOT NULL,
                lastModified INTEGER NOT NULL DEFAULT 0,
                deletedAt INTEGER NOT NULL DEFAULT 0
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS song_override (
                songId INTEGER NOT NULL PRIMARY KEY,
                title TEXT, artist TEXT, albumArtist TEXT, album TEXT,
                lastModified INTEGER NOT NULL DEFAULT 0,
                deletedAt INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(songId) REFERENCES songs(id) ON DELETE CASCADE
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS index_song_override_songId ON song_override(songId)")
        db.execSQL("""
            CREATE VIEW songs_resolved AS SELECT … (the view SQL above, verbatim) …
        """)
    }
}
```

- The `ALTER TABLE … ADD COLUMN … DEFAULT 0` is metadata-only in SQLite — no row rewrite.
- Room generates `CREATE VIEW` DDL in the schema hash; the migration's `CREATE VIEW` text must
  match Room's generated text **exactly** or `MigrationTest` fails. Standard practice: write the
  migration, run the migration test, paste Room's expected DDL from the failure into the migration.
- `PRAGMA foreign_keys` must be ON for the CASCADE (Room enables it by default via
  `setForeignKeyConstraintsEnabled`, already the case for `PlaylistSongCrossRef`).

---

## Query migration — read sites retargeted to `songs_resolved`

The reconciliation work put `deletedAt = 0` on **23 `SongDao`**, **~6 `PlaylistDao`** and
**~5 `ListeningHistoryDao`** predicates. Every one of those is a *read* that must now see resolved
values, so every one retargets from `songs` → `songs_resolved` (and drops its now-redundant
`deletedAt = 0`, which the view supplies along with `hiddenAt = 0`).

| DAO | Retarget | Notes |
|-----|----------|-------|
| `SongDao` | `getSongById`, `getSongsByIds`, `getAllSongs`, `getSongCount`, `getAlbumCount`, `getArtistCount`, `getAllAlbums`, `getAllArtists`, `getArtistByName`, `getSongsByAlbum`, `getSongsByArtist`, `getFavoriteSongs`/`getSongsByMinRating`, `getMostPlayedSongs`, `getRating`, `searchSongs`, `searchAlbums`, `searchArtists`, `getAlbumsByArtist` | `FROM songs` → `FROM songs_resolved`. The correlated art subqueries inside `getAllArtists` / `searchArtists` (`SELECT albumArtUri FROM songs s2 WHERE s2.artist = songs.artist …`) point at `songs_resolved s2` too, so the art lookup keys on the **canonical** artist — correct. The `LEFT JOIN artist_images ai ON ai.artistName = songs.albumArtist` keys on the resolved (canonical) album-artist — correct, artist images are keyed by display name. |
| `SongDao` | `getAllSongsList` (sync push/pull) | **Retarget.** `push()` then stops uploading docs for hidden songs and uploads overridden values under the fingerprint of the *original* tags (fingerprint is computed from `songs`, not the view — see [Sync layer](#sync-layer)). `pull()`'s fingerprint map is built from live+visible rows. Both wanted. |
| `SongDao` | `getAllSongRowsIncludingDeleted` (reconciler) | **No change** — stays `FROM songs`, must see tombstones *and* hidden rows and raw tags. |
| `SongDao` | every `UPDATE` / `INSERT` (`insertAllIgnore`, `updateAudioMetadata`, `incrementPlayCount`, `setRating`, `applySyncDelta`, `markMissing`, `softDeleteSongs`, `clearMissing`, `deleteByIds`) | **No change** — writes always target the base table. Views are not writable. |
| `PlaylistDao` | `getSongsForPlaylist`, `getSongsForPlaylistList`, the two collage-art `LEFT JOIN songs … deletedAt = 0`, the `DISTINCT albumArtUri` subquery | `songs` → `songs_resolved`. A hidden song leaves its playlists' visible contents; its `PlaylistSongCrossRef` row stays (so an un-hide restores it in position). |
| `ListeningHistoryDao` | `getRecentlyPlayed`, `getRecentlyPlayedAlbums`, `getRecentlyPlayedArtists`, and the two art subqueries | `songs` → `songs_resolved`. History for a since-hidden song drops out of the History tab — consistent with a tombstone. |

**`n of N` strip.** `getSongCount` / `getAlbumCount` / `getArtistCount` retargeting to
`songs_resolved` means `N` excludes hidden songs and counts merged artists once. `getAllArtists`'s
`GROUP BY` on the resolved (aliased) `albumArtist` collapses variant tiles, and
`COUNT(DISTINCT albumId)` inside each group sums their albums. This is the acceptance criterion and
it falls out of the view for free — no Kotlin re-aggregation, no variant-expansion in
`getArtistByName` (which now matches `WHERE albumArtist = :canonical` against already-resolved
rows).

---

## Reconciler interaction

`LibraryReconciler` (schema v10) needs three additions, all in `relink()` and its callees:

1. **Carry `hiddenAt` across re-link.** A re-IDed hidden song is a fresh `songs` row inserted by
   the scanner with `hiddenAt = 0`; the old hidden row is about to be hard-deleted. Add to the
   per-match block in `relink()`:
   ```kotlin
   if (old.hiddenAt != 0L) songDao.setHiddenAt(new.id, old.hiddenAt)
   ```
   New DAO method `setHiddenAt(id, at)` — a bare `UPDATE songs SET hiddenAt = :at WHERE id = :id`,
   **no `lastModified` bump** here (a re-link already stamps `lastModified = now` via
   `applySyncDelta`).

2. **Repoint `song_override` across re-link.** Before `deleteByIds(relinkedOldIds)` runs (CASCADE
   would otherwise drop the override):
   ```kotlin
   songOverrideDao.repointSongId(old.id, new.id)   // UPDATE OR REPLACE song_override SET songId = :toId WHERE songId = :fromId
   ```
   `OR REPLACE` because the new row could already carry an override (rare: user edited the new file
   before the scan matched it). Old wins is fine — it is the row with history. Document the choice.

3. **Never clear `hiddenAt`.** `clearMissing` already only touches `firstMissedAt` and `deletedAt`
   — nothing to change, but add an explicit `LibraryReconcilerTest` case asserting a hidden song
   that goes missing and comes back is still hidden.

`audioMetadataEquals` and `writeProviderColumns` are **unchanged** — `hiddenAt` and the override
columns are user-owned, and are excluded from the provider-column compare for the same reason
`playCount` / `rating` already are.

---

## Sync layer

### `FirestoreSongMetadata` — five new fields (D5)

```kotlin
data class FirestoreSongMetadata(
    val playCount: Int = 0,
    val rating: Int = 0,
    val lastPlayed: Long = 0,
    val lastModified: Long = 0,
    // B5:
    val hiddenAt: Long = 0,
    val overrideTitle: String? = null,
    val overrideArtist: String? = null,
    val overrideAlbumArtist: String? = null,
    val overrideAlbum: String? = null,
)
```

- Document key is still `SongFingerprint.compute(title, artist, album, duration)` over the **base**
  `songs` tags, not the overridden ones — the override travels *with* the song it corrects, and a
  second device recomputes the same fingerprint from its own MediaStore scan. Overriding the
  artist does not move the doc.
- `push()` — `songsToSync` already filters `lastModified > lastSync`; `setHidden` / `setOverride`
  bump `songs.lastModified = now` (like `setRating`), so an edit is picked up. `pushSongMetadata`
  reads the override table for that `songId` and includes its fields.
- `pull()` — `ConflictResolver` gains `resolveOverride(local, localOverride, remote)`:
  - `hiddenAt`: last-write-wins by `lastModified` (a re-appearing file the other device hid should
    stay hidden here).
  - each override string: last-write-wins by `lastModified`; `null` remote + newer remote =
    "override cleared elsewhere" → delete the local override field.
  - returns a nullable `OverrideDelta`; `null` when nothing changed (mirrors
    `resolveSongMetadata`'s contract).
  - applied via new `SongOverrideDao.upsert(...)` / `SongDao.setHiddenAt(...)`, **not** through
    `applySyncDelta` (different tables).

### `artistAliases` — new collection

```
users/{uid}/artistAliases/{docId}
    variant: String          // stored for debuggability
    canonical: String
    lastModified: Long
    deletedAt: Long           // 0 = live
```

- `docId = sha1Hex(variant)` — a raw variant name can contain `/`, `.`, `#`, `[`, `]`, all
  illegal or awkward as Firestore doc ids. `variant` is duplicated into the doc body.
- `SyncOrchestrator`:
  - `push()` — new branch after playlists: `artistAliasDao.getModifiedSince(lastSync)` →
    `syncRepository.pushAlias(uid, alias)`.
  - `pull()` — new branch: `syncRepository.pullAllAliases(uid)` → for each, LWW on `lastModified`
    against the local row; remote `deletedAt > 0` and newer ⇒ local tombstone; remote live and
    newer ⇒ upsert. Reuse `ConflictResolver.remotePlaylistWins(local, remote)` (it is just
    `remote >= local` — rename to `remoteWins` or add an alias-specific twin; prefer the rename in
    a `refactor(sync)` prelude commit).
- `SyncRepository` / `SyncRepositoryImpl` gain `pushAlias`, `pullAllAliases`. `FakeSyncRepository`
  in `SyncOrchestratorTest` gains both.

### Sync consequences, accepted

- **A hidden song stops syncing its play count.** `getAllSongsList` filters `hiddenAt` (via the
  view), so `push()` no longer uploads metadata for a hidden song. Correct — you hid it — and
  symmetrical with how a tombstone behaves since #91. Un-hiding resumes it.
- **Fingerprint collision + override.** Two genuinely different tracks with identical
  `(title, artist, album, duration)` share a fingerprint; an override pushed for one is pulled onto
  the other on a second device. This is the *same* pre-existing exposure as `rating` sync (noted in
  [[library-reconciliation-design]]), not a new one, and `song_override` being keyed by local
  `songId` means it never happens *within* one device. Note it in the design doc; do not widen the
  key.
- **Alias where the canonical is not (yet) any album-artist on this device.** The `GROUP BY`
  produces a tile for the canonical string anyway; its counts are whatever variants *are* present.
  Fine.

---

## Repository, DAO and VM layer

| File | Change |
|------|--------|
| `model/Song.kt` | `+ hiddenAt: Long = 0`. No index. |
| `model/ArtistAliasEntity.kt` | **New.** |
| `model/SongOverrideEntity.kt` | **New.** |
| `model/SongResolved.kt` *(or reuse `Song`)* | **New** `@DatabaseView` POJO — see [the view](#new-view--songs_resolved). |
| `data/local/SyncPlayerDatabase.kt` | `version = 11`; `views = [SongResolved::class]` on `@Database` (or entity list if reusing `Song`); `entities += ArtistAliasEntity, SongOverrideEntity`; `MIGRATION_10_11`; `abstract fun artistAliasDao()`, `songOverrideDao()`. |
| `di/DatabaseModule.kt` | `.addMigrations(MIGRATION_10_11)`; provide the two new DAOs. |
| `data/local/SongDao.kt` | Retarget the 18 read queries (table above). `+ setHiddenAt(id, at)`, `+ setHidden(id, at, modifiedAt)` (bumps `lastModified`), `+ hideAllInAlbum(albumId, at, modifiedAt)`, `+ hideAllForArtist(name, at, modifiedAt)`, `+ getHiddenSongs(): Flow<List<Song>>` (reads base `songs WHERE hiddenAt != 0`). |
| `data/local/ArtistAliasDao.kt` | **New.** `upsert`, `tombstone(variant, at)`, `getAll(): Flow<List<ArtistAliasEntity>>`, `getModifiedSince(t)`, `getByCanonical(canonical)`. |
| `data/local/SongOverrideDao.kt` | **New.** `upsert`, `get(songId): Flow<SongOverrideEntity?>`, `tombstone(songId, at)`, `repointSongId(from, to)`, `getModifiedSince(t)`, `getAllLive(): Flow<List<SongOverrideEntity>>`. |
| `data/local/PlaylistDao.kt`, `ListeningHistoryDao.kt` | Retarget their `FROM songs` reads to `songs_resolved` (table above). |
| `data/LibraryReconciler.kt` | The three additions in [Reconciler interaction](#reconciler-interaction). Constructor gains `songOverrideDao`. |
| `data/SongRepository(Impl).kt` | New suspend fns: `setSongTagOverride(songId, title?, artist?, albumArtist?, album?)`, `clearSongTagOverride(songId)`, `hideSong(songId)` / `unhideSong(songId)`, `hideAlbum(albumId)` / `hideArtist(name)`, `mergeArtist(variant, canonical)` / `unmergeArtist(variant)`. New flows: `getArtistAliases()`, `getHiddenSongs()`, `getSongOverride(songId)`. All writes stamp `lastModified = System.currentTimeMillis()`. |
| `data/sync/FirestoreModels.kt` | Five fields on `FirestoreSongMetadata`; `FirestoreArtistAlias`. |
| `data/sync/ConflictResolver.kt` | `+ resolveOverride(...)`; rename `remotePlaylistWins` → `remoteWins` (prelude commit) or add `remoteAliasWins`. |
| `data/sync/SyncOrchestrator.kt`, `SyncRepository(Impl).kt` | Alias push/pull branch; override fields flow through the existing song-metadata branch. |
| `ui/shared/LibraryViewModel.kt` | No structural change — it consumes `getAllArtists()` etc., which now return resolved data. Add event handlers only if the merge/hide entry points live on the grid (they do not in v1 — see UI). |

**Why not a separate `LibraryHygieneRepository`.** The writes are all small mutations of the same
Room DB `SongRepositoryImpl` already owns, and there is no algorithm to isolate for testing the way
`LibraryReconciler` had one. `SongRepositoryImpl` is ~100 lines; +~10 one-line delegates keeps it
well under the cap. Revisit only if it approaches 250.

---

## UI (functional, unrefined — D6)

| Surface | Entry point | Behaviour |
|---------|-------------|-----------|
| **Edit tags** | Song overflow menu → "Edit tags"; also Now Playing overflow | `ModalBottomSheet`, four `OutlinedTextField`s (Title, Artist, Album artist, Album) pre-filled with the *resolved* values. Save → `setSongTagOverride`. A field left equal to the MediaStore value writes no override for that column; a cleared field clears its override. A "Reset to file tags" text button tombstones the whole override row. |
| **Merge artist** | Artist detail overflow → "Merge into…" | Opens a searchable artist picker (reuse the `SongPickerSheet` / `PlaylistPickerSheet` pattern). Picking a target writes `artist_alias(thisArtistName → targetName)`. After merge, navigating to either name lands on the canonical detail. |
| **Hide** | Song overflow → "Hide from library"; album detail & artist detail overflow → "Hide all tracks" | `hideSong` / `hideAlbum` / `hideArtist`. A `Snackbar` with "Undo" (calls `unhide*`). |
| **Manage** | Settings → new "Library hygiene" row → sub-screen | Two `LazyColumn` sections: **Merged artists** (`variant → canonical`, trailing "Unmerge") and **Hidden songs** (title — artist, trailing "Unhide"). Overrides are *not* listed in v1 (they are edited in place from the song); a "Tag edits" section is a follow-up. M3 defaults, no refinement. |

New strings in `res/values/strings.xml` (no hardcoded text). New `SettingsEvent` variants for the
navigation. New route `Screens.LibraryHygiene`.

---

## Follow-up issues

To file when this plan is approved (not part of it):

1. **`.design/` canvas + screen-refinement pass for the edit-tags sheet** — follows
   [[screen-refinement-prompt]]. The functional sheet from D6 is the starting point.
2. **Screen-refinement pass for the Settings → Library hygiene management screen.**
3. **B5-followup: per-song tag-edit list in the management screen** — a "Tag edits" section so a
   user can see and revert every override in one place, not only from the song.
4. **Decision issue: MediaStore tag writeback** — whether to ever push overrides to the file via
   `MediaStore.createWriteRequest`. Explicitly deferred by #93; kept visible.
5. **Consider sinking blank / `<unknown>` tiles in the grids** — declined for this plan (non-goal);
   file so the decision is recorded and reversible.

---

## Implementation phases

Each phase builds and ends with the four offline gates:

```bash
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

**Phase 1 — schema, view, entities, DAOs (behaviour-neutral).** `Song.hiddenAt`; the two entities;
the view POJO; `version = 11` + `MIGRATION_10_11`; `DatabaseModule` wiring; empty `ArtistAliasDao`
/ `SongOverrideDao` with their CRUD; `SyncPlayerDatabaseMigrationTest` gains `migration10To11`.
Nothing reads the view, no alias/override/hidden row can exist, so the app behaves exactly as
before. Confirm Room accepts the view POJO as `Song` (decision in [the view](#new-view--songs_resolved)).
**Gate**: all four + install over an existing v10 debug install.

**Phase 2 — retarget every read query to `songs_resolved` (behaviour-neutral).** All ~30 sites
across the three DAOs; drop the redundant `deletedAt = 0`. With no alias/override/hidden rows the
view is a pure pass-through, so behaviour is unchanged — which is what makes this large mechanical
diff safe to land alone. `FakeSongDao` in `SyncOrchestratorTest` updated to compile. **Gate**: all
four; spot-check Artists/Albums grids and artist detail on device against `main`.

**Phase 2.5 — change the album grouping key from `albumId` to the resolved `(album, albumArtist)`
(B12 / #129, behaviour-*changing*).** Kept separate from Phase 2 deliberately: Phase 2 is safe
precisely because it cannot change behaviour, and this can. Land it as its own commit, immediately
after.

*Evidence* — measured 2026-09-12 against the real device database (1,330 live songs, S22 Ultra):

| | |
|---|---|
| distinct `albumId` | **465** |
| distinct `(album, albumArtist)` | **436** |
| albums split across >1 `albumId` | **29 titles, 134 songs** (~10% of the library) |

`The Ultimate Collection` / `Michael Jackson` is one album under **three** `albumId`s, carrying
discs `{3}`, `{3,4}` and `{2,3}` — **overlapping**, so it is not a per-disc split. MediaStore
assigned the ids; the scanner is faithful. #91's re-ID fix cannot reach this.

*The merge-risk check was run and came back clean*: no `(album, albumArtist)` pair is two
genuinely different albums. The only collisions are disagreeing `year` values **within** one album
(`Parachutes` 1999/2000, `Loose` 2005/2006) — per-file tagging noise, and plausibly the very reason
MediaStore split them.

*What to do*: in the queries Phase 2 just retargeted, group albums on the **resolved** `album` +
`albumArtist` columns coming out of `songs_resolved`, not `s.albumId`. Grouping on the resolved
columns means an alias merge also collapses albums whose artist variants differ — that is intended.

*Album art*: `albumArtUri` is per-`albumId`, so a grouped album now has N candidates. Pick the one
from the row with the lowest `(disc, trackNumber)` so the choice is deterministic and stable across
rescans. Do **not** pull in B10 (the deprecated-thumbnail issue) — it is a separate issue.

*Tests*: extend `SongsResolvedViewTest` with a case that inserts one album under two `albumId`s and
asserts it surfaces as **one** album with the summed song count. Keep the existing `albumId`-based
assertions passing or update them deliberately — say which you changed and why.

**Gate**: all four, plus a device check that the Artists/Albums grids show **436**, not 465.

**Phase 3 — reconciler carries hidden + override across re-link.** The three additions in
[Reconciler interaction](#reconciler-interaction); `LibraryReconciler` constructor gains
`songOverrideDao`; new `LibraryReconcilerTest` cases (hidden survives miss→return, override
repointed on re-link, hidden not cleared on rescan). **Gate**: all four.

**Phase 4 — repository + DAO write methods.** `setSongTagOverride`, `hideSong`, `mergeArtist`, &c.,
each stamping `lastModified`. New `SongOverrideDaoTest`, `ArtistAliasDaoTest`, and a
`SongsResolvedViewTest` (the primary suite for D2/D3 — see [Test plan](#test-plan)). Still no UI.
**Gate**: all four.

**Phase 5 — sync.** `FirestoreSongMetadata` fields; `FirestoreArtistAlias`; `ConflictResolver
.resolveOverride` + the `remoteWins` rename; `SyncOrchestrator` / `SyncRepository` alias branch;
fakes updated. New `ConflictResolverTest` and `SyncOrchestratorTest` cases. **Gate**: all four.

**Phase 6 — UI.** Edit-tags sheet, merge picker, hide actions + snackbars, Settings → Library
hygiene screen and route, strings. Testable-composable pattern for each new `*ScreenContent`.
**Gate**: all four + `assembleDebug` confirmed (no test sees a restyle) + an install-and-drive
pass.

**Phase 7 — device acceptance + docs.** Walk the [acceptance list](#acceptance-walkthrough-on-device)
on the S22 Ultra. Write `library-hygiene-design.md`; tick B5 in [[daily-driver-roadmap]]; update
[[status]] (known-defects, test counts); file the [follow-up issues](#follow-up-issues). **Gate**:
all four + instrumented suite device-run (not component runs).

---

## Test plan

### `SongsResolvedViewTest` — new, instrumented, real in-memory Room

The primary suite for D2/D3. Insert base `songs`, `artist_alias`, `song_override` rows; assert what
the view returns.

- No alias, no override → view row equals base row (pass-through).
- `song_override.title` set → `title` is the override, other columns untouched.
- `song_override` with `deletedAt != 0` → ignored, base tags show.
- `artist_alias(V → C)` → a song with `artist = V` reads `artist = C`; a song with `albumArtist = V`
  reads `albumArtist = C`; a song with `V` in both reads `C` in both (D3).
- Alias with `deletedAt != 0` → ignored.
- **Nested**: `song_override.artist = X`, `artist_alias(X → Y)` → view reads `artist = Y`.
- `songs.hiddenAt != 0` → row absent from the view entirely.
- `songs.deletedAt != 0` → row absent.
- `getAllArtists` over two rows `artist/albumArtist = "(여자)아이들"` + alias to `"(G)I-DLE"`, plus
  three rows already `"(G)I-DLE"` → **one** `Artist`, `songCount = 5`, `albumCount` = distinct
  `albumId` across all five.
- `getArtistByName("(G)I-DLE")` after the merge → returns the row; `getSongsByArtist("(G)I-DLE")`
  → all five songs; `getArtistByName("(여자)아이들")` → `null` (the variant no longer groups).
- `getSongCount` / `getArtistCount` exclude hidden / count merged once.

### `SongOverrideDaoTest`, `ArtistAliasDaoTest` — new, instrumented

CRUD, tombstone, `getModifiedSince`, `repointSongId` (`OR REPLACE` semantics), PK-collision on
re-merge.

### `LibraryReconcilerTest` — additions

- A hidden song absent from one scan then present in the next: still `hiddenAt != 0` after.
- A song with an override, re-IDed (old id gone, new id inserted, same `relinkKey`): the override
  row now points at the new id; the old override row is gone.
- Re-link where **both** old and new carry an override: new row keeps the *old* override
  (`OR REPLACE`, old wins), documented.
- Hidden song re-IDed: `hiddenAt` value carried to the new row.
- Guard-tripped short scan: no hide/override state touched.

### `ConflictResolverTest` — additions

`resolveOverride`: each field LWW by `lastModified`; `null` remote + newer ⇒ clear local; equal
`lastModified` ⇒ no change; `hiddenAt` LWW. Alias: `remoteWins` truth table incl. tombstone-newer.

### `SyncOrchestratorTest` — additions

Override round-trip through the song-metadata branch; alias push (`getModifiedSince` filter) and
pull (create / update / tombstone); a hidden song is excluded from `push` (via `getAllSongsList`
→ view).

### `SyncPlayerDatabaseMigrationTest` — addition

`migration10To11`: v10 fixture DDL (v9 + `deletedAt`/`firstMissedAt`/`displayName` from
`MIGRATION_9_10`) → run `MIGRATION_10_11` → assert `hiddenAt` column, both tables, and the view
exist and a pre-existing row is intact.

### Unit suite (`testDebugUnitTest`)

- `sha1Hex(variant)` alias-key helper: stable, hex, collision-free over a sample set incl.
  non-Latin scripts and path characters.
- Any `LibraryHygieneViewModel` state logic for the management screen (Turbine).
- Edit-sheet "field equals file tag ⇒ no override written" logic if it lives in a pure function.

### Acceptance walkthrough on device (S22 Ultra, release build)

- [ ] Merge `(여자)아이들` into `(G)I-DLE`: Artists grid shows **one** tile; its song/album counts
      equal the sum; `n of N` strip artist count drops by one; both old names route to the
      canonical detail; `searchArtists("idle")` returns one row.
- [ ] Edit an `<unknown>` song's Artist to a real name: it leaves the `<unknown>` tile and appears
      under the real artist; `<unknown>`'s count drops by one.
- [ ] Hide the "Samsung" file: gone from Songs, its album, its artist, search, and any playlist it
      was in. Undo restores it in its playlist position.
- [ ] "Hide all tracks" on the `-77.82x-78.29` album: album tile disappears from the Albums grid.
- [ ] Pull-to-refresh (rescan): the merge, the override and the hide all survive.
- [ ] Sign in on a second device: all three appear after a sync; unmerge on device B propagates
      back to device A.
- [ ] Re-link path: rename a hidden file on disk, rescan — it is still hidden (play count re-linked
      too).

---

## Risks and mitigations

| Risk | Mitigation |
|------|------------|
| The view's two `artist_alias` joins + the `song_override` join defeat the `index_songs_albumId` / `index_songs_albumArtist` fast paths, regressing `getSongsByAlbum` / `getAllArtists` on the 1.3k library. | Measure `getAllArtists` and `getSongsByAlbum` wall-clock before Phase 2 and after, on-device, same library. `artist_alias` is tens of rows with a PK on `variant`; SQLite should inline the view and still use the base indices for `WHERE albumId = :id`. If a hot path regresses, add a covering index or special-case that one query back onto `songs` where no override/alias can affect its result (e.g. `getSongsByAlbum` — album membership is by `albumId`, unaffected by tag overrides; only the *displayed* title/artist need resolving, which can be a post-query Kotlin `.copy` for that one list). |
| Room's generated `CREATE VIEW` DDL not matching the migration's text ⇒ `MigrationTest` fails on every run. | Standard loop: write migration, run test, paste Room's expected DDL from the assertion message verbatim. Lock it with the `migration10To11` test. |
| `SELECT *` column order/type drift between `songs` and `songs_resolved`. | Room `@DatabaseView` validation is compile-time; enumerate all 21 columns explicitly with `AS` aliases (done in the draft SQL). CI `assembleDebug` catches any drift. |
| Reconciler forgetting to carry `hiddenAt` / repoint `song_override` on a future change to `relink()`. | Explicit `LibraryReconcilerTest` cases (Phase 3) that fail loudly; a comment in `relink()` pointing at this plan. |
| Alias chain / cycle (`A→B`, `B→A`, `A→B→C`). | Write path rejects: on `mergeArtist(variant, canonical)`, fail if `canonical` exists as a `variant` row, or if `variant` exists as a `canonical`. Resolution stays single-hop. Unit-tested. Document "no chains" in the design doc. |
| Fingerprint collision applies a synced override to the wrong track on device B. | Pre-existing class of exposure (same as `rating` sync — [[library-reconciliation-design]]). `song_override` keyed by local `songId` means it never happens within a device. Note, do not widen the key. |
| A hidden or overridden song is the currently-playing track / in the queue. | Same as a tombstone under #91 (decision Q2): the dangling id drops out on the next queue restore; `incrementPlayCount` on it is a no-op `UPDATE`, not a crash. No queue write in this plan. |
| CASCADE delete of `song_override` firing on a re-link before the repoint. | The repoint `UPDATE` runs *inside* `db.withTransaction { … }` before `deleteByIds`; ordering is explicit in `relink()`. Test covers it. |
| Migration adds a `CREATE VIEW`; a downgrade / fresh install path that skips migrations must still get the view. | Room creates views from `@DatabaseView` on fresh `create`, and runs migrations on upgrade — both paths covered. `fallbackToDestructiveMigration` is **not** set (confirmed in `DatabaseModule`), so there is no silent-wipe path to worry about. |

---

## Do not touch

Binding. Everything below is deliberate as it stands, and none of it is in scope:

- **Multi-artist collaboration strings.** `(G)I-DLE` has **five** variants on the device, not two:
  `(G)I-DLE` (28 songs), `(여자)아이들` (6), and three collaboration strings like
  `K/DA, (G)I-DLE, Wolftyla, Bea Miller, League of Legends`. A `variant → canonical` alias map
  **cannot** fix the latter — they need artist-string splitting, which is a separate feature and a
  separate issue. Alias-merge the two solo spellings; leave the collaboration strings alone. Do not
  invent a delimiter-splitting heuristic.
- **MediaStore writeback.** Issue #93 says so explicitly. Every override here is local; the file on
  disk is never touched. No `MediaStore.createWriteRequest`.
- **B10 — album art is the deprecated low-res thumbnail.** Phase 2.5 picks *which* art row wins;
  it does not change *what* the art is. Separate issue.
- **B11 — the scanner reads no path column.** It would have confirmed the folder hypothesis behind
  B12, and it is still worth doing, but not here. Do not add a path column.
- **S6 — one timestamp arbitrating independent fields.** This plan knowingly arbitrates `hiddenAt`
  and the four override fields with a single `lastModified`. That is a recorded, accepted
  limitation, not an oversight. Do not redesign the conflict resolution to fix it.
- **`Rating.FAVORITE` colliding with 5★** (#97) lives in the same DAOs you are editing. Leave it.
- **`fallbackToDestructiveMigration`** — never. `MIGRATION_10_11` is written explicitly.
- **Phase 6 and Phase 7**, per the scope banner at the top of this document.

## Decisions closed (2026-09-12)

The four questions below were open at plan review. All are now closed — implement them as written
rather than re-opening them.

1. **`getSongsByAlbum` under the view — retarget with the rest.** One uniform code path. If Phase 2
   or 2.5 shows a measurable scroll regression on the album detail screen, fall back to leaving it
   on `songs` and resolving the two display columns in Kotlin — and **say so**, with the
   measurement, rather than deciding silently.
2. **Merge entry point — out of scope.** It is a Phase 6 UI call and Phase 6 is not yours.
3. **"Hide all" persistence — accept N row writes, no `albumId` hide-rule.** B12 settles this: an
   `albumId`-keyed rule is unreliable by construction now, since one junk album can carry several
   ids, so the rule would miss most of its own target. A track rescanned under a junk album
   reappearing is accepted for v1.
4. **View POJO — `SongResolved` declares the view, DAOs return `Song`.** Room needs a class
   annotated `@DatabaseView` to create the view, so keep `SongResolved` for that and register it in
   `@Database(views = [...])`. But DAO methods keep returning `Song`: Room maps rows to any POJO by
   column name and does not require the return type to be the view class, and the view's columns
   are `songs`' columns exactly. That gives zero call-site churn **and** no mapper. **Confirm this
   compiles as Phase 1's first task**; if Room rejects it, fall back to `SongResolved.toSong()` and
   say that you did.

## Superseded — the original open questions

1. **`getSongsByAlbum` under the view.** Album membership is `albumId`, which no override touches —
   only the displayed title/artist need resolving. Retarget it to `songs_resolved` like the rest
   (uniform, one code path), or leave it on `songs` and resolve the two display columns in Kotlin
   for that one list (protects the hottest scroll query from the joins)? *Proposed: retarget with
   the rest; fall back to the Kotlin `.copy` only if Phase 2's measurement shows a regression.*
2. **Merge entry point.** Artist-detail overflow only for v1, or also a long-press on an Artists
   grid tile? *Proposed: overflow only; grid long-press is a refinement follow-up.*
3. **"Hide all" persistence.** Per D4 it is N row writes with no rule, so a track later scanned
   under the same junk `albumId` reappears. Acceptable for v1, or does the Samsung/system-file case
   justify a minimal `albumId` hide-rule after all? *Proposed: accept; revisit only if it recurs
   in practice.*
4. **`Song` as the view POJO vs a `SongResolved` + mapper.** Decided in Phase 1 against Room's
   actual behaviour. *Proposed: reuse `Song` if Room allows an `@Entity` as a `@DatabaseView`
   projection; otherwise `SongResolved` + `toSong()` and keep DAO return types as `Song` via the
   mapper.*

---

## Rollout

Feature branch `feat/93-library-hygiene` off `main`, in the worktree at
`C:\Users\ishim\AndroidStudioProjects\SyncPlayer-93-hygiene`. Confirm you are in that checkout on
that branch before your first edit — `git rev-parse --abbrev-ref HEAD` — and treat a working tree
full of changes you did not make as a stop-and-ask.

Phases 1, 2, 2.5, 3, 4 and 5 each a commit that passes the four gates — **that is the handoff
scope, and it ends there.** Phases 6 and 7 are done separately afterwards, and then one PR. No
feature flag — the overrides are inert until a user creates one, and Phases 1–2 are
behaviour-neutral by construction (2.5 is not, which is why it is split out).

`local.properties` and `app/google-services.json` are gitignored and have already been copied into
this worktree. They are required for the build; do not commit them.
Baseline-profile regen is **not** required (no new hot startup path; the view is only touched once
the library screen is opened, already covered by the existing profile's library-scroll segment) —
note it in the design doc and confirm on the Phase 7 device run.
