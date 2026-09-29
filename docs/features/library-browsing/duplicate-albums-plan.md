---
type: plan
feature: library-browsing
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/library-browsing
---

# Duplicate albums, the residual after #93: plan (#129, B12)

**Written**: 2026-09-28, against `origin/main` at `427a498`. The checkout was `refactor/list-row`,
so every file and line cited here was read from `origin/main`, not from the working tree.

Sources: issue #129 and its 2026-09-12 diagnosis comment, `04e8f04` ("group albums on (album,
albumArtist) over the summary view"), the #93 merge `8419c39` (schema v12), [[library-hygiene-plan]]
Phase 2.5, [[library-hygiene-design]] "Known limitations", and [[status]].

> **This is a handoff spec.** Stop and ask where something here looks wrong. Do not fill a gap
> with your own judgement, and do not start coding until the open questions are answered.

---

## Verdict: partly fixed

- **The reported symptom is fixed on `main`.** The Albums grid no longer shows three
  *The Ultimate Collection* tiles. `04e8f04` moved `album_summaries` onto `GROUP BY album,
  albumArtist`. The six rows the 2026-09-12 dump found share one resolved `(album,
  albumArtist)`, so they make one tile. The #93 upgrade install on the device showed the grid
  going from **465 to 436**, the exact number the diagnosis predicted. That title has not been
  checked by name on the device, though. Step 1 below does that.
- **The defect behind it is not fixed.** Album *identity* is still `albumId` in six places:
  playing a tile, queueing a tile, the now-playing indicator, the artist-detail album rows, the
  History albums facet, and Android Auto ordering. On the example album, tapping the tile's play
  button still plays **2 of the 6 songs**, which is the #129 bug in a different place.
- **The fix added one new hazard.** A tile's `id` is `MIN(albumId)`. When one `albumId` spans two
  groups, two tiles get the **same id**. `LibraryGrid` keys items on `album.id`, and a Compose
  lazy grid throws when a key repeats. [[library-hygiene-design]] records the override case of
  this as an accepted limitation. It misses that ordinary untagged compilations produce it too
  (§ (a).2).

---

## Context

### What the diagnosis established (issue comment, 2026-09-12)

The data had six live rows under three `albumId`s, with disjoint tracks and **disc 3 present under
all three ids**. That rules out the per-disc-folder theory, and also a re-link miss or expired
tombstones. Across the library, 465 distinct `albumId`s mapped to 436 distinct `(album,
albumArtist)` pairs, and 29 titles (134 songs) were split. The over-merge check found only
within-album `year` disagreements. The decision taken was to group on the resolved `(album,
albumArtist)`. That landed as #93 Phase 2.5, rebuilt as `04e8f04`.

### What `04e8f04` changed (all on `songs_resolved`, schema v12)

| Object | Now |
|---|---|
| `album_summaries` (`model/Album.kt`) | `GROUP BY album, albumArtist`; `id = MIN(albumId)`; art is the lowest `(disc, trackNumber, id)` member with art |
| `SongDao.getSongsByAlbum(albumId)` | `EXISTS` back to every row sharing the `(album, albumArtist)` of **any** row carrying `:albumId` |
| `SongDao.hideAllInAlbum(albumId, …)` | Same `EXISTS` shape |
| `LibrarySummaryDao.getAlbumCount` | Counts `(album, albumArtist)` groups |
| `searchAlbums`, `getAlbumsByArtist` | `EXISTS` keyed on the tile's `(name, artist)`, not `id IN` |
| `artist_summaries.albumCount` | `COUNT(DISTINCT album)` |

The **data layer** is consistent. What remains is in the layers that treat `Album.id` or
`Song.albumId` as "the album".

---

## (a) Does `(album, albumArtist)` merge the three, and where does it fail?

**It merges these three.** The six rows carry the same `album` and, since they now form a single
tile, the same `albumArtist`. Step 1 confirms both against the live DB. The key compares
case-sensitively and exactly (SQLite `BINARY` collation), after overrides and aliases are applied:
`album = COALESCE(o.album, s.album)`, `albumArtist = COALESCE(alias.canonical, o.albumArtist,
s.albumArtist)`.

It fails in four cases, two that split and two that merge:

1. **`albumArtist` differs within one album (split).** Examples are a stray tag like "Michael
   Jackson" against "Michael Jackson " or "michael jackson", and "feat." inside the album-artist
   tag. The grouping is exact, so each variant becomes its own tile. Artist aliases fix the
   artist side. Nothing folds case or whitespace in `album`. Step 1's Q6 measures this.
