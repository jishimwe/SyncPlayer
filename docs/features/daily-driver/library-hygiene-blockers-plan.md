---
type: plan
feature: library-hygiene
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/library-hygiene
---

# #93 library hygiene — making `feat/93-library-hygiene` mergeable

> **Implemented.** These blockers (#146–#153) were fixed and the branch rebuilt as
> `feat/93-library-hygiene-v2`, merged in `8419c39` (2026-09-26) — see [[library-hygiene-plan]]
> and [[library-hygiene-design]].

**Written**: 2026-09-26, against `main` at `103b3bb` (schema **v11**) and `feat/93-library-hygiene`
at `d421279` (merge-base `f841fe8`, 7 commits). The branch was read with `git show` / `git diff`
only; nothing was checked out or built. Line numbers below are **on the branch**.

Parent: [[library-hygiene-plan]] (the feature itself, Phases 1–5). This plan does not restate it.
It covers what stands between that branch and `main`: the schema collision with #158 and the seven
pre-merge blockers from the branch review. Read [[daily-driver-roadmap]] § B5 and § S6 alongside.

## Scope

| Issue | On this branch? | In this plan |
|---|---|---|
| #158 collision (schema v11) | yes | rebase + renumber |
| #146 hidden songs invisible to sync | yes — **half-fixed** by `d421279` | finish (raw rows) |
| #147 hiding the playing song blanks Now Playing | yes — **fixed** by `d421279` | keep, pin, close |
| #148 override changes the fingerprint | yes | fix |
| #149 clearing an override never reaches Firestore | yes | fix |
| #150 one `lastModified` for hidden + override | yes | fix |
| #151 alias cycle guard local-only | yes | fix |
| #152 Hidden list shows pre-override titles | yes | fix |
| #153 N+1 override query in sync | **yes** (`SyncOrchestrator.kt:210`, `:271`) | fix |
| #154 hygiene screen live in Settings nav | **no** — only on `quarantine/93-gemini-raw` (`c376e25b`); `feat/93` has no UI at all | out; stays open as a Phase 6 guardrail |

Found while planning, not yet filed (file them, then fold in as marked):

- **N1** — `pushPlaylist` fingerprints `getSongsForPlaylistList` (`PlaylistDao.kt:121-127`), which
  reads `songs_resolved … AND s.hiddenAt = 0`. So the next push of any playlist **drops its hidden
  songs from the remote copy**, and another device's pull deletes them. Same root cause as #148.
- **N2** — first sync on a fresh device pushes every song with `hiddenAt = 0` and null overrides
  (`isPending` treats `lastSync == 0 && lastModified == 0` as pending; `SyncRepositoryImpl.kt:34-38`
  writes the fields unconditionally, and `SetOptions.merge()` writes explicit nulls). That **wipes
  device A's hides and tag edits on the server**. A third scenario for #150.
- **N3** — `hideAllForArtist` (`SongDao.kt:350-357`) and `hideAllInAlbum` (`:333-348`) match on
  **raw** tags, but the tiles they are invoked from show **resolved** ones. "Hide all" on a merged
  artist's tile misses every variant-tagged song; on an album regrouped by override it misses the
  overridden members.
- **N4** — an **artist alias** also moves the fingerprint, not just an override (the view remaps
  `artist`). One merge re-keys every song by that artist. It is #148 at 30× the blast radius.

## The principle the fixes share — sync identity lives on raw rows

`songs_resolved` is a **display** model: overrides applied, aliases mapped, tombstones gone. Sync
identity (`SongFingerprint.compute(title, artist, album, duration)`) must be computed from what
**every device's scanner sees identically** — the raw `songs` tags. Hiding is a browse filter, not
an existence filter. So each query answers two independent questions:

| | **Raw `songs`** (`deletedAt = 0`, hidden included) | **`songs_resolved`**, hidden included | **`songs_resolved … AND hiddenAt = 0`** |
|---|---|---|---|
| Who | sync, reconciler | live lookups, hygiene management | every browse / search / count |
| Queries | `getAllSongsList`, `hasPendingSongChanges`, a new raw playlist-songs read for `pushPlaylist`, history `fingerprintMap`, `hideAll*` membership **write** targets (by id) | `getSongById`, `getSongsByIds`, `getRating`, `getHiddenSongs` (`hiddenAt != 0`) | `getAllSongs`, counts, `album_summaries`, `artist_summaries`, search, playlists (display), history |

Rules: (1) **anything that computes a fingerprint reads raw rows**; (2) **anything the user sees
reads the view**; (3) the hidden filter is added per browse query, never baked into the view
(`d421279` already does this). `getAllSongRowsIncludingDeleted` stays the reconciler's raw read.

Enforcement: split the sync-facing reads into a `SongSyncDao` that only ever names `songs` (see
Open question 5). The existing unit fakes cannot see this bug class — `FakeSongDao` returns one list
for everything — so the guard is structural plus instrumented, not a unit test alone.

## Rebase and renumber

`git merge-tree` against `main` conflicts in three files: `SongDao.kt`, `SyncPlayerDatabase.kt`,
`DatabaseModule.kt`. The textual conflicts understate it — the real collision is **semantic**:

- `main` v11 (#158) turned albums/artists into `@DatabaseView`s `album_summaries` /
  `artist_summaries` (`model/Album.kt`, `model/Artist.kt`) over **raw** `songs`, grouped by
  `albumId`, with `Album.artist` **decided to mean `albumArtist`** and every bare column under
  `GROUP BY` wrapped in `MAX()`. `MIGRATION_10_11` creates them from shared `const val` SQL via
  `createViewSql()`, pinned by the JVM `SyncPlayerDatabaseMigrationSqlTest`.
- The branch's own `MIGRATION_10_11` (`SyncPlayerDatabase.kt:155-229`) and `MIGRATION_11_12`
  (`:244-286`) **hand-retype** the `songs_resolved` text — exactly the trap #158's crash fix exists
  to prevent (Room compares view DDL verbatim).
- The branch's regrouped album queries (`SongDao.kt:85-100`, `:373-388`, `:417-432`) select a bare
  `artist`, and `searchArtists` orders by `artist` (`:412`) — both regress #158's decisions.

**Strategy.** Do not replay the seven commits onto `main` — every schema commit would conflict and
the intermediate v11/v12 shapes are both wrong. Instead, a fresh branch off `main`, rebuilt as the
same phase sequence, with the branch's code as the source:

1. **Pre-step — dev devices.** Any device that ran a `feat/93` or `quarantine/93` build has a v11 or
   v12 DB whose identity hash matches neither `main` nor the rebuilt schema. Room will throw
   "cannot verify the data integrity" (same number) or run the wrong migration (lower number).
   **Uninstall / clear data on those devices** before installing the rebuilt branch. Shipped
   `v1.1.0-1` users are on ≤ v10 and are unaffected.
2. **One migration, `MIGRATION_11_12`** (Open question 1), `version = 12`, final shape only:
   `ALTER TABLE songs ADD hiddenAt`, `ADD hiddenModifiedAt` (#150); `CREATE TABLE artist_alias`,
   `song_override` (+ index); then views in dependency order — `DROP VIEW album_summaries`,
   `DROP VIEW artist_summaries`, `CREATE VIEW songs_resolved`, `CREATE VIEW album_summaries`,
   `CREATE VIEW artist_summaries`. Every `CREATE VIEW` goes through `createViewSql()` from a
   `const val` (`SONGS_RESOLVED_VIEW_SQL` in `SongResolved.kt`), never a literal.
3. **Summary views sit on `songs_resolved`**, with `WHERE hiddenAt = 0`, keeping #158's contract
   (`artist` = `albumArtist`, `MAX()` for non-grouped columns, `searchArtists` ordered by `name`,
   `artist_summaries` art correlated on `albumArtist`). Room orders dependent views itself
   (circular references are a compile error), so `views = [SongResolved::class, Album::class,
   Artist::class]` is expected to work — **confirm in R1's first build**.
4. **B12 regroup on top of #158.** `album_summaries` groups on resolved `(album, albumArtist)`,
   `id = MIN(albumId)`, art by lowest `(disc, trackNumber)` with art. `searchAlbums` and
   `getAlbumsByArtist` currently match `id IN (SELECT albumId …)` — under regrouping `id` is only
   the MIN member, so both become an `EXISTS` over `songs_resolved r` matching `r.album = name AND
   r.albumArtist = artist`. `getAlbumCount` counts the same groups.
5. Branch disposition — Open question 6.

### Commit sequence

Each commit passes the four gates. R-commits rebuild the branch; F-commits fix the blockers.

| # | Commit | Source | Notes |
|---|---|---|---|
| R1 | `feat(db): schema v12 — hygiene tables, hiddenAt, songs_resolved (#93)` | `79099de` | Behaviour-neutral: summary views are recreated **unchanged** (still over `songs`). Adds `hiddenModifiedAt` now so the view's column list is final once. |
| R2 | `refactor(db): retarget browse reads and summary views onto songs_resolved (#93)` | `88acb99` + `d421279` | Browse queries get explicit `hiddenAt = 0`; live lookups don't. **Closes #147.** Behaviour-neutral with no hygiene rows. |
| R3 | `fix(library): group albums on (album, albumArtist) over the summary view (#93, #129)` | `1029dd2` | Behaviour-changing, own commit, per [[library-hygiene-plan]] Phase 2.5. |
| R4 | `feat(library): carry hidden and override state across a re-link (#93)` | `0546a78` | Also carry `hiddenModifiedAt`. |
| R5 | `feat(library): repository write paths for aliases, overrides and hiding (#93)` | `02e4333` | + **#152**, **N3** (below). |
| R6 | `feat(sync): sync aliases, overrides and hidden state (#93)` | `89ffc6b` | As on the branch; F1–F5 correct it. |
| F1 | `fix(sync): compute sync identity from raw song rows (#148, #146)` | new | + **N1**, **N4**. **Closes #146, #148.** |
| F2 | `fix(sync): give hidden and tag-override state their own timestamps (#150)` | new | + **N2**. |
| F3 | `fix(sync): push an override clear as an explicit clear (#149)` | new | Depends on F2's payload. |
| F4 | `fix(sync): normalise the alias graph after pull and on merge (#151)` | new | |
| F5 | `perf(sync): fetch overrides once per sync, not per song (#153)` | new | |

F1 goes first among the fixes: it is the one with Firestore-data consequences, and F2–F5 all touch
code F1 reshapes. R1–R6 could instead absorb F1–F5 directly; keeping them separate gives each
issue a closing commit and keeps the rebuilt R-commits reviewable against their originals.

## Per-issue root cause, fix, tests

### #146 / #147 — the hidden filter in the view

**Cause.** The v11 view baked `WHERE s.deletedAt = 0 AND s.hiddenAt = 0` (`SyncPlayerDatabase.kt:225`).
**Already fixed** by `d421279`: the view keeps only `deletedAt = 0` (`SongResolved.kt:51`), browse
queries carry their own `hiddenAt = 0`, and `getSongById` (`SongDao.kt:18`), `getRating` (`:291`),
`getAllSongsList` (`:34`), `hasPendingSongChanges` (`:54-62`) are unfiltered. **Still open for
#146:** those last two read the **view**, so sync sees resolved tags — finished by F1.
**Tests.** Keep `SongsResolvedViewTest.hiddenSong_absentFromBrowsingButVisibleToLiveLookup`; add a
`getRating` case. Neither has ever run — see Verification.

### #148 (+ N1, N4) — fingerprint from resolved tags

**Cause.** `push()` and `pull()` fingerprint `songDao.getAllSongsList()` (`SyncOrchestrator.kt:186-194`,
`:247-251`), which reads `songs_resolved`; `pushPlaylist` fingerprints resolved, hidden-filtered
playlist rows (`SyncRepositoryImpl.kt:111-123` via `PlaylistDao.kt:121-127`); history reuses the
push `fingerprintMap`.
**Fix (F1).** `SongSyncDao.getLiveRows()` = `SELECT * FROM songs WHERE deletedAt = 0`;
`hasPendingSongChanges` on `songs`; `SongSyncDao.getPlaylistSongRows(playlistId)` over raw `songs`
**without** a hidden filter, used only by `pushPlaylist`. The orchestrator builds one
`id → fingerprint` map from raw rows and uses it for songs, playlists and history in both
directions. Resolved values never enter sync.
**Tests.**
- Instrumented `SongSyncDaoTest`: with an override on title, an alias on artist, and `hiddenAt != 0`,
  `getLiveRows()` returns the **raw** tags and includes the hidden row; `getPlaylistSongRows` keeps
  a hidden member.
- `SyncOrchestratorTest`: `FakeSongDao` gains a resolved overlay, so the fake's display reads and
  sync reads differ; assert the pushed fingerprint equals `SongFingerprint.compute` over **raw**
  tags, that a remote doc keyed by the raw fingerprint is matched on pull, and that a playlist
  push includes a hidden song.

### #150 (+ N2) — one borrowed timestamp for two independent groups

**Cause.** `pushSongMetadata` writes `hiddenAt` and all four override fields under one document
`lastModified` taken from **`songs.lastModified`** (`SyncRepositoryImpl.kt:33-38`) — the column
plays and ratings also bump. `resolveOverride` compares `max(local.lastModified,
override.lastModified)` to it (`ConflictResolver.kt:75-76`). `setHidden` bumps `songs.lastModified`,
so a hide also wins the unrelated rating arbitration (S6). Every push writes every group.
**Fix (F2).**
- Two sync groups with their own clocks: **hidden** (`hiddenAt`, `hiddenModifiedAt` — new column in
  R1; `hiddenAt` alone cannot carry an un-hide time because it resets to 0) and **override**
  (4 fields, `song_override.lastModified`). Firestore gains `hiddenModifiedAt` and
  `overrideModifiedAt`; the document `lastModified` keeps meaning rating/playCount only.
- `setHidden` / `hideAll*` stamp `hiddenModifiedAt`, **not** `songs.lastModified`. Push selection
  and `hasPendingSongChanges` become "any group's clock > lastSync".
- **Dirty-group writes**: a push writes a group's fields only if that group's clock > `lastSync`
  **and** is non-zero. That closes scenario 2 and N2 (a never-edited group is never written).
- `ConflictResolver` splits into `resolveHidden` and `resolveOverride`, each LWW on its own clock;
  pull applies them independently and writes the remote clock locally.
**Tests.** `ConflictResolverTest`: each group resolved independently; a play (song `lastModified`
bump) cannot beat a newer remote override (scenario 1); equal clocks → no change.
`SyncOrchestratorTest`: pushing a song with only a play pending writes no hygiene fields; first sync
with untouched groups writes none (N2); a hide on A and a tag on B both survive a round trip
(scenario 2). A JVM test that the push payload's keys are a subset of `FirestoreSongMetadata`'s
properties (extract the map builder into a pure function) — the S1 gate checks the read side only.

### #149 — a clear pushes its stale values

**Cause.** `SongOverrideDao.tombstone()` (`SongOverrideDao.kt:17-23`) leaves the fields populated;
`getModifiedSince()` (`:33-34`) returns tombstones; `push()` prefers that row
(`SyncOrchestrator.kt:210`), so the "cleared" values are re-sent.
**Fix (F3).** `tombstone()` also nulls the four fields; push maps a row with `deletedAt != 0` to
explicit nulls plus its `overrideModifiedAt`. Pull applies an all-null newer remote as a local
tombstone at the remote clock (`:294-296` already does, once F2 feeds it the right clock).
**Tests.** `SongOverrideDaoTest`: tombstone nulls fields. `SyncOrchestratorTest`: set → sync →
clear → sync writes nulls with the newer clock; a second device pulling it tombstones its override.

### #151 — alias chains formed by two valid merges

**Cause.** `mergeArtist` guards with two `require()`s (`SongRepositoryImpl.kt:181`, `:186`); the pull
loop (`SyncOrchestrator.kt:300-318`) upserts remote aliases with no check. A→B on one device and
B→C on another produce a chain the single-hop view mis-resolves; A→B / B→A produce a cycle.
Rejecting the offending remote row per device **diverges** (each device rejects the other's).
**Fix (F4).** A pure `AliasGraph.normalize(rows)` that is a deterministic function of the full row
set, run inside the pull transaction after upserts and inside `mergeArtist`. Policy is Open
question 4; the recommended one flattens chains (A→B + B→C ⇒ A→C, B→C) and breaks cycles by
newest `lastModified`, tie-broken on `variant`. Rows it rewrites are stamped and pushed, so devices
converge on identical content.
**Tests.** JVM `AliasGraphTest`: chain, cycle, self-alias, long chain, idempotence, order
independence (shuffle input → same output). `SyncOrchestratorTest`: local A→B + pulled B→C yields
the policy's result; two fakes fed each other's rows end identical.

### #152 (+ N3) — management and bulk writes on the wrong rows

**Cause.** `getHiddenSongs` (`SongDao.kt:359`) reads raw `songs` — it had to, when the view dropped
hidden rows. `hideAllForArtist` / `hideAllInAlbum` match raw tags (N3).
**Fix (R5).** `getHiddenSongs` = `SELECT * FROM songs_resolved WHERE hiddenAt != 0 ORDER BY title`.
Both `hideAll*` become `UPDATE songs … WHERE id IN (SELECT id FROM songs_resolved WHERE …)`, matching
exactly what the tile groups. Un-hide keeps working because the view no longer filters hidden rows.
**Tests.** `SongsResolvedViewTest`: an overridden hidden song lists with its override title;
`hideAllForArtist(canonical)` hides a variant-tagged song; `hideAllInAlbum` covers an overridden
member and un-hides it again.

### #153 — N+1 in the sync loops

**Cause.** `songOverrideDao.get(id).first()` per song in push (`SyncOrchestrator.kt:210`) and pull
(`:271`), on the path S4 measured at ~106 s for 1,330 songs.
**Fix (F5).** One `suspend fun getAllRows(): List<SongOverrideEntity>` (tombstones included, F3
needs them) → `Map<Long, …>` before both loops. `hasPendingChanges` (`:140-147`) uses `EXISTS`
queries, not `getModifiedSince(...).isNotEmpty()`.
**Tests.** `SyncOrchestratorTest` with a counting fake: override DAO reads per sync are O(1).

## Risks

- **Firestore data already written.** The branch has **no UI**, so no override, alias or hide can
  exist outside tests — unless a `quarantine/93` build synced. That build could only *undo* (#154),
  not create. Before merging, list `users/{uid}/artistAliases` and query `songs` for any
  `overrideTitle`/`hiddenAt` field on the dev account. If none, no data repair; if some, those docs
  sit under resolved-tag fingerprints and are orphans — delete them by hand.
- **Old app versions.** `v1.1.0-1` and current `main` write songs with `SetOptions.merge()` and only
  their four fields, so they never erase the new fields; reading a doc with unknown fields logs a
  `CustomClassMapper` warning, not a crash. Old apps ignore `artistAliases`. Mixed-version is safe.
- **Docs without the new clocks** deserialize to `0` and so never win LWW — correct.
- **Blind server overwrite remains** for two devices editing the **same** group between syncs: the
  later *pusher* wins, not the later editor. Scoped narrower by F2; Open question 3.
- **Hand-typed view DDL.** Only `createViewSql()` + `const val`, pinned by extending
  `SyncPlayerDatabaseMigrationSqlTest` to all three `MIGRATION_11_12` `CREATE VIEW`s and their order.
- **View-on-view cost.** `album_summaries` over `songs_resolved` adds three joins under a `GROUP BY`
  on the 1.3k library. Measure the Albums/Artists grid query on device before and after R2/R3, on a
  **release** build, as [[library-hygiene-plan]]'s risk table already demands.
- **File caps.** `SongDao.kt` is 315 on `main` and 433 on the branch; `SyncOrchestrator.kt` is 319
  (#135) and 395. F2–F5 grow the latter. `SongSyncDao` relieves the first; the orchestrator needs a
  seam (e.g. `HygieneSyncBranch`) or a recorded exception — raise at R6, do not decide silently.

## S1 — `checkFirestoreKeepRules`

No edit to the gate or `proguard-rules.pro`. The keep rule is the package wildcard
`com.jpishimwe.syncplayer.data.sync.Firestore**`, and since `12afba1` the gate **discovers** every
`Firestore*` data class and its constructor properties from source: it already checked 5 classes
against the branch ([[daily-driver-roadmap]] § B5 item 1). F2's two new properties
(`hiddenModifiedAt`, `overrideModifiedAt`) are picked up automatically; they must keep defaults so
the no-arg constructor survives, and any new model (none planned) must live in `data.sync`. The
gate does **not** check the *write* side — `pushSongMetadata` writes string keys — hence the
payload-keys test under #150. Run `.\gradlew.bat :app:checkFirestoreKeepRules` after F2 and paste
its "verified (checked 5)" line. #127's two-device round-trip remains open and should now include
one hide, one tag edit and one merge.

## Verification

Per commit: `.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`.
Additionally, before merge:

- **Instrumented suite run**, on CI's AVD or a device — `SongsResolvedViewTest`, the migration test,
  `SongOverrideDaoTest`, `ArtistAliasDaoTest` and the new `SongSyncDaoTest` have **never run**
  (every branch commit says "compiles but not device-run"). Add `migration11To12` with a v11 fixture
  (v10 + `main`'s two summary views) and drop the branch's `10To11`/`11To12` cases.
- `:app:checkFirestoreKeepRules` (after F2).
- Upgrade install: `main` debug build with data → rebuilt branch; library, counts and Albums grid
  (**436**, not 465) intact.
- Two-device pass (joins #127 / #94 box 1): hide on A → hidden on B; un-hide on B → visible on A; tag
  edit and clear; merge on A + chain on B converge; hiding the playing track keeps Now Playing.

## Open questions

1. **Migration shape.** (a) Renumber literally: `MIGRATION_11_12` creates the v11-branch shape,
   `MIGRATION_12_13` fixes the view — ships a known-wrong intermediate view nobody ever ran;
   (b) **one `MIGRATION_11_12` with the final shape**, since neither branch version shipped.
   *Recommend (b)*; it also made #97 `MIGRATION_12_13` (moot since #97 dropped its schema change).
   **Resolved 2026-09-26: (b)** — one `MIGRATION_11_12`.
2. **#150 granularity.** (a) **Two groups — hidden, and the four override fields as one bundle**
   (the edit sheet saves them together); (b) one clock per field (five clocks, finer merges of
   concurrent edits to different fields of the same song). *Recommend (a).*
   **Resolved 2026-09-26: (a)** — two groups, `hiddenModifiedAt` and `overrideModifiedAt`.
3. **#150 write conflicts.** (a) **Dirty-group merge writes** — cheap; concurrent edits to the same
   group are won by the later pusher; (b) a Firestore transaction per changed song that compares
   clocks server-side — strictly correct, one extra read per write on the S4-slow path.
   *Recommend (a)*, with (b) revisited when S4 batches the push.
   **Resolved 2026-09-26: (a)** — dirty-group merge writes; revisit under S4.
4. **#151 alias policy.** (a) **Flatten chains, break cycles by newest `lastModified`**, and make
   `mergeArtist` flatten instead of `require()`-rejecting (merging B→C when A→B exists rewrites to
   A→C); (b) keep the local rejection and, on pull, deterministically tombstone the later alias of
   any chain — a user's merge can silently vanish; (c) multi-hop resolution in the view via a
   recursive CTE — no write-side normalisation, but cycles still need a guard and the view gets
   heavier. *Recommend (a).*
   **Resolved 2026-09-26: (a)** — flatten chains, newest `lastModified` breaks cycles.
5. **Enforcing the raw/resolved split.** (a) **A separate `SongSyncDao`** whose queries only name
   `songs`, injected into the orchestrator instead of `SongDao` reads — structural, and pulls
   `SongDao.kt` back toward the cap; (b) naming convention plus KDoc on `SongDao`. *Recommend (a).*
   **Resolved 2026-09-26: (a)** — a separate `SongSyncDao`.
6. **Branch disposition.** (a) **Build on a new branch `feat/93-library-hygiene-v2` off `main`**, keep
   the old branch as the record, delete it after merge; (b) rewrite `feat/93-library-hygiene` in
   place and force-push to `origin`. *Recommend (a)*; nothing is lost and no force-push is needed.
   **Resolved 2026-09-26: (a)** — `feat/93-library-hygiene-v2` off `main`.
7. **S6 for rating.** F2 frees the hygiene fields from `songs.lastModified`, but rating stays
   arbitrated by it. (a) **Leave S6 as its own change** — this plan no longer depends on it;
   (b) add `ratingModifiedAt` here, since F2 already touches the same resolver, payload and
   migration. The roadmap orders S6 *before* B5. *Recommend (a)*, with S6's migration then taking
   the next number after #97.
   **Resolved 2026-09-26: (a)** — S6 stays out of #93 and takes `MIGRATION_12_13` itself: #97 no
   longer takes a migration ([[faves-threshold-plan]]).

## Notes from the rebuild (2026-09-26)

The rebuild is `feat/93-library-hygiene-v2`: R1 to R6, then F1 to F5, then a merge of `main` at
`03f2ba5` and the two file-cap splits. [[library-hygiene-design]] records what was built.

- **Open question 4, confirmed.** In a cycle the newest merge stands and the oldest edge is
  dropped.
- **File caps (raised at R6), decided: split both before merge.**
  - `SyncOrchestrator.kt` goes to 294 lines; the hygiene steps move into `HygieneSync` and the
    status types into `SyncStatus.kt`.
  - `SongDao.kt` goes to 294 lines; the tile reads move into `LibrarySummaryDao`.
- **Accepted limitations, no action now.** Each is written up in [[library-hygiene-design]].
  - **N5.** Reordering a playlist rewrites it from the visible list, which would drop its hidden
    members. It is unreachable until Phase 6 adds a hide action.
  - **Album tiles.** An album override can leave two tiles sharing one representative `albumId`,
    and opening either shows both groups.
  - **Push before pull.** A device's first push merge-writes its local play/rating metadata over
    the server's before pulling. This is existing behaviour; #150's per-group clocks do not change
    the metadata group.
- **Deviations from this plan:**
  - `song_override` gets no extra index. Room expects none, because the FK column is the primary
    key.
  - `getAllSongsList` and `hasPendingSongChanges` never moved to the view.
  - `getSongsForPlaylistList` keeps hidden members.
  - `MIGRATION_10_11` creates frozen v11 copies of the summary SQL.
  - The `checkFirestoreKeepRules` gate parses the model constructor from source and splits it on
    commas, including ones inside comments. So `FirestoreSongMetadata` carries no comments inside
    its constructor; its explanation is in the class KDoc.
