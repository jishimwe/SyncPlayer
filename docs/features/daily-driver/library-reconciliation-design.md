---
type: design
feature: daily-driver
status: in-progress
tags:
  - type/design
  - status/in-progress
  - feature/daily-driver
---

# Library reconciliation — design (B1 + B2, issues #91 and #92)

**Built**: 2026-09-07 on `fix/91-library-reconciliation`, against the plan in
[[library-reconciliation-plan]]. Records what was actually built and where it differs from the
plan. **Status is `in-progress`, not `complete`.** As of 2026-09-08: the four offline gates are
green (384 unit tests), the on-device data-layer instrumented suite is green (100 tests incl. all
23 `LibraryReconcilerTest` cases and the 9→10 migration), the #92 measurement is captured
(~3.4 s → ~0.8 s, 1,330 writes/scan → 0) and the R4 migration-over-real-DB is verified lossless.
Still open: the Compose-screen instrumented tests (blocked by a locked device, not this change),
the #91 manual acceptance walkthrough, and the baseline-profile regen. See
[What is still open](#what-is-still-open).

---

## What shipped

`SongRepositoryImpl.refreshLibrary()` was two lines — scan MediaStore, `upsertSongs` — and both of
Phase B's library defects followed from that. It is now scan, then hand the result to
`LibraryReconciler`, which diffs it against the stored library and writes only the difference.

| Phase | Commit | What |
|-------|--------|------|
| 0 | `300c5e6` | `refreshLibrary` timing span, alone on top of `main` so it can be checked out as the measurement baseline |
| 1 | `defa11b` | v10 schema: `deletedAt`, `firstMissedAt`, `displayName` + `MIGRATION_9_10` |
| 2 | `be1d9eb` | All 28 read queries filter `deletedAt = 0`; `updateAudioMetadata` 11 → 13 columns |
| 3 | `9a6947e` | `deleteByIds`, `markMissing`, `softDeleteSongs`, `clearMissing`, `repointSongId` ×2 |
| 4 | `beb11d9` | `LibraryReconciler`, `ReconcileSummary`, `audioMetadataEquals`, `relinkKey` |
| 5 | `5aa2fe4` | `refreshLibrary` switches to the reconciler; `upsertSongs` deleted |

The phase split is deliberate and bisectable: Phases 1–3 are all behaviour-neutral (no row is ever
tombstoned until Phase 5 wires the reconciler in), so a regression bisects to Phase 5 or to a
specific predicate rather than to one large diff.

## The algorithm as built

`LibraryReconciler.reconcile(scanned: List<Song>, now: Long): ReconcileSummary` — 223 lines,
under the 300-line cap, in its own file precisely so it can be handed a `List<Song>` and a `now`
with no `MediaStoreScanner` and no `ContentResolver` anywhere in its signature.

1. **Load** every stored row *including tombstones* — they are re-link candidates.
2. **Guard.** An empty scan, or one below `MIN_SCAN_RATIO` (0.5) of the live count, suppresses the
   missing/re-link/soft-delete branch and logs at `logW`. One-sided by design: inserts and updates
   still run, because a short scan is never evidence *against* a file it did report.
3. **Diff by id.** Absent → insert. Present and `audioMetadataEquals` → **write nothing** (this is
   #92's fix; on a settled library it takes every row). Present and different → `updateAudioMetadata`
   for that row only. Present with a miss streak or a tombstone → `clearMissing`, because a row the
   scanner reports again is alive again.
4. **Strict 1:1 re-link** on `SongFingerprint.compute(...) + "|" + displayName.lowercase()`. Any
   N:M on either side re-links nothing. User data moves via `applySyncDelta`, history and playlist
   membership are repointed, and the old row is **hard-deleted**.
5. **Soft-delete with grace.** First miss stamps `firstMissedAt`; a miss `MISS_GRACE_MS` (24 h)
   past that stamp sets `deletedAt`. Nothing is ever hidden on a first miss.
6. **Summary**, returned as data and logged as one line.

## Decisions worth re-reading

**`displayName` is why v10 is three columns, not two.** The plan's decision 7 said the match key
was "the `contentUri` basename plus the fingerprint inputs", but `contentUri` is
`content://media/external/audio/media/<id>` built by the scanner *from the id* — its basename is
the MediaStore `_ID`, so it changes precisely when a re-ID happens and carries no filename at all.
The key needs to be computable for a *disappeared* row from the database alone, so the filename
has to be stored. `RELATIVE_PATH` would not do: a move changes the path, and a move is the case
re-link exists to handle.

**Hard-delete on re-link, tombstone otherwise.** Deleting the matched old row is what bounds
tombstone growth: a whole-library re-index produces 1,376 re-links, not 1,376 tombstones. What is
left tombstoned is the ordinary deletion rate — tens of tracks a year — which is why there is no
purge, no TTL and no retention policy.

**One timestamp column, not a miss counter.** `firstMissedAt` is stamped on miss #1, so any scan
that clears the 24-hour threshold is necessarily miss #2 or later — one column carries both halves
of "seen missing twice *and* for at least a day". A counter would not: a user who pulls-to-refresh
twice in ten seconds with the SD card out would hit `missCount >= 2` immediately and get no grace.

**The queue is deliberately not repointed** (Q2). A re-IDed track that is currently queued keeps a
dangling id in the Room `queue` table, the in-memory `MediaController` queue and the DataStore
mirror — all three out of this transaction's reach. It drops out on the next queue restore and the
next `incrementPlayCount` for that play lands on a deleted id (a no-op `UPDATE`, not a crash).
A7/#90 is rewriting the queue-persistence path end to end and is the right place to make re-link
and the queue agree.

## Two bugs closed as side effects

**`disc` could never be corrected on an existing install.** `updateAudioMetadata` wrote 11 columns
and `disc` was not among them, while `insertAllIgnore` skips rows that already exist. So after
`MIGRATION_8_9` backfilled every row to `disc = 1`, a multi-disc album on an upgraded install was
wrong *permanently* — only a fresh install got it right. Adding `disc` (and `displayName`) to the
compare set and to the `UPDATE` closes it. This is the one line #96 left behind, not a re-open.

**`SyncOrchestrator.pull()` dropped metadata for one of every duplicate pair.** It builds
`allSongs.associateBy { fingerprint }`; two duplicate rows for one track share a fingerprint, so
`associateBy` kept one and silently discarded the other. Removing the duplicates removes the
collision.

## Sync consequences, accepted

`getAllSongsList()` now filters tombstones, which changes `SyncOrchestrator` in both directions and
both are wanted: `push()` stops uploading documents for songs that no longer exist (#91's third
consequence, fixed for free), and `pull()` can no longer resurrect a tombstone behind the
reconciler's back — resurrection stays the scanner's job.

Re-link sets `lastModified = now`, which is required: carrying the old value forward could leave it
below `lastSyncTime`, and `push()`'s filter would then never send the merged row at all. The cost
is that `ConflictResolver.resolveSongMetadata` resolves `rating` last-write-wins, so a freshly
stamped local row beats a remote rating written since the last sync. `playCount` and `lastPlayed`
are max-wins and lose nothing. The exposure is a *rating* set on another device inside the window
between the last sync and the re-link — narrow, and the alternative silently drops the re-linked
data from sync entirely.

Tombstones are stored and sync-*visible* but are **not** propagated to Firestore by this change.
The column shape does not preclude it: `Long` epoch ms with `0` meaning live is exactly
`PlaylistEntity.deletedAt`, so adding `deletedAt` to `FirestoreSongMetadata` later is a field
addition, not a migration.

## Deviations from the plan

Three, all small, none changing the design:

1. **A Phase 0 commit exists** (`300c5e6`), which the plan's Rollout does not list a message for.
   It contains only the `refreshLibrary` timing span, so it can be checked out directly to capture
   the "before" measurement against the untouched `upsertSongs` path.
2. **`SongAudioMetadataEqualsTest` is table-driven rather than `@ParameterizedTest`.**
   `junit-jupiter-params` is not a project dependency and the plan does not sanction adding one.
   The per-column table is intact and asserted in one pass that names *every* uncompared column,
   plus a guard that the table still has 13 entries.
3. **Two extra fakes needed updating** — `FakePlaylistDao` and `FakeListeningHistoryDao` in
   `SyncOrchestratorTest`, which the plan lists only `FakeSongDao` for. They implement the DAO
   interfaces directly, so `repointSongId` is a compile error there until stubbed.

The `test(library):` commit from the plan's Rollout was not made as a separate commit: tests land
inside the phase that introduces the code they cover, which is what the phase descriptions
themselves specify (Phase 3 "covered by new `SongDaoTest` … cases", Phase 4 "the full
`LibraryReconcilerTest` suite lands here").

## Tests

**36 new tests**, all compile. The unit half passes offline; the instrumented data-layer half was
device-run green on 2026-09-08 (see [What is still open](#what-is-still-open)).

| File | New | Runs offline? |
|------|-----|---------------|
| `LibraryReconcilerTest` (new) | 23 | No — instrumented |
| `ListeningHistoryDaoTest` (new) | 4 | No — instrumented |
| `SongDaoTest` | +14, −2 | No — instrumented |
| `PlaylistDaoTest` | +3 | No — instrumented |
| `SyncPlayerDatabaseMigrationTest` | +1 | No — instrumented |
| `SongAudioMetadataEqualsTest` (new) | 4 | **Yes** |
| `SongRelinkKeyTest` (new) | 5 | **Yes** |

Unit suite: **384 passing, 0 failures.** The two removed cases are `upsertSongs_*`, deleted with
the method (Q4).

Note the standing constraint: `SongDaoTest` runs against real SQLite and **cannot** assert "N
`UPDATE` statements were issued". Every #92 claim is therefore tested as observable state —
`summary.updated`, and an untouched `lastModified` used as a write sentinel — and must be measured
for real on the device.

The six silent-failure predicates (R8) each have a named regression test. Two are worth knowing
how to break: `getSongsByArtist_excludesSoftDeleted_andStillMatchesEitherArtistColumn` only fails
on unbracketed `OR` if a *tombstoned* row matches on `artist` while a *live* row matches on
`albumArtist`, and `getAllPlaylistsWithCount_countsOnlyLiveSongs_andStillReturnsEmptyPlaylists`
only fails on a `WHERE`-placed predicate if a playlist has no live songs at all.

## What is still open

- [x] **Phase 0 baseline** — captured 2026-09-08, see [Measurement](#measurement).
- [x] **Migration over a real database** (R4) — verified lossless, see above.
- [x] **Phase 6 after-measurement** — captured, table filled.
- [x] **Fill in the before/after table** — done.
- [x] **Device-run instrumented suite — data layer.** `connectedDebugAndroidTest` on the S22 Ultra,
      2026-09-08: **`LibraryReconcilerTest` 23/23, `SongDaoTest` 41/41, `PlaylistDaoTest` 24/24,
      `ListeningHistoryDaoTest` 4/4, `QueueDaoTest` 5/5, `SyncPlayerDatabaseMigrationTest` 2/2,
      `SongMediaItemInstrumentedTest` 5/5 — all pass.** The offline gates' 384 unit tests also pass
      independently.
- [ ] **Device-run instrumented suite — UI screens.** 24 Compose-screen tests
      (`SongItemTest`, `SeekBarTest`, `PlayerControlsTest`, `AlbumDetailScreenContentTest`,
      `LibraryScreenTest`) failed with `"No compose hierarchies found in the app — the Activity …
      did not launch"`, on **all three** attempts. Cause is environmental: the device keyguard was
      showing (`KeyguardStateMonitor mIsShowing=true`) and `wm dismiss-keyguard` cannot clear a
      secure lock, so `createAndroidComposeRule<ComponentActivity>()` could not bring its Activity
      to the foreground. Unrelated to this change (data-layer only; other heavy screen suites —
      `NowPlayingScreenContentTest` 22/22, `MiniPlayerBarTest` 33/33, `SettingsScreenContentTest`
      12/12 — passed in the same run). **Re-run with the device unlocked.**
- [ ] **Acceptance walkthrough** (#91): delete a file → present after the next scan, gone after the
      grace period; move a file → one row, play count / rating / history / playlist membership
      intact; scroll Albums → no album twice; open a playlist holding a tombstoned song → row gone,
      count matches, no crash; revoke the audio permission and refresh. Not run — needs physical
      file changes on the device and visual QA. Note: the test DB carries **no orphan rows**
      (`stored == scanned == 1330` on every scan), so the duplicate-album case cannot be reproduced
      against it — that path is covered by `duplicateAlbum_collapsesToOneAfterReconcile` (passing).
      Revoking the audio permission makes `PermissionHandler` block `HomeScreen` entirely, so the
      scan never runs and the guard is not exercised that way — the guard's real trigger (a short
      non-empty scan) is covered by `emptyScan_*` / `scanBelowHalfTheStoredCount_*` (passing).
- [ ] **Regenerate the baseline profile.** `app/src/release/generated/baselineProfiles/*.txt` still
      names `upsertSongs`. A stale rule is ignored at install time, so this is not urgent, but the
      profile is now slightly out of date.

### Measurement

Captured 2026-09-08 on the S22 Ultra (`SM-S908B`, Android 16), release-key debug build, real
library of **1,330 tracks** (not 1,376 — the roadmap's figure is from an earlier device state).
Each scan triggered by a cold start (`am force-stop` + `am start`, which fires `HomeScreen`'s
`LaunchedEffect(Unit)` → `refreshLibrary()`); the `System.nanoTime` span wraps scan + reconcile
identically to a pull-to-refresh. `tookMs` = reconcile only; `totalMs` = scan + reconcile.

| Scenario | Before (`300c5e6`, `upsertSongs`) | After (branch tip) |
|----------|-----------------------------------|--------------------|
| Steady-state scan, unchanged library (×5 before / ×5 after) | **3307 / 3442 / 3464 / 3451 / 3345 ms** — 1,330 UPDATEs every scan | **totalMs 691 / 760 / 922 / 1040 ms**, reconcile 432–644 ms — `updated=0 unchanged=1330`, **0 writes** |
| First post-migration scan (one-off, `displayName` backfill) | n/a | totalMs **1476 ms**, reconcile 1222 ms — `updated=1330`; still faster than one "before" scan, and does **not** touch `lastModified` (no spurious sync push) |

Steady-state `refreshLibrary` dropped from **~3.4 s to ~0.8 s** (~4×), and the per-scan write
volume from **1,330 rows to 0**. One `totalMs` outlier of 2166 ms was observed on the "after" side
with reconcile still at 432 ms — the extra ~1.7 s was in `MediaStoreScanner.scanSongs()` (MediaStore
contention), not the write path.

### Migration over a real database (R4) — verified

Installed the tip over the v9 install; first launch ran `MIGRATION_9_10` on the live 1,330-row DB.
Post-migration: `user_version = 10`, all three columns present, and every count identical —
1330 songs, 465 distinct albums, 197 play-counted tracks (sum 199), 1 rating, 199 listening-history
rows, 5 playlist entries. `deletedAt` / `firstMissedAt` all 0, `displayName` fully backfilled. No
data loss.