2. **Compilations without an `ALBUM_ARTIST` tag (split, and a crash risk).**
   `MediaStoreScanner` sets `albumArtist = ALBUM_ARTIST ?: ARTIST ?: "Unknown"`, so an untagged
   compilation gets its *per-track* artist as album artist. Grouped by `albumId` (before
   `04e8f04`) it was one tile. Grouped on the pair it becomes **one tile per track artist**, each
   "1 song", which is #129's symptom turned around. All those tiles share one MediaStore
   `albumId`, so they share `MIN(albumId)`. That gives **duplicate grid keys**, and
   `getSongsByAlbum(thatId)` returns the union of all of them. The device grid did not crash at
   436, which suggests the library has none today, but nothing guards against one arriving.
   (Hypothesis, unverified: MediaStore's album key uses the directory when `ALBUM_ARTIST` is
   absent, which would make this the *typical* compilation shape.) Q4 and Q7 measure it.
3. **Same title, same album artist, different releases (over-merge).** Examples are self-titled
   albums (Weezer's several *Weezer*, Peter Gabriel 1 to 4), a deluxe and a standard edition
   tagged alike, and two "Various Artists" *Greatest Hits* sets. These merge into one tile, and
   `albumId` used to keep them apart. **Several artists' *Greatest Hits* do *not* merge**, because
   `albumArtist` differs (Green Day's is one tile, Queen's another), unless case 4 applies.
4. **Untagged files (over-merge).** MediaStore reports the folder name as `ALBUM` and `<unknown>`
   as `ARTIST`, with `ALBUM_ARTIST` null. Untagged files in any two folders with the same name
   ("Music", "Download") collapse into one tile.

**Is there an over-merge risk now? Yes, but it is small, and it can be measured.** The
2026-09-12 check looked at `year` disagreements only. The stronger signal is **the same `(disc,
trackNumber)` holding two different titles within one group**, since one real album cannot have
two different "disc 1, track 1"s. Q5 lists these. An empty Q5 means no over-merge on this library.

---

## (b) Everything that still treats `albumId` as the album

Read from `origin/main`. **Bold** rows are defects.

| Consumer | Key used | Behaviour on a split album | Severity |
|---|---|---|---|
| **`ui/home/HomeEventHandler.kt` `albumSongs()` (used by `AlbumPlayPause`, `AlbumAddToQueue`, `AlbumAddToPlaylist`)** | `loaded.songs.filter { it.albumId == albumId }`, then `.sortedBy { trackNumber }` | The tile's play, queue and add-to-playlist actions cover **only the representative id's share**: 2 of 6 songs on the example. The sort ignores `disc`, so a merged multi-disc album interleaves its discs. | **High**. This is the #129 bug, still live. |
| **`HomeEventHandler` `AlbumPlayPause` toggle; `HomeScreenPager` / `ArtistDetailScreen` `currentAlbumId = currentSong?.albumId`; `AlbumsTabScreen` / `HistoryFacetItems` / `ArtistCatalogList` `album.id == currentAlbumId`** | Raw `albumId` of the current song against the tile's `MIN(albumId)` | The tile shows "playing" only when the current song sits under the lowest id. While "Beat It" plays, the tile shows idle, and its button **restarts** the album instead of pausing. | **High**. It shows on screen and changes behaviour. |
| **`ui/artistdetail/ArtistCatalogList.kt:69`** | `songs.filter { it.albumId == album.id }` | The row's duration covers only one id's share while `songCount` covers all six, so the two disagree. Add to queue and add to playlist are partial too, and sorted by `trackNumber` only. | **High**. |
| **`data/local/ListeningHistoryDao.getRecentlyPlayedAlbums`** | `GROUP BY s.albumId`, `id = s.albumId`, `name = s.album`, `artist = s.artist` | The History albums facet still shows **up to three** *Ultimate Collection* tiles. It also shows the per-track artist, which #158 had already settled should be `albumArtist` everywhere else. | **Medium**. Same symptom, different tab. |
| **`ui/components/LibraryGrid` keys (`AlbumsTabScreen` and `HistoryFacetItems`, `itemKey = { it.id }`); shared-element key `"album_art_${album.id}"`** | `MIN(albumId)` | A repeated id (§ (a).2, or an album override) makes the lazy grid throw on the duplicate key. Two tiles would also share one shared-element key. | **High when triggered.** It is a crash. |
| **`AlbumDetailScreen` / nav route `album_detail/{albumId}/{albumName}`** | Any member id, resolved to its group by `getSongsByAlbum` | Correct for the example. Wrong when an id spans two groups (the union is shown). The route also goes stale if a rescan re-IDs the representative while detail is open. | Medium. |
| **`service/MediaBrowseTree.kt`**: `albumNodeId(album.id)` → `getSongsByAlbum`; `getAlbumContext(songId)` → `getSongsByAlbum(song.albumId).sortedBy { trackNumber }` | Representative or member id | Membership is correct through the `EXISTS`. The re-sort by `trackNumber` alone **undoes the DAO's disc ordering**, so Android Auto plays a merged three-disc album interleaved. | Medium. |
| `SongDao.hideAllInAlbum` | Member id → group | Same union risk as detail. No UI reaches it yet (Phase 6). | Low. |
| `SongsTabScreen` / `FavoriteTabScreen` / `HistoryFacetItems` / `ArtistCatalogList` "Go to album" | `song.albumId` → detail | Correct via the `EXISTS`, but a member id does not match the tile's shared-element key, so there is no transition. That is harmless. | None. |
| Album art (`albumArtUri`) | `content://media/external/audio/albumart/{albumId}`, per song | Deterministic pick in the view (lowest disc and track with art). | None. B10 is separate. |
| Sync identity (`SongFingerprint`: title, artist, album, duration over **raw** rows; `SongSyncDao`) | No `albumId` | Unaffected. | None. |
| Playlists (`PlaylistDao`, M3U) | Song ids. `PlaylistCollage` uses `albumId` only as a cover tiebreak | Unaffected. | None. |
| Widget (`ui/widget/*`) | Per-song art URI, no album identity | Unaffected. | None. |
| `LibraryReconciler.relink` | `(title, artist, album, duration)` | Unaffected. | None. |

**So the remaining bug lives in the UI and service layers, not the DAO.** Every consumer that
compares `albumId`s or filters in Kotlin by `albumId` disagrees with the grid. The representative
`MIN(albumId)` also cannot represent a group, because one id can belong to two groups.

---

## (c) Device verification: do this first, before any code

This needs the **debug** build installed over the real library, so that `run-as` works. The
release build is not debuggable. Do this **before** any `connectedAndroidTest` run, because
instrumented tests uninstall the app and take the DB with it.

**Pull the three DB files one by one** with `exec-out ... cat`. Never `adb pull` a folder. Run this
from **Git Bash**: PowerShell's `>` re-encodes binary output and corrupts the file. Force-stop the
app first so the WAL is at rest and the three files agree.

```bash
D="$SCRATCH/db129"; mkdir -p "$D"          # any scratch dir outside the repo
adb shell am force-stop com.jpishimwe.syncplayer
adb shell run-as com.jpishimwe.syncplayer ls -l databases/
adb exec-out run-as com.jpishimwe.syncplayer cat databases/syncplayer.db     > "$D/syncplayer.db"
adb exec-out run-as com.jpishimwe.syncplayer cat databases/syncplayer.db-wal > "$D/syncplayer.db-wal"
adb exec-out run-as com.jpishimwe.syncplayer cat databases/syncplayer.db-shm > "$D/syncplayer.db-shm"
sqlite3 "$D/syncplayer.db" "PRAGMA user_version; PRAGMA integrity_check;"   # expect 12, ok
```

If `ls` shows no `-wal`, skip those two lines. Use a desktop `sqlite3` (3.35 or newer). The views
are stored in the DB, so `songs_resolved` and `album_summaries` can be queried directly.

```sql
.headers on
.mode column

-- Q1: the album itself, raw and resolved side by side
SELECT s.id, s.albumId, s.album, s.albumArtist, s.artist, s.disc, s.trackNumber,
       s.title, s.year, s.hiddenAt, s.deletedAt, s.firstMissedAt, s.displayName,
       r.album AS rAlbum, r.albumArtist AS rAlbumArtist
FROM songs s LEFT JOIN songs_resolved r ON r.id = s.id
WHERE s.album LIKE '%Ultimate Collection%'
ORDER BY s.albumArtist, s.disc, s.trackNumber;

-- Q2: the tile(s) it produces -- expect ONE row, songCount 6
SELECT * FROM album_summaries WHERE name LIKE '%Ultimate Collection%';

-- Q3: library totals -- expect 465 / 436 (or today's equivalents)
SELECT (SELECT COUNT(DISTINCT albumId) FROM songs_resolved WHERE hiddenAt = 0) AS ids,
       (SELECT COUNT(*) FROM album_summaries) AS tiles;

-- Q4: the crash hazard -- ids shared by two tiles. MUST be empty on today's build.
SELECT id, COUNT(*) AS tiles, GROUP_CONCAT(name || ' / ' || artist, ' ; ') AS which
FROM album_summaries GROUP BY id HAVING COUNT(*) > 1;

-- Q5: over-merge suspects -- one (disc, track) slot holding two different titles
SELECT album, albumArtist, disc, trackNumber, COUNT(*) AS n,
       GROUP_CONCAT(title, ' | ') AS titles, GROUP_CONCAT(DISTINCT albumId) AS ids
FROM songs_resolved WHERE hiddenAt = 0 AND trackNumber > 0
GROUP BY album, albumArtist, disc, trackNumber
HAVING COUNT(DISTINCT title) > 1;

-- Q6: near-miss splits -- groups that differ only by case/whitespace
SELECT lower(trim(album)) AS a, lower(trim(albumArtist)) AS aa,
       COUNT(DISTINCT album || char(31) || albumArtist) AS variants
FROM songs_resolved WHERE hiddenAt = 0
GROUP BY a, aa HAVING variants > 1;

-- Q7: one albumId spread over several album artists (untagged-compilation shape)
SELECT albumId, album, COUNT(DISTINCT albumArtist) AS artists,
       GROUP_CONCAT(DISTINCT albumArtist) AS which, COUNT(*) AS songs
FROM songs_resolved WHERE hiddenAt = 0
GROUP BY albumId HAVING COUNT(DISTINCT album || char(31) || albumArtist) > 1;
```

Reading the results:

| Result | Meaning |
|---|---|
| Q1: one `rAlbum`/`rAlbumArtist` across all rows, Q2: one tile with 6 songs | The grid half of #129 is fixed on the device. |
| Q1: `rAlbumArtist` differs between rows | Case (a).1. An alias or override fixes it; the grid is still split. |
| Q4 or Q7 non-empty | Case (a).2 is present. The grid can crash today, and Open question 2 must be answered before close. |
| Q5 non-empty | A real over-merge. Open question 3. |
| Q6 non-empty | Case or whitespace splits. Open question 4. |

Record the output in the issue before writing code.

### Results (2026-09-28)

**Run against the 2026-09-27 backup, not the live phone.** The phone had release build 1.1.0-1,
which is not debuggable, so `run-as` was refused. Installing a debug build would mean an
uninstall, which wipes the library. The backup (`SyncPlayer-backups/2026-09-27-pre-verify`) is the
same library at schema v12, and `integrity_check` returned ok. The queries ran on a scratch copy
through Python's `sqlite3` (3.50), since there is no `sqlite3` CLI on this machine.

| Query | Result | Reading |
|---|---|---|
| Q1 / Q2 | One *The Ultimate Collection* tile: Michael Jackson, **6 songs** across 3 `albumId`s, discs 2 to 4. Bon Jovi's *Greatest Hits: The Ultimate Collection* is a genuinely separate album. | The grid half is fixed on real data. |
| Q3 | 465 ids, 436 tiles | Unchanged since the #93 upgrade. |
| **Q4** | **Not empty**: *Modern Vampires Of The City* and *Modern Vampires of the City*, both under `albumId` 1099987138466262071 | Expected empty. On `main` two Albums tiles carry the same `id`, and the grid keys on it: a latent duplicate-key crash, predicted rather than observed. This branch's string keys remove it. |
| Q5 | 9 rows: *Animal + Cannibal* (two discs both tagged disc 1), *Late Registration*, *Man on the Moon*, *Queendom <Fandora's Box>* | Every row is inside **one** `albumId`: tag noise within one MediaStore album, not caused by the new grouping. No `<unknown>` group. |
| **Q6** | **3 case splits**: *Modern Vampires Of/of The City*; Orelsan's *Le Chant Des/des Sirènes* and *Perdu d'avance*, whose album-artist tag is also "Orelsan" / "OrelSan" | 3 albums show as 2 tiles each. |
| Q7 | Only the Vampire Weekend row: a case split, one album artist | No untagged compilations. |

Open questions resolved by these results:

- **Q2 (compilations): A, accept.** Q7 found none, so nothing needs filing.
- **Q3 (over-merge): A, accept.** Q5 lists no `<unknown>` group, so C's `albumId` fallback is
  not needed.
- **Q4 (case folding): Q6 was non-empty, so it was put back to the human, who decided a separate
  issue (#168).** Folding the album alone would leave the Orelsan albums split on the artist tag,
  and the Artists tab too, so the fix has to cover both views, with v13. #129 stays as built.

---

## (d) The fix

### Scope

**Included**: make the resolved `(album, albumArtist)` pair the album's identity in every layer
above the DAO. Fix the History albums query. Fix `disc` ordering in the three Kotlin re-sorts.
Make the grid crash-proof against repeated ids.

**Excluded**: changing the grouping key itself (case folding, year, compilation heuristics). Those
are Open questions 2 to 4 and depend on the device data. B10 (art resolution), B11 (a path
column), and Phase 6's hide and edit UI are also excluded.

### Approach (the recommended option; see Open question 1)

Introduce an album key. **No schema change**: `album_summaries` keeps its columns, and `id` stays
`MIN(albumId)` as a non-identity field. Room validates view DDL, so any change to a view's SQL
would force a v13 `MIGRATION_12_13`. This plan avoids that by changing **queries only**, and
queries need no migration.

1. **Model.** Add `data class AlbumKey(val album: String, val albumArtist: String)` in `model/`.
   Add `Album.key` (from `name`, `artist`) and `Song.albumKey` (from `album`, `albumArtist`).
   Both come from `songs_resolved`, so they compare on the same resolved values. A song already
   in the queue carries the values resolved when it was queued (`toMediaItem` writes
   `albumArtist` and `album`). That is acceptable, and it goes stale only across an override
   edit.
2. **DAO** (`SongDao`). Add `getSongsByAlbumKey(album, albumArtist)`: `SELECT * FROM
   songs_resolved WHERE album = :album AND albumArtist = :albumArtist AND hiddenAt = 0 ORDER BY
   disc, trackNumber`. It is simpler and cheaper than the `EXISTS`, and it cannot return a union.
   Add `hideAllInAlbum(album, albumArtist, …)` in the same shape. Keep `getSongsByAlbum(albumId)`
   only while Android Auto's legacy node ids need it (step 6). Delete it otherwise.
3. **History** (`ListeningHistoryDao.getRecentlyPlayedAlbums`). `GROUP BY s.album,
   s.albumArtist`, `artist = s.albumArtist`, `id = MIN(s.albumId)`. Pick art the same way
   `album_summaries` does.
4. **Navigation.** Change the route to `album_detail?album={album}&artist={artist}` as query
   arguments, both `Uri.encode`d. Query arguments tolerate an empty `albumArtist` where a path
   segment would not. `AlbumDetailScreen` takes an `AlbumKey`. Every caller passes it:
   `HomeEvent.OpenAlbum` and the "Go to album" actions in Songs, Favorites, History and
   ArtistCatalog. The shared-element key becomes `"album_art_${key.album}\u001F${key.albumArtist}"`
   on both sides (`AlbumsTabScreen`, `HistoryFacetItems`, `AlbumGround`).
5. **Home and artist detail.** `HomeEvent.AlbumPlayPause`, `AlbumAddToQueue` and
   `AlbumAddToPlaylist` carry `AlbumKey`. `albumSongs()` filters on `song.albumKey == key` and
   sorts by `(disc, trackNumber)`. `currentAlbumId: Long?` becomes `currentAlbumKey: AlbumKey?`
   (from `currentSong?.albumKey`) in `HomeScreenPager`, `AlbumsTabScreenContent`,
   `HistoryTabScreen` / `HistoryFacetItems`, `ArtistDetailScreen` and `ArtistCatalogList`.
   `ArtistCatalogList` filters `songs` by key. Grid `itemKey` becomes `{ it.key }`.
6. **Android Auto** (`MediaBrowseTree`). Album node id `"album:" + Uri.encode(album) + "/" +
   Uri.encode(albumArtist)`. `extractAlbumId` becomes `extractAlbumKey`. Keep parsing a bare
   `album:<long>` through `getSongsByAlbum(albumId)` for one release, because Auto clients can
   hold old media ids. `getAlbumContext` uses `song.albumKey` and drops the `trackNumber`-only
   re-sort, since the DAO already orders by `(disc, trackNumber)`.
7. **Docs.** Remove "two album tiles can share one representative id" from
   [[library-hygiene-design]] Known limitations, or mark it fixed. Update [[status]], and B12 in
   [[daily-driver-roadmap]].

Watch the file sizes: `HomeEventHandler.kt`, `ArtistCatalogList.kt` and `MediaBrowseTree.kt` must
stay under 300 lines. The `HomeEvent` changes touch `HomeScreen.kt`, which has a recorded
exception. Do not grow it further than the type change requires.

### Tasks, one commit per layer, gates after each

| # | Layer | Files |
|---|---|---|
| 1 | Device dump (§ (c)), results posted to #129 | none |
| 2 | Model: `AlbumKey`, `Album.key`, `Song.albumKey` | `model/AlbumKey.kt` (new), `model/Album.kt`, `model/Song.kt` |
| 3 | DAO: `getSongsByAlbumKey`, keyed `hideAllInAlbum`, History regroup | `data/local/SongDao.kt`, `data/local/ListeningHistoryDao.kt`, `data/SongRepository(Impl).kt`, `data/FakeSongRepository.kt` (test) |
| 4 | Nav and detail | `ui/navigation/Screens.kt`, `NavGraphDestinations.kt`, `ui/albumdetail/*`, `ui/shared/LibraryViewModel.kt` |
| 5 | Home, History, artist detail consumers | `ui/home/HomeEvent.kt`, `HomeEventHandler.kt`, `HomeScreenPager.kt`, `tabs/AlbumsTabScreen.kt`, `tabs/HistoryTabScreen.kt`, `tabs/HistoryFacetItems.kt`, `tabs/SongsTabScreen.kt`, `tabs/FavoriteTabScreen.kt`, `ui/artistdetail/*` |
| 6 | Android Auto | `service/MediaBrowseTree.kt` |
| 7 | Docs | as in Approach step 7 |

### Migration

- **None if the plan holds.** Only `@Query` strings change. Room checks a query at compile time
  against the v12 schema, and a query change has no effect on `identity_hash`.
- If Open question 4 (case folding) or 2 (a compilation-aware key) is answered with a change to
  the `album_summaries` or `songs_resolved` SQL, that is **schema v13**. The migration drops and
  recreates the changed view(s) from their `const val`s through `createViewSql()`, in
  dependency order (`songs_resolved` → `album_summaries` / `artist_summaries`), exactly as
  `MIGRATION_11_12` does. Pin the SQL in `SyncPlayerDatabaseMigrationSqlTest`, add a v12 → v13 case
  to `SyncPlayerDatabaseMigrationTest`, and verify an upgrade install on real data again.
- #93's migrations are already v12, so nothing is left to renumber.

### Tests

Instrumented (`app/src/androidTest/.../data/local/`):

- `SongsResolvedViewTest` or `LibrarySummaryDaoTest`:
  - `getSongsByAlbumKey` returns a three-id album whole, ordered disc then track. The fixture is
    #129's six rows.
  - **One `albumId` across two groups** (the compilation shape and the override shape): the
    albums list has two tiles, each tile's keyed songs are only its own, and no union appears.
  - Keyed `hideAllInAlbum` hides the whole group and nothing outside it.
- `ListeningHistoryDaoTest`: songs played from two ids of one album produce **one** recent-album
  row, with `artist = albumArtist`.
- An `AlbumsTabScreenContent` Compose test with two `Album`s that share an `id` but differ in key.
  It renders both without throwing. This is the regression test for the duplicate-key crash.

Unit (`app/src/test/`):

- `MediaBrowseTreeTest`: a keyed album node round-trips, including names containing `/` and
  unicode (`(여자)아이들`). A legacy `album:<long>` id still resolves. `getAlbumContext` keeps
  disc order.
- `albumSongs()` (make it `internal`): filters by key across ids and sorts by `(disc,
  trackNumber)`.
- The `AlbumPlayPause` toggle pauses when the current song is in the album under a
  non-representative id.

Expect the unit count to move up from the current baseline. Record the new number in [[status]].

### Verification and close-out criteria for #129

Close #129 only when **all** of these hold:

1. **§ (c) posted to the issue**: Q1 shows a single resolved key, Q2 one tile with 6 songs,
   Q4 empty, and Q5, Q6 and Q7 recorded with their open questions answered.
2. **The four offline gates pass locally** (`assembleDebug assembleDebugAndroidTest ktlintCheck
   testDebugUnitTest`). CI is blocked by billing, so say "local" when reporting.
3. **The new instrumented tests pass on the device.** Run them *after* steps 1 and 4, then
   reinstall and grant permissions again.
4. **Device walkthrough (debug is fine, since this is not a motion judgement)**:
   - The Albums grid has exactly one *The Ultimate Collection*, "6 songs".
   - Its detail lists discs 2, 3 and 4 in order, with #123's separators.
   - The tile's play button plays 6 songs in disc order.
   - While "Beat It" (under the non-lowest id) plays, the tile shows the playing state and its
     button **pauses**.
   - The artist-detail album row shows a duration equal to the sum of all six songs.
   - After playing songs under two of its ids, the History albums facet shows the album once.
5. **#91's walkthrough item "no album appears twice" is re-ticked** in [[daily-driver-roadmap]].
   #91 was never the cause, as the issue comment records.
6. **Docs updated** as in Approach step 7.

If step 1 shows Q4 or Q7 non-empty and Open question 2 is answered "defer", #129 can still close.
File the compilation grouping as its own issue first, and link it.

---

## Implementation log (2026-09-28, `fix/129-album-key`)

Layers 2–6 landed as four commits, each through the four offline gates (unit count 608 → 621):
`55293fe` model and DAO, `e1ead4a` navigation, `8f46722` tile actions, indicator and grid keys,
`1cb3e5a` Android Auto. **Layer 1, the dump, ran afterwards** (§ (c) Results), against a backup
rather than the device. It feeds open questions 2–4 only, and none of the code depends on it.
**Close-out 3 is met**: the full instrumented suite ran on the device 2026-09-28, 309/309,
including all five new tests and the two renamed ones.

**Close-out 4 is met**: the device walkthrough on a debug build of this branch, 2026-09-28, S22 Ultra.
The library came back after the instrumented run's uninstall, most likely through Android's
auto-backup restore on install, since the app was not signed in.

| Check | Result |
|---|---|
| One *The Ultimate Collection*, "6 songs" | One tile, Michael Jackson, 6 songs (filter "ultimate": 5 of 436) |
| Detail lists discs 2, 3, 4 in order, with separators | DISC 2 (Beat It), DISC 3 (Bad, Dirty Diana, Smooth Criminal, Black or White), DISC 4 (You Are Not Alone), 27 min |
| The tile's play plays 6 songs in disc order | "Beat It" plus 5 queued. The queue list is in disc order. NEXT read "Black or White" because shuffle was on from the restored session, which is #164's current-first order and not a #129 issue. |
| While "Beat It" (not the lowest id) plays, the tile shows playing and its button **pauses** | Accent title, equaliser mark and pause icon while playing. The button paused at -2:47, with no restart. |
| Artist-detail row duration is the sum of all six | 27:40 (the six sum to 27:39; display rounding), 6 songs, marked as playing |
| After plays under two ids, History shows the album once | Plays counted under 4165… (Beat It) and 2800… (Black or White). One *The Ultimate Collection* tile, credited to Michael Jackson, with no second one further down. |

**Close-out 5 is partly met.** #91's "no album appears twice" holds for #129's album. It does
**not** hold for the three case-split albums Q6 found, which are now #168. Re-tick it against #168,
not here.

Where the build departs from the Approach above:

- **Grid and list item keys are `AlbumKey.stableId`, a `String`, not the `AlbumKey`.** Android
  requires lazy-list keys to be storable in a `Bundle`, and a plain data class is not, so step 5's
  `itemKey = { it.key }` would have thrown at runtime. The shared-element key is built from the
  same string.
- **`ArtistCatalogList`'s rows keyed on `"album_" + a.id`**, which is the same duplicate-key crash
  as the grids. The plan's table did not list it. They now use the string key too.
- **History's recent *artists* counted `COUNT(DISTINCT s.albumId)`**, so an artist with a split
  album showed three albums where the artist page says one. That was not in the plan. It now counts
  `DISTINCT s.album`, matching `artist_summaries`.
- **The legacy lookup is `SongRepository.getSongsByLegacyAlbumId`**, not a kept
  `getSongsByAlbum(albumId)`, so the name says what it is. The DAO keeps `getSongsByAlbum(albumId)`
  for it. Android Auto is its only caller.
- **Auto's album node encoding lives in `service/AlbumNode.kt`**, so `MediaBrowseTree.kt` stays at
  284 lines. It keeps the existing `[album]` prefix, not the plan's `album:`, and uses
  `java.net.URLEncoder`, because unit tests stub `android.net.Uri` to null.
- **Found, not fixed, pre-existing**: `albumSongs()` reads `LibraryUiState.Loaded.songs`, which
  is the **Songs tab's search-filtered** list. So a query typed in the Songs tab narrows an album
  tile's play. The comment on `songsByArtist` records this narrowing as deliberate for artists
  (GRID-6, #42). Whether it is right for albums is a separate question.

---

## Open questions

1. **How should an album be identified above the DAO?**
   - *A. Key by `(album, albumArtist)` end to end* (the Approach above). This removes the
     representative-id indirection, the union risk, the duplicate-key crash and stale ids after a
     re-ID. It is the larger diff (nav route, events, Auto ids), but it needs no migration.
   - *B. Keep `Long` `MIN(albumId)` and patch the consumers* (`albumSongs` and `currentAlbumId`
     resolve through the group). This is a smaller diff. It leaves the duplicate-key crash and
     the override/compilation union in place, and it needs a grid-key workaround such as
     `"${id}_${name}_${artist}"`.
   - *C. A stable synthetic id* (a stored hash of the key). It keeps `Long` everywhere, but needs
     a new column, schema v13, and backfill on every scan.
   - **Recommendation: A.** It is the only option where the thing that identifies a tile is the
     thing that groups it. The design doc already names it as the fix for the override case.
   - **Decided 2026-09-28: A.**

2. **Untagged compilations (no `ALBUM_ARTIST`) split into one tile per track artist. What
   should happen?**
   - *A. Accept.* It is a tagging problem, fixed per album by an `albumArtist` override (Phase 6)
     or an alias. It is crash-safe once Question 1 = A lands.
   - *B. Scanner fallback.* When `ALBUM_ARTIST` is null and one `albumId` spans two or more
     `ARTIST`s, store "Various Artists". The heuristic needs the whole scan, and it changes
     stored data, so the reconciler has to rewrite existing rows.
   - *C. Grouping fallback.* Group on `albumId` whenever the album artist came from the fallback.
     That needs a stored "album artist was absent" flag: a new column, schema v13.
   - **Recommendation: A, decided by data.** If Q7 is empty or has a few rows, accept and
     document it. If it shows real compilations, file B as its own issue. Do not hold #129 on it.
   - **Decided 2026-09-28: A, decided by data** (as recommended).

3. **Same-title, same-artist releases and untagged `<unknown>` folders over-merge. Guard
   against it?**
   - *A. Accept.* Q5 detects it, and an album override splits it.
   - *B. Add `year` to the key.* That splits real albums with noisy years (*Parachutes*
     1999/2000, *Loose*, *Man on the Moon*), so it trades one bug for a more common one.
   - *C. Special-case `albumArtist IN ('<unknown>', 'Unknown')` to group by `albumId`.* This is
     the only principled fallback. It is a view change, so schema v13.
   - **Recommendation: A, unless Q5 lists an `<unknown>` group, in which case C.**
   - **Decided 2026-09-28: as recommended.** If the device's Q5 query shows an `<unknown>`
     group, use C.

4. **Fold case and whitespace in the grouping key?** (`GROUP BY lower(trim(album)),
   lower(trim(albumArtist))`)
   - *A. No.* Overrides and aliases already fix variants explicitly, and folding changes the
     displayed name (which variant shows?) and needs v13.
   - *B. Yes*, with a deterministic display choice such as `MIN(album)`, plus v13 and a migration
     test.
   - **Recommendation: A, unless Q6 is non-empty on the real library.**
   - **Decided 2026-09-28: as recommended.**

5. **Close #129 with this plan, or split it?** The grid symptom is gone. What remains is the same
   defect (`albumId` as identity) showing up elsewhere.
   - *A. Fix the residuals under #129* and close it on the criteria above.
   - *B. Close #129 on the device dump alone* and file the residual consumers as a new issue.
   - **Recommendation: A.** A tile that shows "6 songs" but plays 2 is the bug the issue was
     filed for, and closing on the grid alone would make "no album appears twice" true but
     misleading.
   - **Decided 2026-09-28: A.**
