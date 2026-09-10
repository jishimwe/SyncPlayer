---
type: plan
feature: daily-driver
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/daily-driver
---

# Daily-driver roadmap

**Goal**: replace the Samsung default music player (local) and YouTube Music (streaming) with
SyncPlayer as the phone's only music app.

**Written**: 2026-09-04, against `45dc3e5`, measured on the S22 Ultra / Android 16 with a
1,376-track library and a release (R8) build.

This is a programme plan, not a screen refinement. It sits alongside [[status]] and the audit
backlog (issue #78); it does not replace either. Where an item is already tracked, the issue
number is given rather than restated.

**Tracked as issue #99.** The same review as a readable page:
https://claude.ai/code/artifact/ede5807b-b5dd-4d83-85e5-cb3f589242c7

---

## Where this stands — 2026-09-09

Reviewed against `33afa9d`, with every Phase A claim checked in the code rather than taken from
the issue tracker.

| Phase | State |
|-------|-------|
| **A** — stop it feeling slow | ✅ **Complete.** #84–#90 all closed and verified on `main`. Two loose ends: the p99 acceptance number has not been re-measured since A1, and **A8** — folded into #90 on a wrong assumption — is still unfixed and now has no issue. |
| **B** — make the library trustworthy | 🔨 **Half.** B1/B2 (#91/#92, PR #121) and B3 (#96) landed. **#97**, **#93** and **#94** open. |
| **C** — the features a daily driver needs | 🔲 **Not started.** #95 open; every feature in the table below still returns zero matches across the main source set. |
| **D** — the streaming question | ✅ **Decided** 2026-09-06 — stay local-only, #98 closed. |
| **E** — polish | 🔨 Six of the eight issues listed here have since closed; **#78** and **#67** remain. |

**The one measurement that matters next**: cold-launch-then-scroll p99 on the S22 Ultra. A1 alone
took it to ~44ms and attributed the rest of the tail to A4/A5/A7 — all three of which have since
landed, and none of which has been measured.

---

## The verdict up front

The app is closer than it feels. The architecture is sound, the refined screens are genuinely
good, and 342 unit + 187 instrumented tests pass. Three things stand between it and daily use:

1. **It is not actually slow — it is slow *once*.** Measured, the jank is concentrated in the
   first pass over any screen and disappears on the second. That is a fixable build-configuration
   problem, not a rewrite. *Resolved — the whole of Phase A landed between 2026-09-04 and
   2026-09-06; only the re-measurement and A8 remain.*
2. **The library cannot be trusted.** Nothing ever removes a song row. That single omission
   explains the duplicate-album defect and means the library drifts further from the truth the
   longer the app is used. *Resolved — B1/B2 landed on `fix/91-library-reconciliation` (PR #121),
   2026-09-08.*
3. **It is missing the small features that make a player liveable** — sleep timer, equalizer,
   playback speed, gapless. None are hard; there are simply zero of them today.

The YouTube Music half is a separate, much larger decision — see Phase D.

---

## What the measurements actually say

Release build, R8 enabled, 1,376 tracks, same list and same gesture each time, `dumpsys gfxinfo`.

| Scenario | Janky frames | p50 | p90 | p95 | p99 | Slow UI thread |
|----------|--------------|-----|-----|-----|-----|----------------|
| Cold launch → first scroll (run 1) | **6.74%** | 8ms | 13ms | 57ms | **101ms** | 12 |
| Cold launch → first scroll (run 2) | **6.01%** | 9ms | 13ms | 53ms | **89ms** | 11 |
| Warm re-scroll, playing | 0.94% | 9ms | 12ms | 14ms | 19ms | 2 |
| Warm re-scroll, paused | 1.46% | 10ms | 13ms | 16ms | 28ms | 3 |

The display was at 60Hz, so the budget is 16.7ms per frame.

Two conclusions, and the second one killed the obvious hypothesis:

- **The median frame is fine everywhere.** p50 never exceeds 10ms. The problem is entirely in the
  tail: a p99 of ~100ms on the first pass is a six-frame stall, which is exactly the "hitch" that
  reads as an unpolished app.
- **The 500ms playback tick is *not* the cause.** Scrolling while playing (0.94%) is no worse than
  scrolling while paused (1.46%). An earlier reading that suggested otherwise was measuring
  cold-cache cost that happened to coincide with playback. The tick is still worth fixing (A7 and
  A8 below) for battery and disk-write reasons, but it is not why the app feels laggy.

**GPU time is never the bottleneck** — p50 2ms, p99 8ms. Every dropped frame is CPU on the UI
thread. That points at first-pass class loading and JIT, which is precisely what a baseline
profile addresses, and at work that should not be on the main thread at all.

---

## Phase A — stop it feeling slow

The whole phase is configuration and threading. No feature work, no redesign.

### A1 · Baseline profile (the single highest-value change) — #84

There is no baseline profile and no `androidx.profileinstaller` dependency anywhere in
`gradle/libs.versions.toml` or `app/build.gradle.kts`. Every Compose class, every Room query
implementation and every Coil decoder is interpreted then JIT-compiled on first use — which is
exactly the tail measured above.

Add a `:baselineprofile` module with the Macrobenchmark plugin, generate a profile that covers
launch → songs scroll → albums scroll → open Now Playing → open queue, and ship it. Expect the
p95/p99 first-pass numbers to come down substantially; re-measure with the table above as the
before.

This also gives the project its first real performance harness, which [[status]] currently lists
as a deliberate gap ("no test in the suite can see a restyle").

#### Landed — 2026-09-06

`:baselineprofile` module added (`com.android.test` + `androidx.baselineprofile` 1.5.0-rc02),
`androidx.profileinstaller` on `:app`. Profile checked in at
`app/src/release/generated/baselineProfiles/` (36,709 baseline rules, 33,597 startup) and packaged
into the release APK (`assets/dexopt/baseline.prof`). Regenerate on a device with
`.\gradlew.bat :app:generateReleaseBaselineProfile`.

**Two build issues surfaced and were handled:**

- **R8 × Media3 `VerifyError`.** The plugin's default startup-profile DEX-layout optimization
  makes AGP 9.0.1's R8 miscompile `MediaCodecRenderer.processOutputBuffer` — every `release`
  build crashed on launch in `PlaybackService.onCreate`. Fixed with
  `baselineProfile { dexLayoutOptimization = false }`; the profile is still installed and
  AOT-compiled at runtime (the actual win), only primary-dex class ordering is given up. The
  same crash in the plugin's `benchmarkRelease` variant is **not** cleared by that flag, so
  `StartupBenchmark` / `ScrollBenchmark` (the Macrobenchmark before/after) cannot run yet — they
  are kept as harness for when the R8 bug is fixed. Measurement below was taken with
  `dumpsys gfxinfo` on the real `release` build.
- On a fresh install the profile is only AOT-compiled by the background dexopt job. Force it for
  measurement with `adb shell cmd package compile -f -m speed-profile com.jpishimwe.syncplayer`.

**Before / after** — S22 Ultra, 60 Hz forced, 1,377-track library, release (R8) build, identical
14-swipe first-scroll gesture over the Songs list, `dumpsys gfxinfo` per run. "Before" =
`cmd package compile --reset` (no AOT); "after" = profile compiled `speed-profile`.

| Scenario | Janky | p50 | p90 | p95 | p99 | Slow UI thread |
|---|---|---|---|---|---|---|
| Cold → first scroll, **before** (run 1) | 6.69% | 12ms | 20ms | 36ms | 73ms | 24 |
| Cold → first scroll, **before** (run 2) | 7.26% | 12ms | 19ms | 32ms | 73ms | 24 |
| Cold → first scroll, **after** (run 1) | 2.48% | 10ms | 13ms | 14ms | 69ms | 7 |
| Cold → first scroll, **after** (run 2) | 2.98% | 11ms | 18ms | 19ms | 44ms | 10 |
| Cold → first scroll, **after** (run 3) | 3.56% | 11ms | 17ms | 20ms | 44ms | 12 |

Janky frames roughly halved (~7% → ~3%), p95 halved (~34ms → ~19ms), Slow-UI-thread events
24 → ~10, p99 ~73ms → ~44ms. **The p99 < 40ms acceptance bar is not met by A1 alone** — what
remains in the tail is genuine main-thread work (the locale `Collator` sort on first data
emission, `Palette.generate`, the DataStore write), i.e. exactly A4 / A5 / A7. A1 removed the
JIT/class-load tail; the rest of Phase A closes the gap.

### A2 · The Compose test framework is in the release APK — #85

`app/build.gradle.kts:96` declares `implementation(libs.androidx.ui.test.junit4)` — a production
dependency on the Compose UI **test** framework. It belongs in `androidTestImplementation` (where
it is already correctly declared as `libs.androidx.compose.ui.test.junit4`). Remove line 96.

#### Landed — 2026-09-04, PR #103

`d15c91c` — the `implementation` line is gone. The dependency survives only as
`androidTestImplementation`, so the test framework no longer ships to users.

### A3 · The Compose BOM is being overridden — #86

`libs.versions.toml` pins Compose artifacts three different ways while also applying BOM
`2026.01.01`:

- `androidx.compose.material3:material3` — BOM-managed (line 60) **and** pinned to `1.4.0` (114)
- `androidx.compose.ui:ui-graphics` — BOM-managed (55), pinned `1.10.4` (119), pinned `1.10.6` (120)
- `androidx.compose.ui:ui-test-junit4` — pinned `1.10.2` (25)

`app/build.gradle.kts` then declares both `material3` entries (85, 95) and both `ui-graphics`
entries (100, 101). Gradle resolves highest-wins, so the app runs a mix of Compose versions the
BOM never validated together. Delete the pinned duplicates, keep the BOM-managed aliases, and let
the BOM do its job.

#### Landed — 2026-09-06

`d2444ba` — the pinned `material3`, `ui-graphics` and `ui-test-junit4` duplicates are out of both
`gradle/libs.versions.toml` and `app/build.gradle.kts`; the BOM is now unopposed. An earlier
attempt (`6081435`) did not survive the AGP 9.3.2 toolchain rebase and was redone.

### A4 · The whole library is sorted on the main thread — #87

`LibraryViewModel` sorts songs, albums and artists inside `.map { }` operators that sit *between*
the Room flow and `stateIn(viewModelScope)`. There is **no `flowOn` anywhere in the main source
set** and **no `Dispatchers.` reference anywhere in the UI layer**, so those `map` blocks run on
`Dispatchers.Main`. With 1,376 tracks that is a locale-aware `Collator` sort of the entire library
on the UI thread, re-run on every database change and every sort or filter change.

`MetadataViewModel` has the same shape.

Fix: `.flowOn(Dispatchers.Default)` below each sort, and audit the other ViewModels for the same
pattern. Cheap, contained, and it removes the largest single block of main-thread CPU in the app.

#### Landed — 2026-09-04, PR #104

`220da3a` — `.flowOn(defaultDispatcher)` under all three sorts in `LibraryViewModel`
(`LibraryViewModel.kt:160`, `:184`, `:208`) and under `MetadataViewModel`'s (`:78`). The
dispatcher is injected (`@DefaultDispatcher`), so tests drive it rather than the real one.

### A5 · Palette runs on the main thread, uncached — #88

`rememberCoverSwatch` (`NowPlayingSkin.kt:141`) calls `Palette.from(bitmap).generate()` directly
inside a `LaunchedEffect`, i.e. on `Dispatchers.Main`. It requests `allowHardware(false)`, forcing
a full software bitmap. It runs on every track change, and it is shared by Now Playing, the mini
player, the queue sheet and the library grids — so several call sites can quantize the same cover
at once, and nothing is cached between them.

Fix: move the decode+generate into `withContext(Dispatchers.Default)`, and memoise by art URI in a
small LRU so the four consumers and repeat plays share one result.

#### Landed — 2026-09-04, PR #100

`ad1e033` — `rememberCoverSwatch` defers to `CoverSwatchCache` (`NowPlayingSkin.kt:151`): a
32-entry `LruCache` keyed by art URI over a `Dispatchers.Default` scope, with in-flight
deduplication so two consumers asking for the same cover at once share one `async` rather than
quantizing it twice.

### A6 · The song table has no indices — #89

`Song` (`model/Song.kt`) declares only `@PrimaryKey val id`. There is not one `@Index`. Every one
of these is a full table scan over 1,376 rows:

- `getSongsByAlbum` (`albumId`), `getSongsByArtist` (`artist`, `albumArtist`)
- `getFavoriteSongs` / `getSongsByMinRating` (`rating`), `getMostPlayedSongs` (`playCount`)
- `searchSongs` / `searchAlbums` / `searchArtists` (`LIKE '%q%'`)

`getAllArtists` is the worst: it groups by `albumArtist` while running a **correlated subquery per
group** against an unindexed `artist` column, and then orders by `artist` — a column that is not
the grouping key, so the ordering is taken from an arbitrary row of each group.

Add indices on `albumId`, `artist`, `albumArtist`, `rating`, `playCount`; bump the schema version
with a migration. Consider FTS4 for search rather than leading-wildcard `LIKE`, which no index can
serve.

#### Landed — 2026-09-06

`55c48ea` — all five indices on `Song` (`Song.kt:20-24`), schema v9 via `MIGRATION_8_9`, which
carries #96's `disc` column in the same bump. `getAllArtists`'s arbitrary-row ordering was fixed
separately (`a1da98b`, 2026-09-08): it now orders by its own grouping key.

**Not done, deliberately**: FTS4. `searchSongs`, `searchAlbums` and `searchArtists` still use
leading-wildcard `LIKE` (`SongDao.kt:262`, `:275`, `:302`), which no index can serve. Worth
revisiting only if search shows up in a measurement.

### A7 · A disk write twice a second during playback — #90

`PlayerRepositoryImpl.startPositionUpdates()` runs a 500ms loop that calls `persistCurrentState()`
on every tick. Each call joins the entire queue's media IDs into a comma-separated string — 1,136
items in the session measured here — and commits a DataStore edit. That is a serialise-and-fsync
twice a second for the whole time music plays.

Fix: persist the queue *contents* only when the queue actually changes, and persist position on a
much coarser cadence (every ~5s, plus on pause / track change / `onStop`). The two have completely
different change rates and should not share a write path.

#### Landed — 2026-09-04, PR #102

`64d46b9` — exactly that split. The tick now calls `persistPosition()`, a single-key write, and
only every tenth tick (`POSITION_PERSIST_INTERVAL_TICKS`, ~5s). The full `persistCurrentState()`
— the one that joins every queue media id into a string — is left to the listener callbacks that
fire when the queue, track or play state actually changes.

### A8 · The playback tick invalidates the root of the tree — **still open, untracked**

`NavGraph.kt:90` reads the whole `PlayerUiState` — `currentPosition` included — at the top of the
navigation graph, and `HomeScreen.kt:72` reads it again. Every 500ms the root composable body
re-executes and re-allocates every lambda it passes down.

Measured, this is not currently the dominant cost, so it ranks below A1–A7. It is still worth
fixing: expose position as a separate narrow flow (or a `() -> Long` provider) so only the seek
bar and the mini player's countdown depend on it. Note that issue #63 already fixed the
*downstream* recomposition costs; this is the upstream invalidation that remains.

#### Still open — reviewed 2026-09-09

A8 was folded into #90 on the assumption that one fix would serve both. It did not: #90 changed
the *persistence* cadence, not the *state* cadence. Verified on `33afa9d` —
`PlayerRepositoryImpl.kt:231` still writes `currentPosition` into `_playbackState` on every 500ms
tick, and `NavGraph.kt:69` still collects the whole `uiState` at the root of the graph.

With #90 closed, **A8 has no issue of its own.** Either open one or retire it deliberately — but
decide it after the Phase A re-measurement, which is what says whether the tail still cares.

---

## Phase B — make the library trustworthy

### B1 · Nothing ever removes a song (fixes the duplicate-album defect) — #91

`SongRepositoryImpl.refreshLibrary()` is two lines: scan MediaStore, `upsertSongs`. `upsertSongs`
is `insertAllIgnore` + a per-row metadata update. **`SongDao.deleteAll()` is called from exactly
one place in the repository — a test.** No production path removes a row, ever.

Consequences, in order of how much they hurt:

1. A track deleted from the phone stays in the library forever and fails when played.
2. When MediaStore re-IDs a file — a move, a rename, an SD remount, a re-index — the new ID is
   inserted while the old row survives. **This is the most probable root cause of the
   duplicate-albums defect** that [[status]] calls "the worst; it makes the library look broken":
   `getAllAlbums` groups by `albumId`, so one album carrying two IDs renders as two tiles with
   disagreeing counts.
3. Play counts and ratings scatter across the orphans, so the sync product silently pushes
   metadata for songs that no longer exist.

Fix: make the scan authoritative. Diff the scanned ID set against the stored one and delete the
difference in the same transaction. Because (2) means real metadata can be stranded on an orphan
row, do it in two steps — first ship a fingerprint-based re-link that moves `playCount` / `rating`
/ `lastPlayed` from a disappearing row onto its replacement (`SongFingerprint` already exists for
the cross-port sync work and is the natural key), *then* delete what is left over. Deleting first
would throw away listening history the user cares about.

#### Done — 2026-09-08, PR #121

Fixed together with B2 on `fix/91-library-reconciliation` (PR #121) — both needed the same
scanned-vs-stored diff. `LibraryReconciler` replaces `upsertSongs`: strict 1:1
fingerprint-plus-filename re-link moves `playCount` / `rating` / `lastPlayed` and repoints history
and playlist membership before hard-deleting the matched old row; anything unmatched tombstones
only after a 24-hour miss streak. Schema v10 adds `deletedAt`, `firstMissedAt` and `displayName`;
all 28 read queries filter tombstones.

Verified on the S22 Ultra, 2026-09-08: `MIGRATION_9_10` over the real v9 database is lossless
(every count identical, `displayName` backfilled), and the data-layer instrumented suite is green
— `LibraryReconcilerTest` 23/23, `SongDaoTest` 41/41, `SyncPlayerDatabaseMigrationTest` 2/2, plus
`PlaylistDao` / `ListeningHistoryDao` / `QueueDao`. Residual, tracked in
[[library-reconciliation-design]]: the #91 manual acceptance walkthrough (physical file
delete/move) and a re-run of the Compose-**screen** instrumented tests, which a locked device
keyguard blocked in the same session.

### B2 · The scan issues one UPDATE per track — #92

`SongDao.upsertSongs` wraps an `insertAllIgnore` and then a `songs.forEach { updateAudioMetadata(...) }`
— 1,376 individual statements per scan, inside one transaction, including for the overwhelming
majority of rows where nothing changed. Use `@Upsert`, or diff against the stored rows and update
only what actually differs.

#### Done — 2026-09-08, PR #121

Same change as B1. The diff writes only rows whose provider-owned columns actually differ.
Measured on the S22 Ultra against a real 1,330-track library (`300c5e6` is the "before" build,
the timing span alone on top of `main`): steady-state `refreshLibrary` dropped from **~3.3–3.5 s
to ~0.7–1.0 s**, and the per-scan write volume from **1,330 `UPDATE`s to 0**
(`updated=0 unchanged=1330`). The one-off post-migration `displayName` backfill scan is 1,476 ms
and does not touch `lastModified`. `upsertSongs` is deleted. Full table in
[[library-reconciliation-design]].

### B3 · Disc-encoded track numbers *(known defect)* — #96

`MediaStoreScanner.kt:100` stores MediaStore's `TRACK` raw, which encodes `disc * 1000 + track`.
`AlbumDetailScreen.kt:165` already works around it with `trackNumber % 1000`. Add a `disc` column,
split on scan, migrate, and drop the workaround.

#### Done — 2026-09-06, completed 2026-09-07

`6b0789b` added the `disc` column (schema v9, alongside #89's indices), split the raw MediaStore
value in `decodeDiscAndTrack`, ordered `getSongsByAlbum` / `getSongsByArtist` by
`(disc, trackNumber)` and dropped `AlbumDetailScreen`'s `% 1000` workaround.

A follow-up on 2026-09-07 closed the other half: `updateAudioMetadata` never wrote `disc` and
`insertAllIgnore` skips existing rows, so after `MIGRATION_8_9` backfilled every row to 1, no
scan could ever correct a multi-disc album on an upgraded install. `disc` is now in both the
compare set and the `UPDATE`.

**Deferred**: per-disc section headers on the album screen. The refined numeral-led list has no
obvious slot for them, so ordering is fixed but the headers remain an open design question.

**Resolved 2026-09-10 under #123.** Three directions were drawn against exactly that objection and
C won — a band of raised ground rather than anything competing with the numeral column. Merged
after a device COMPARE. See [[album-disc-separator-design]].

### B4 · `Rating.FAVORITE` collides with 5★ *(known defect)* — #97

Same enum value, so a favourite cannot also be rated. Separate favourite into its own boolean
column; it is a sync-visible schema change, so it wants its own migration and a conflict-resolver
review.

### B5 · Library metadata hygiene — #93

Visible on the device in under a minute of use:

- **`<unknown>` as an artist covering 20 songs across 15 albums** — one tile that is really a
  junk drawer.
- **The same artist listed twice under different scripts** — `(G)I-DLE` and `(여자)아이들` are
  separate tiles with separate album counts.
- **An album titled `-77.82x-78.29`**, and a "Samsung" album that is almost certainly a bundled
  system file passing the `IS_MUSIC = 1` filter.

None of these are bugs in the scanner exactly; they are the reality of a real music folder. A
daily driver needs a way to fix them: an artist-alias merge, an in-app tag edit for at least
title/artist/album, and a way to hide a file from the library. This is the single biggest
"feels unpolished" contributor that is not a rendering issue.

### B6 · Sync only runs while you are looking at the app — #94

`MainActivity.onResume` calls `syncOrchestrator.syncIfSignedIn()`, and that is the only trigger.
There is **no WorkManager dependency in the project at all**. For an app whose premise is
cross-device metadata sync, that means a phone that is playing music in your pocket never syncs,
and an interrupted sync never retries.

Add WorkManager: a periodic constrained sync, a one-shot expedited sync after playback ends, and
backoff on failure.

---

## Phase C — the features a daily driver needs — #95

Every one of the following returns **zero matches across the entire main source set**:

| Feature | Grep | Why it matters |
|---------|------|----------------|
| Sleep timer | `sleep`, `SleepTimer` | The single most-used feature in a bedtime music app |
| Equalizer | `Equalizer`, `AudioEffect`, `BassBoost` | Samsung Music has one; earbuds make it obvious |
| Playback speed | `setPlaybackSpeed`, `playbackParameters` | Podcasts, audiobooks, practice |
| Gapless / crossfade | `gapless`, `crossfade` | Live albums and DJ mixes break audibly without it |
| Volume normalization | `ReplayGain`, `normaliz` | Mixed-source libraries swing wildly in level |
| Lyrics | `lyric`, `lrc` | The headline reason people keep YouTube Music |
| Folder browsing | `folder` | The fallback when tags are wrong — see B5 |
| Sort direction | `ascending`, `descending` | Sort exists; you cannot reverse it |

Ordered by effort-to-value:

1. **Sleep timer** — a few hours; pure win.
2. **Sort direction toggle** — trivial; the sort infrastructure is already there.
3. **Playback speed** — one ExoPlayer call plus a control.
4. **Gapless** — largely an ExoPlayer configuration question; verify against a live album.
5. **Equalizer** — `AudioEffect` bound to the ExoPlayer audio session, plus a UI. Or, cheaper,
   an intent to the system equalizer.
6. **Lyrics** — `.lrc` sidecar files and embedded `USLT` first; online lookup is a much bigger
   scope with a licensing dimension.
7. **ReplayGain** — read the tags, apply as volume adjustment.
8. **Folder browsing** — a new library tab; ties into B5.

Also in this phase, from [[status]] and the audit:

- **Now Playing has no landscape layout.** Rotated while expanded, the cover overflows and no
  transport control is reachable. This became reachable when STA-01 (#50) stopped rotation from
  collapsing the sheet.
- **`PermissionHandler` only wraps `HomeScreen`**, so detail screens keep rendering Room-cached
  data after the permission is revoked.
- **No splash screen.** `MainActivity` does not use the core-splashscreen API.
- **Album art is MediaStore's low-resolution thumbnail** — visibly pixelated on some rows in the
  song list. Prefer the embedded artwork at the size actually being drawn.
- **The light theme is undesigned** and is what any light-mode device gets by default (#56).
  Either design it or force dark until it is designed.

---

## Phase D — the YouTube Music question — #98

**Decided 2026-09-06 — stay local-only.** Issue #98 is closed; the boundary is recorded in
[[status]] and `CLAUDE.md`. The rest of this section is kept as the rationale behind that call.

This is the one part of the goal the current architecture does not reach, and it deserves an
explicit decision rather than a backlog entry.

SyncPlayer is a **local** player. `SyncProvider` syncs *metadata* with YouTube Music; it does not
play anything from it. Replacing YouTube Music means one of:

| Option | What it costs | What you get |
|--------|---------------|--------------|
| **Stay local-only** | Nothing | Keep YTM installed for streaming and discovery. SyncPlayer becomes the local player and the metadata hub — which is what it is already designed to be. |
| **Own the files** | Time, and the friction of acquiring music | Everything you listen to becomes local. The sync architecture makes play counts follow you. No streaming catalogue, no discovery. |
| **Add streaming** | A very large project — auth, an unofficial and unstable API, caching, an entirely new playback path, and terms-of-service exposure | True single-app replacement |

**Recommendation: stay local-only, and decide it deliberately.** The app's distinctive value is
the sync layer, and the roadmap above is roughly one focused month of work. Adding streaming is a
different, larger product that would stall all of it. If discovery is what YTM is really providing,
Phases A–C plus a good "recently added" surface may make the split feel fine.

This phase is a decision to record, not code to write. Nothing else in the roadmap depends on it.

---

## Phase E — polish

The audit backlog already covers this ground and should be worked as-is, not re-planned here.
When this plan was written, eight issues were open. **Six have since closed** — #37, #39, #47,
#70, #72 and #77 — leaving **#78** (the 114-finding catalogue) and **#67** (four interactions
that behave differently depending on where you meet them).

One item observed on device and worth adding: on the library grids the overflow (⋮) and play (▶)
overlay buttons render as opaque grey blocks over the artwork. [[status]] records that
`OverlayIconButton` was already squared and darkened once because it "read as a rendering
artifact" — on a light cover it still does. Worth another COMPARE pass.

Screen refinement continues in parallel; **Settings** is still the next screen and still has no
canvas, no direction and no plan.

---

## Suggested order

**Worked, in this order** — A2, A3 and A6 first (two build-file deletions plus one annotation and
a migration); then A1, so that nothing measured afterwards was measuring JIT noise; then A4, A5
and A7; then B1 and B2 together, since both needed the same scanned-vs-stored diff; then B3.
Phase D was decided along the way.

**What is left, in order:**

1. **Re-measure cold-launch-then-scroll on the S22 Ultra.** Everything Phase A promised is in the
   build and none of it has been measured together. The phase cannot be closed without the
   number, and the number is what decides item 2.
2. **Settle A8** — open an issue for it or retire it deliberately, on the strength of (1).
3. **C1–C3** — sleep timer, sort direction, playback speed. Small, and they immediately change
   how the app feels to live with.
4. **Close the two residual #91 gates** — the manual delete/move acceptance walkthrough, and the
   Compose-**screen** instrumented re-run that a locked keyguard blocked.
5. **B5 and B6** — library-hygiene tooling and background sync.
6. **B4 (#97)**, the last known defect, whenever its sync-visible schema change is convenient to
   carry.

Everything after that is Phase C's larger features and the two remaining Phase E issues.

## Acceptance for the phase as a whole

- [ ] Cold-launch-then-scroll p99 under 40ms on the S22 Ultra, from ~95ms at the start — **not
      re-measured since A1**, which left it at ~44ms with A4/A5/A7 still to come
- [x] No `Collator` sort, `Palette.generate` or DataStore write on `Dispatchers.Main` — 2026-09-04
      (A4/A5/A7). `persistCurrentState()` still joins the queue ids on the main thread, but only
      when the queue, track or play state actually changes — never on a tick
- [x] A deleted file disappears from the library on the next scan, with its play count re-linked
      if the file merely moved — 2026-09-08 (#91); the manual walkthrough is the open check
- [x] No album appears twice — 2026-09-08 (#91), same open check
- [ ] Sleep timer, playback speed and sort direction shipped
- [x] The streaming decision recorded in [[status]] — 2026-09-06, stay local-only (#98)
- [ ] The four offline gates green, and the instrumented suite device-run — green at PR #121
      except the Compose-**screen** instrumented re-run
