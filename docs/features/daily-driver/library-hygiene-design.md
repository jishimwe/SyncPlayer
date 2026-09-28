---
type: design
feature: library-hygiene
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/library-hygiene
---

# Library metadata hygiene: design (B5, #93)

**Written**: 2026-09-26, on `feat/93-library-hygiene-v2`, which rebuilds #93 on `main` and fixes
its merge blockers. Plans: [[library-hygiene-plan]] (the feature, Phases 1 to 5) and
[[library-hygiene-blockers-plan]] (the rebuild and #146 to #153). **Not merged, and not
device-verified.** See [Verification still owed](#verification-still-owed).

There is **no UI yet**. Phase 6 (edit-tags sheet, merge picker, hide actions, management screen)
has not started, so nothing below is reachable from the app until it does.

## What it adds

| Piece | Where | Role |
|---|---|---|
| `songs.hiddenAt`, `songs.hiddenModifiedAt` | `model/Song.kt` | User hide flag, and the hidden group's own sync clock |
| `artist_alias` | `model/ArtistAliasEntity.kt`, `data/local/ArtistAliasDao.kt` | Maps a variant artist name to a canonical one |
| `song_override` | `model/SongOverrideEntity.kt`, `data/local/SongOverrideDao.kt` | Per-song title, artist, album-artist and album corrections |
| `songs_resolved` view | `model/SongResolved.kt` | The display model: overrides applied, then aliases; tombstones out, **hidden rows kept** |
| Schema v12, `MIGRATION_11_12` | `data/local/SyncPlayerDatabase.kt` | One migration straight to the final shape |
| `SongSyncDao` | `data/local/SongSyncDao.kt` | Every `songs` read and write sync makes, over the raw table only |
| `LibrarySummaryDao` | `data/local/LibrarySummaryDao.kt` | Album and artist tile reads over the summary views |
| `AliasGraph` | `data/AliasGraph.kt` | Keeps aliases single-hop and acyclic |
| `HygieneSync` | `data/sync/HygieneSync.kt` | The hygiene steps of a sync, called by `SyncOrchestrator` |
| `songSyncPayload` | `data/sync/SongSyncPayload.kt` | The fields one push writes: only the dirty groups |

## Design decisions

### Raw rows for sync, the view for display

A song's Firestore key is `SongFingerprint.compute(title, artist, album, duration)`. It must come
from the tags every device's scanner sees identically, which means the raw `songs` row. A
fingerprint over `songs_resolved` would move whenever the user edits a tag (#148) or merges an
artist (N4). The song would then lose its synced play count and split away from every other
device.

This is enforced by structure, not convention. `SyncOrchestrator` and `HygieneSync` depend on
`SongSyncDao`, whose queries name only `songs`, and never on `SongDao`. Anything the user sees
reads `songs_resolved`.

Hiding is a browse filter, not an existence filter, so the view keeps hidden rows:

- Every browse, search and count query adds its own `hiddenAt = 0`. So do both summary views.
- Live lookups deliberately do not. `getSongById` and `getRating` feed Now Playing, so hiding the
  playing song leaves it visible there (#147). `getSongsByIds` restores the saved queue.
- The hygiene screen's hidden list (`getHiddenSongs`) reads the view, so an overridden song shows
  under its corrected title (#152).
- Sync still sees a hidden song (#146).

### "Hide all" matches what the tile shows

`hideAllInAlbum` and `hideAllForArtist` update `songs WHERE id IN (SELECT id FROM
songs_resolved ...)`. They therefore match the resolved group a tile displays, not raw tags. On a
merged artist, "hide all" covers every variant-tagged song; on an album an override regrouped,
it covers the overridden member (N3).

Playlist membership reads keep hidden members. `addSongToPlaylistAtPosition` rewrites the whole
playlist from `getSongsForPlaylistList`, and a playlist push uses `getPlaylistSongRows`, so a
hidden-filtered read would delete those songs locally or remotely (N1).

### Albums group on `(album, albumArtist)`

MediaStore gives one album several `albumId`s. The real library had 465 distinct ids against 436
distinct `(album, albumArtist)` pairs (B12, #129). `album_summaries` therefore groups on the
resolved pair:

- `id` is `MIN(albumId)`, a non-identity field. Since #129 an album is identified by its
  `AlbumKey`, the resolved `(album, albumArtist)` pair, and `getSongsByAlbumKey` reads a tile's
  songs by that key. See [[duplicate-albums-plan]].
- Art comes from the lowest `(disc, trackNumber)` member that has art.
- #158's decisions are kept: `artist` means `albumArtist`, and nothing depends on which row
  SQLite picks within a group.
- `searchAlbums` and `getAlbumsByArtist` match a tile by its `(name, artist)` key through
  `EXISTS`, not by `id IN`.

### Three sync groups, three clocks (#150)

A song document now carries three groups, each resolved last-write-wins on its own clock:

| Group | Fields | Clock |
|---|---|---|
| Metadata | `playCount`, `rating`, `lastPlayed` | `lastModified`, moved only by plays and ratings |
| Hidden | `hiddenAt` | `hiddenModifiedAt` |
| Override | the four `override*` fields | `overrideModifiedAt` (`song_override.lastModified`) |

A push writes a group only when its clock is past `lastSync`, which also means non-zero. So a
fresh device's first sync never writes hides or overrides it does not have (N2), and a play no
longer overwrites another device's hide.

A cleared override is pushed as four explicit nulls at the clear's clock (#149). When a device
pulls an all-null override that is newer than its own, it records a local clear at that clock.

### Alias normalisation (#151)

`AliasGraph.normalize` is a deterministic function of the whole alias set. It runs after every
pull and inside every `mergeArtist`, in one DAO transaction:

1. A self-alias is tombstoned.
2. A cycle drops its **oldest** edge (lowest `lastModified`, then lowest `variant`), so the most
   recent merge stands. Confirmed 2026-09-26.
3. Every chain is flattened onto its root.

A rewritten row is stamped one past the newest row that decided it. Every device therefore
computes identical rows, and a later pull of the unflattened originals loses to them.
`mergeArtist` flattens instead of rejecting.

### File-size seams

Two splits keep the grown files under the 300-line cap:

- `HygieneSync` holds the hygiene steps of a sync. `SyncOrchestrator` is 294 lines (389 before;
  319 on `main`).
- `LibrarySummaryDao` holds the tile reads. `SongDao` is 294 lines (393 before; 315 on `main`).

## Known limitations (accepted 2026-09-26, no action now)

- **N5: reordering a playlist drops its hidden members.** The detail screen shows visible songs
  only, and `reorderSongs` rewrites the playlist from the list it is handed. Any hidden member is
  therefore deleted on reorder. This cannot happen until Phase 6 ships a hide action. The fix is
  to merge hidden members back in at their old positions, or to reorder only the visible subset.
- ~~**Two album tiles can share one representative id.**~~ **Fixed under #129**
  (`fix/129-album-key`, 2026-09-28). Two tiles can still share an `id`, and an untagged
  compilation reaches that as well as an override does. But nothing uses `id` as identity any
  more: navigation, the tile actions, the now-playing indicator, the grid keys and Android Auto all
  use the `AlbumKey`, so neither tile opens or plays the other's songs, and the grid cannot throw on
  a repeated key. See [[duplicate-albums-plan]].
- **A push runs before its pull, so metadata writes are blind (existing behaviour).** A device's
  first push merge-writes its local play count, rating and `lastModified` over the server's
  before it pulls, so a lower local value can overwrite a higher remote one. #150's clocks do not
  change the metadata group. The same limit applies within the hygiene groups: two devices
  editing the *same* group between syncs resolve by the later pusher, not the later editor
  (plan open question 3). Revisit when S4 batches the push.
- **Fingerprint collisions.** Two different tracks with identical tags and duration share a
  document, so an override pushed for one is applied to the other on a second device. This is the
  same exposure rating sync already has.

## Verification still owed

- **Instrumented tests: none has ever run.** They compile only:
  - `SongsResolvedViewTest`, `SongSyncDaoTest`, `LibrarySummaryDaoTest`, `SongOverrideDaoTest`
    and `ArtistAliasDaoTest`.
  - `SyncPlayerDatabaseMigrationTest.migration11To12`.
  - The hygiene cases in `LibraryReconcilerTest`, and the changed `SongDaoTest` fixtures.
- **Upgrade install:** install this branch over a `main` debug build that has data. The library,
  the counts and the Albums grid (436 tiles, not 465) must survive. First clear any device that
  ever ran a `feat/93` or `quarantine/93` build.
- **Performance:** time the Albums and Artists grid queries on a release build, before and after.
  The summary views are a view on a view, with a correlated art subquery.
- **Two-device pass** (joins #127 and #94 box 1):
  - A hide on A appears on B, and an un-hide on B appears on A.
  - A tag edit syncs, and so does its clear.
  - A merge on A plus a chain on B converge.
  - Hiding the playing song keeps Now Playing.
- **Before merging:** check the dev Firestore account for `artistAliases` documents or
  `overrideTitle` / `hiddenAt` fields.
