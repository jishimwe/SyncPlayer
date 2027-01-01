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
**Second full pass**: 2026-09-10, against `b39fc2c`.

This is a programme plan, not a screen refinement. It sits alongside [[status]]; where an item is
already tracked, the issue number is given rather than restated.

**Tracked as issue #99.** The same review as a readable page:
https://claude.ai/code/artifact/ede5807b-b5dd-4d83-85e5-cb3f589242c7

---

## Where this stands — 2026-09-10

Reviewed against `b39fc2c`. The first pass was a **performance and library-integrity** review: it
read the ViewModels, the DAOs, the scan path and the build files, and it was right about all of
them. The second pass widened to the areas it never opened — **the sync layer, the service, the
widget, R8 output, the manifest and the DI graph** — and that is where everything new is.

| Phase | State |
|-------|-------|
| **A** — stop it feeling slow | ✅ **#84–#90 all landed and verified.** Not closable: the p99 acceptance number has never been re-measured, **A8** is still unfixed and deliberately untracked pending that number, and the second pass added **A9–A13** (A9/A10 filed as **#128**). **A11 fixed 2026-09-11** by #94. |
| **B** — make the library trustworthy | 🔨 **Half.** B1/B2 (#91/#92, PR #121) and B3 (#96, closed out by #123) landed. **B6 (#94) shipped 2026-09-11** (PR #132) — WorkManager, and it closed **A11** and **S9** with it. Its box 1 passed on two devices 2026-12-23, and #94 is closed. **#93 now has a full plan** ([[library-hygiene-plan]], 2026-09-10, uncommitted) — read S1 (#127) and S6 before starting it. **#97** open; **B7–B12** added, and **B12 (#129) is duplicate albums back on the device.** |
| **C** — the features a daily driver needs | 🔲 **Not started.** #95 open; every feature in the table below still returns zero matches across the main source set. One entry (gapless) is probably mis-stated — see C4. |
| **D** — the streaming question | ✅ **Decided** 2026-09-06 — stay local-only, #98 closed. |
| **E** — polish | ✅ **Empty.** All eight issues listed here have closed, #78 and #67 included. |
| **S** — the sync layer *(new)* | 🔨 **S1 is done**: keep rules (`531a651`), the minified-build gate (`7d8d434`), and its hardening (`12afba1`, 2026-09-22) so the gate discovers its own subjects. The **two-device round-trip** passed 2026-12-23, and #127 is closed. **S9 closed** and **S3 half-closed** by #94. **S2, S4–S8 untouched** — S4 now has a number: **~106 s to push 1,330 songs**, measured on device. |
| **G** — release engineering *(new)* | 🔲 Not started. Lint has never gated anything; there is no crash reporting. Backup is decided (#180, G5). |

**The three things that should happen next, in order:**

1. ✅ **S1 (#127) — code-complete 2026-09-22.** R8 obfuscated the app's own Firestore model classes,
   so every `pull()` in a release build deserialised to defaults. Keep rules `531a651`, gate
   `7d8d434`, gate hardening `12afba1`. **It no longer blocks [[library-hygiene-plan]]**, whose five
   extra fields and new synced collection are now gated automatically. **The two-device round-trip
   passed 2026-12-23**, and the issue is closed — see S1 below.
2. ✅ **A9 (#128) — fixed 2026-09-13.** The widget's full-resolution album art decode is now
   downsampled, cached and pre-warmed off `Dispatchers.Main`; jank measured back to the
   widget-removed baseline. It did **not** reproduce #125's ~460ms drought, so #125 stays open.
3. **Re-measure cold-launch-then-scroll p99.** Everything Phase A promised is in the build and
   none of it has been measured together. It is what decides A8. **This is now the top item.**

**Two defects surfaced on device on 2026-09-10**, both now filed. Both belong here rather than in
the audit backlog:

- **Three duplicate *The Ultimate Collection* albums (#129)** — each "2 songs", one single-disc, the other
  two carrying discs `{3,4}` and `{2,3}`. It is the *one* defect B1 was supposed to end, so it
  needs a root cause before Phase B can be called half-done rather than done — but the disc split
  suggests it is **not** a #91 residual at all, and is instead a box set that MediaStore assigned
  three `albumId`s to. If so the question becomes whether `albumId` is the right grouping key,
  which is a bigger decision than #91 was. **Diagnose before #93.** See **B12**.
- **The home pivot can desync from its pager (#130)** — repro: tap a tab label, then immediately tap the
  filter field. The label is driven straight off the flow while the content waits on a suspending
  `animateScrollToPage`; interrupt that animation and nothing ever restarts it. Phase E material.

---

## The verdict up front

The first pass said three things stood between the app and daily use. Two are resolved and the
third is unchanged — but the second pass found a fourth, and it outranks all of them.

1. **It is not actually slow — it is slow *once*.** *Resolved for the causes identified* — the
   whole of Phase A landed 2026-09-04 to 2026-09-06. Three new main-thread costs were found on
   the second pass (A9, A10, A11), none of them on the scroll path the first pass measured.
2. **The library cannot be trusted.** *Resolved* — B1/B2 landed on `fix/91-library-reconciliation`
   (PR #121), 2026-09-08. But see A11: the reconciler's only trigger is "the user opened Home",
   which is both more often and less reliable than the design assumed.
3. **It is missing the small features that make a player liveable.** Unchanged. Zero of them exist.
4. **The sync layer has never been reviewed, and it does not survive R8.** New. `push` writes a
   string-keyed map and works; `pull` calls `toObject()` on the app's own data classes, which R8
   renames, so every pulled document comes back as all-defaults. The failure is silent, asymmetric
   (the pushing device sees nothing wrong) and in one case destructive. Nothing in the suite can
   see it — every sync test fakes `SyncRepository`, and all four gates build `debug`.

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

- **The median frame is fine everywhere.** p50 never exceeds 10ms. The problem is entirely in the
  tail: a p99 of ~100ms on the first pass is a six-frame stall.
- **The 500ms playback tick is *not* the cause.** Playing (0.94%) is no worse than paused (1.46%).
- **GPU time is never the bottleneck** — p50 2ms, p99 8ms. Every dropped frame is CPU on the UI
  thread.

**Two caveats on this table, both learned since.** `gfxinfo` counts frames the app *drew*, so it
is blind to a defect that lives in the frames it did not — which is exactly what #125 turned out
to be. And this gesture is a **library scroll**; nothing here exercises a track change, which is
where A9, A10 and #125 all live. The re-measurement in item 3 above needs a track-change script
as well as a scroll script.

---

## Phase A — stop it feeling slow

The whole phase is configuration and threading. No feature work, no redesign.

### A1 · Baseline profile (the single highest-value change) — #84

There was no baseline profile and no `androidx.profileinstaller` dependency. Every Compose class,
Room query implementation and Coil decoder was interpreted then JIT-compiled on first use.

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
  `baselineProfile { dexLayoutOptimization = false }`. The same crash in the plugin's
  `benchmarkRelease` variant is **not** cleared by that flag, so `StartupBenchmark` /
  `ScrollBenchmark` cannot run yet — they are kept as harness for when the R8 bug is fixed.
- On a fresh install the profile is only AOT-compiled by the background dexopt job. Force it with
  `adb shell cmd package compile -f -m speed-profile com.jpishimwe.syncplayer`.

**Before / after** — S22 Ultra, 60 Hz forced, 1,377-track library, release (R8) build, identical
14-swipe first-scroll gesture over the Songs list, `dumpsys gfxinfo` per run.

| Scenario | Janky | p50 | p90 | p95 | p99 | Slow UI thread |
|---|---|---|---|---|---|---|
| Cold → first scroll, **before** (run 1) | 6.69% | 12ms | 20ms | 36ms | 73ms | 24 |
| Cold → first scroll, **before** (run 2) | 7.26% | 12ms | 19ms | 32ms | 73ms | 24 |
| Cold → first scroll, **after** (run 1) | 2.48% | 10ms | 13ms | 14ms | 69ms | 7 |
| Cold → first scroll, **after** (run 2) | 2.98% | 11ms | 18ms | 19ms | 44ms | 10 |
| Cold → first scroll, **after** (run 3) | 3.56% | 11ms | 17ms | 20ms | 44ms | 12 |

Janky frames roughly halved (~7% → ~3%), p95 halved (~34ms → ~19ms), Slow-UI-thread events
24 → ~10, p99 ~73ms → ~44ms. **The p99 < 40ms acceptance bar is not met by A1 alone** — the rest
is genuine main-thread work, i.e. A4 / A5 / A7.

### A2 · The Compose test framework is in the release APK — #85

`implementation(libs.androidx.ui.test.junit4)` was a production dependency on the Compose UI
**test** framework.

#### Landed — 2026-09-04, PR #103

`d15c91c` — the `implementation` line is gone; the dependency survives only as
`androidTestImplementation`.

*Note, second pass*: `app/build.gradle.kts:161` still declares
`testImplementation(libs.androidx.compose.ui.test.junit4)` in the **unit-test** source set. That
does not ship, so it is not a recurrence of A2 — but nothing in `app/src/test` uses it, and it
pulls a Compose BOM into the JVM test classpath for no reason. Delete it with A3's leftovers.

### A3 · The Compose BOM is being overridden — #86

`libs.versions.toml` pinned Compose artifacts three different ways while also applying a BOM.

#### Landed — 2026-09-06

`d2444ba` — the pinned `material3`, `ui-graphics` and `ui-test-junit4` duplicates are out of both
`gradle/libs.versions.toml` and `app/build.gradle.kts`; the BOM is now unopposed. An earlier
attempt (`6081435`) did not survive the AGP 9.3.2 toolchain rebase and was redone.

*Not finished, found on the second pass*: `app/build.gradle.kts:70-74` still carries

```kotlin
configurations.all { resolutionStrategy { force("androidx.test.espresso:espresso-core:3.7.0") } }
```

which is the same kind of hand-pin A3 existed to delete, applied to **every** configuration in the
module rather than just the test ones. Remove it and let the version catalog resolve espresso; if
it is load-bearing, the reason belongs in a comment.

### A4 · The whole library is sorted on the main thread — #87

`LibraryViewModel` sorted songs, albums and artists inside `.map { }` operators between the Room
flow and `stateIn(viewModelScope)`, with no `flowOn` anywhere in the main source set.

#### Landed — 2026-09-04, PR #104

`220da3a` — `.flowOn(defaultDispatcher)` under all three sorts in `LibraryViewModel`
(`LibraryViewModel.kt:160`, `:184`, `:208`) and under `MetadataViewModel`'s (`:78`). The
dispatcher is injected (`@DefaultDispatcher`), so tests drive it rather than the real one.

**Verified on the second pass** — those five are still the only `flowOn` call sites in the app,
and they still sit under every Collator sort. No new sort has escaped onto Main.

### A5 · Palette runs on the main thread, uncached — #88

#### Landed — 2026-09-04, PR #100

`ad1e033` — `rememberCoverSwatch` defers to `CoverSwatchCache` (`NowPlayingSkin.kt:151`): a
32-entry `LruCache` keyed by art URI over a `Dispatchers.Default` scope, with in-flight
deduplication so two consumers asking for the same cover at once share one `async`.

### A6 · The song table has no indices — #89

#### Landed — 2026-09-06

`55c48ea` — all five indices on `Song` (`Song.kt:20-24`), schema v9 via `MIGRATION_8_9`, which
carries #96's `disc` column in the same bump. `getAllArtists`'s arbitrary-row *ordering* was fixed
separately (`a1da98b`, 2026-09-08).

**Not done, deliberately**: FTS4. `searchSongs`, `searchAlbums` and `searchArtists` still use
leading-wildcard `LIKE` (`SongDao.kt:262`, `:275`, `:302`), which no index can serve. See A12 —
the cheaper half of that problem is that search is not debounced.

**Incomplete, found on the second pass**: the indices stop at the `songs` table. `listening_history`
and `playlist_songs` — both of which every history and playlist query joins against — have none.
See B8, which added them in v21. And `a1da98b` fixed the `ORDER BY` half of the arbitrary-row bug but
not the subquery half, and not at all in `searchArtists`. See B7.

### A7 · A disk write twice a second during playback — #90

#### Landed — 2026-09-04, PR #102

`64d46b9` — the tick now calls `persistPosition()`, a single-key write, and only every tenth tick
(`POSITION_PERSIST_INTERVAL_TICKS`, ~5s). The full `persistCurrentState()` is left to the listener
callbacks that fire when the queue, track or play state actually changes.

### A8 · The playback tick invalidates the root of the tree — **still open, untracked**

`NavGraph.kt:69` collects the whole `PlayerUiState` at the top of the navigation graph, and
`HomeScreen.kt` reads it again. Every 500ms `PlayerRepositoryImpl.kt:231` writes `currentPosition`
into `_playbackState`, the root composable body re-executes and every lambda it passes down is
re-allocated.

A8 was folded into #90 on the assumption that one fix would serve both. It did not: #90 changed
the *persistence* cadence, not the *state* cadence.

**Wider than recorded, second pass.** `PlayerUiState` carries **`queue: List<QueueItem>`** as well
as `currentPosition` (`PlayerUiState.kt:11`), and `NavGraph` collects the whole object. So the
root of the graph is invalidated by the position tick *and* by every queue mutation, and a
`PlayerUiState` holding a 1,376-item list is re-allocated on both. Splitting `currentPosition` out
into a narrow flow or a `() -> Long` provider is only half the fix; `queue` wants the same
treatment, since only the queue sheet reads it.

Note that #63 already fixed the *downstream* recomposition costs; this is the upstream
invalidation that remains.

**With #90 closed, A8 has no issue of its own.** Open one or retire it deliberately — but decide
it after the Phase A re-measurement, which is what says whether the tail still cares. A13 (Compose
compiler metrics) is what turns that judgement from a guess into a list.

### A9 · The widget decodes full-resolution album art on every track change — #128

`NowPlayingWidgetSections.kt:296`:

```kotlin
val bitmap = albumArtUri?.let { loadAlbumArt(context, it) }
```

sits **directly in a Glance composable body**, un-`remember`ed. `loadAlbumArt`
(`NowPlayingWidgetHelpers.kt:32`) is a blocking `contentResolver.openInputStream` plus
`BitmapFactory.decodeStream` with **no `inSampleSize` and no bounds pass** — a full-resolution
decode of the album cover, to fill a 56dp or 80dp box.

Three multipliers on top:

- `NowPlayingWidget` declares `SizeMode.Responsive(setOf(COMPACT, EXPANDED))`, so Glance composes
  the content **once per declared size** — two decodes per widget instance per update.
- `PlaybackService.updateWidget()` fires from `widgetListener` on **`onIsPlayingChanged` and
  `onMediaItemTransition`** — i.e. on every track change and every play/pause — and launches into
  `serviceScope`, which is `Dispatchers.Main` (`PlaybackService.kt:50`, `:186`).
- The result is handed to `ImageProvider(bitmap)` → `RemoteViews.setImageViewBitmap`, so the
  decoded bitmap crosses a Binder transaction to the launcher.

**This is the best untested hypothesis for #125.** That investigation ruled out main-thread
blocking, VRR throttling, decode bursts, the Palette swatch and GC — but not the widget. The
signature matches: a ~460ms drought of *undrawn* frames with the app's main thread asleep is what
a large RemoteViews transaction to the launcher looks like from inside `gfxinfo`, which only ever
counts frames the app drew.

**The experiment is one minute.** `NowPlayingWidgetUpdater.update` returns immediately when
`manager.getGlanceIds(...)` is empty, so *removing the widget from the home screen* disables the
entire path with no code change. Re-run the #125 track-change measurement with and without the
widget placed. If the drought goes away, A9 is the cause.

**Run 2026-09-13.** Release build (R8), AOT-compiled `speed-profile`, S22 Ultra, 1,330-track queue,
identical gesture each time — 10× `KEYCODE_MEDIA_NEXT` at 1.5s spacing via adb, `dumpsys gfxinfo`
reset before each run. No track-change script existed before this; the table below is the first
one.

| Widget | Run | Frames | Janky (legacy) | p50 | p90 | p95 | p99 | Missed Vsync | Slow UI thread |
|---|---|---|---|---|---|---|---|---|---|
| Placed | 1 | 758 | 32.32% | 14ms | 38ms | 81ms | 150ms | 80 | 133 |
| Placed | 2 | 744 | 33.74% | 14ms | 34ms | 81ms | 150ms | 79 | 122 |
| Removed | 1 | 461 | 19.96% | 8ms | 24ms | 30ms | 121ms | 22 | 81 |
| Removed | 2 | 426 | 12.68% | 7ms | 21ms | 40ms | 150ms | 25 | 42 |
| Removed | 3 | 423 | 10.87% | 8ms | 19ms | 44ms | 129ms | 24 | 38 |

Averages: placed 33.0% janky (legacy) / 79.5 missed vsync / 127.5 slow-UI-thread events; removed
14.5% / 23.7 / 53.7. Removing the widget roughly **halves the legacy jank rate, cuts missed vsyncs
to under a third, and cuts slow-UI-thread events by more than half** — a real, repeatable effect,
not noise (both placed runs and all three removed runs land in tight, non-overlapping bands).

**But it does not reproduce #125's ~460ms drought.** No run in either condition produced a frame
past the 150–199ms histogram bucket — p99 tops out at 150ms placed, not 400–500ms. Two read this:
either (a) `KEYCODE_MEDIA_NEXT` short-circuits some cost the original manual on-screen skip button
+ #108 deck-transition animation carries, or (b) the original ~460ms figure was a tail event this
sample size (10 transitions × 2–3 runs) is too small to catch. Either way: **A9 is confirmed as a
real, repeatable contributor to track-change jank, worth fixing regardless — but not shown to be
the sole cause of #125's original drought.** Re-run #125's original manual gesture (on-screen skip
button, Now Playing open) before closing #125 off the back of the A9 fix alone.

Fix regardless of the #125 outcome:

1. Decode with `inJustDecodeBounds` + `inSampleSize` sized to the target dp, not the source.
2. Cache the decoded bitmap by art URI (`CoverSwatchCache` already establishes the pattern).
3. Move the decode out of the composable body and off `Dispatchers.Main` — resolve it in
   `NowPlayingWidgetUpdater` and pass a bitmap or a small file through Glance state.

There is a second bug in the same place: an oversized bitmap can exceed the RemoteViews payload
limit, and `NowPlayingWidgetUpdater`'s blanket `catch (e: Exception)` swallows it — after which
the widget silently stops updating for the rest of the session. Narrow that catch or log at warn.

**Fixed 2026-09-13.** `loadAlbumArt` (`NowPlayingWidgetHelpers.kt`) now does a bounds-only pass
then decodes at an `inSampleSize` computed for the target box (56dp compact / 80dp expanded, named
`CompactArtSize`/`ExpandedArtSize` in `NowPlayingWidgetSections.kt` so the composable and the
pre-warm below key off the same value), caching the result in a small `LruCache<String, Bitmap>`
keyed by `uri@targetSizePx` — one entry per size, since `SizeMode.Responsive` composes both.
`NowPlayingWidgetUpdater.update` pre-warms both sizes inside `withContext(Dispatchers.IO)` before
calling `updateAll`, so by the time Glance's composition runs (still on the caller's `Main`
dispatcher) `AlbumArt`'s lookup is an in-memory cache hit, not a decode. Fixed the RemoteViews-size
bug as a side effect — capped decode output can no longer approach the payload limit.

Re-measured on device, release build, widget still placed, same gesture as the run above:

| Run | Frames | Janky (legacy) | p90 | p95 | p99 | Missed Vsync | Slow UI thread |
|---|---|---|---|---|---|---|---|
| 1 | 433 | 12.47% | 21ms | 44ms | 129ms | 27 | 48 |
| 2 | 361 | 15.24% | 23ms | 57ms | 121ms | 23 | 43 |

Matches the **widget-removed** baseline above (10–20% / 19–44ms p95 / 22–25 missed vsync), not the
pre-fix placed baseline (32–34% / 79–80 missed vsync). Confirmed on device: widget still shows
correct, current-track art after a skip (no regression on the #133 symptom this code path was the
prime suspect for). #125 itself stays open per the note above — this closes A9's own fix, not the
original drought.

### A10 · Every track change rebuilds the whole queue on the main thread — #128

`PlayerRepositoryImpl.onMediaItemTransition` calls two things synchronously on the controller's
Main thread:

- **`persistCurrentState()`** (`:188`), whose first act is
  `(0 until controller.mediaItemCount).joinToString(",") { ... }` (`:192`) — a 1,376-element
  string join. A7 correctly took this off the 500ms tick; it is still on every track change.
- **`syncQueueState()`** (`:601`), which walks the entire timeline, calls `mediaItem.toSong()` on
  every item — each one parsing `MediaMetadata` extras — and allocates a fresh 1,376-entry
  `QueueItem` list.

Neither is 460ms on its own, but both are pure allocation-and-parse work on the exact frame budget
#125 is about, and both are avoidable: `persistCurrentState` only needs the queue ids when the
*queue* changed (a transition does not change it), and `syncQueueState` only needs to move an
index. `syncNeighbourIndices()` (`:633`) is already the cheap version and already exists — the
transition path just does not use it.

Do A10 and A9 together and re-measure #125 before touching `DECK_MAX_FRAME_STEP_MS`.

### A11 · A full library scan runs on every return to Home — ✅ **fixed 2026-09-11 (#94, `918143c`)**

Fixed alongside B6, as the sequencing below predicted. `lastScanTimestamp` moved out of
`LibraryViewModel` into a persisted `LibraryScanGate` whose **absent-key default is `0L`** (seeding
it to `currentTimeMillis()` *was* the bug), stamped on a scan's **success path only** — stamping
before the scan would, once persisted, block rescans for 24h across restarts whenever one threw.
The `LaunchedEffect(Unit)` was **deleted rather than gated**: the `DisposableEffect` immediately
below it already calls `onAppResumed()` on `ON_RESUME`, and `LifecycleRegistry` catches a
newly-added observer up to the current state, so keeping both would have fired the gate twice.

Verified on device: album→back, artist→back, Settings→back produced **zero** `refreshLibrary:`
lines. The 12h worker now owns the scan cadence; Home's 24h gate is the fallback.

*Original finding:*

`HomeScreen.kt:67`:

```kotlin
LaunchedEffect(Unit) { libraryViewModel.refreshLibrary() }
```

Navigation Compose disposes a destination when you navigate away from it, so `LaunchedEffect(Unit)`
re-fires **every time Home re-enters composition** — every back-out of an album, artist, playlist
or settings screen. Each one is a full MediaStore cursor walk plus a `LibraryReconciler.reconcile`
pass: ~0.7–1.0s of I/O and CPU after #92, and a Room invalidation of `songs` that re-runs every
library flow in the app.

The 24-hour gate that was supposed to prevent this does nothing:

- `LibraryViewModel.kt:123` — `lastScanTimestamp = MutableStateFlow(System.currentTimeMillis())`.
  It is **not persisted**, so on every process start it reads "scanned just now".
- `onAppResumed()` compares against it and therefore never fires.
- And `refreshLibrary()` resets it anyway, so even within a session the gate is downstream of the
  unconditional call.

This cuts both ways, and both matter:

- **Too often**: a second-long scan every time you back out of a screen.
- **Never, when it counts**: the Home composition is the *only* reconcile trigger. Music playing in
  a pocket for eight hours never rescans. B1's 24-hour miss grace period was designed against "at
  least two launches spanning a day" — the real cadence is "whenever the user happens to open
  Home", which is fine for a heavy user and wrong for a light one.

Fix: persist `lastScanTimestamp` to DataStore, make the gate real, and make the trigger explicit
rather than a side effect of a composable entering composition. This is also the strongest
practical argument for **B6 (#94)** — a periodic constrained WorkManager scan gives reconciliation
a cadence that does not depend on navigation.

### A12 · Search runs a full-table scan per keystroke — **new, 2026-09-10**

`LibraryViewModel.queryFor(tab)` feeds `flatMapLatest` directly with no `debounce`. Every
character typed cancels and restarts a Room query that is a **leading-wildcard `LIKE` across three
columns** (no index can serve it — see A6) and then a locale-aware Collator sort of the result.
Typing "beatles" is seven full-table scans and seven sorts.

`.debounce(200)` before the `flatMapLatest` is the whole fix, and it is worth doing before anyone
reaches for FTS4.

### A13 · There are no Compose compiler metrics — **new, 2026-09-10**

For a project whose entire current focus is frame cost, the cheapest instrument is missing. AGP 9
exposes it directly:

```kotlin
composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
}
```

That emits, per module, every **non-skippable** composable and every **unstable** parameter type.
It would answer A8 (is the root actually re-executing its children?), it would name any composable
taking a raw `List<Song>` (unstable — every one of them re-runs on any list identity change), and
it costs one build. Add it before deciding A8, not after.

---

## Phase B — make the library trustworthy

### B1 · Nothing ever removes a song (fixes the duplicate-album defect) — #91

`SongRepositoryImpl.refreshLibrary()` was two lines: scan MediaStore, `upsertSongs`.
**`SongDao.deleteAll()` was called from exactly one place — a test.** No production path removed a
row, ever. That is the most probable root cause of the duplicate-albums defect: a MediaStore re-ID
inserted the new id while the old row survived, and `getAllAlbums` grouped by `albumId`.

#### Done — 2026-09-08, PR #121

Fixed together with B2 on `fix/91-library-reconciliation` — both needed the same scanned-vs-stored
diff. `LibraryReconciler` replaces `upsertSongs`: strict 1:1 fingerprint-plus-filename re-link
moves `playCount` / `rating` / `lastPlayed` and repoints history and playlist membership before
hard-deleting the matched old row; anything unmatched tombstones only after a 24-hour miss streak.
Schema v10 adds `deletedAt`, `firstMissedAt` and `displayName`; all 28 read queries filter
tombstones.

Verified on the S22 Ultra, 2026-09-08: `MIGRATION_9_10` over the real v9 database is lossless and
the data-layer instrumented suite is green — `LibraryReconcilerTest` 23/23, `SongDaoTest` 41/41,
`SyncPlayerDatabaseMigrationTest` 2/2, plus `PlaylistDao` / `ListeningHistoryDao` / `QueueDao`.

**Second-pass read of the implementation: it holds up.** The guard asymmetry (suppress deletions
only), the stamp-on-first-miss single-column streak, and strict 1:1 failing into a *missed* re-link
rather than a wrong one are all correctly reasoned and correctly coded. Three residuals:

- The #91 manual acceptance walkthrough (physical file delete/move) and the Compose-**screen**
  instrumented re-run, both still open — tracked in [[library-reconciliation-design]].
- **Its trigger is broken** — see A11. Reconciliation is only as good as its cadence.
- **Tombstones are never purged.** `deletedAt != 0` rows live forever and
  `getAllSongRowsIncludingDeleted()` reads all of them on every scan. See B8.

**And duplicate albums are back on the device** — three *The Ultimate Collection* tiles, seen
2026-09-10. That may not be a defect in this code at all (see **B12**), but until it is diagnosed,
B1's headline claim is unproven on a real library rather than settled.

### B2 · The scan issues one UPDATE per track — #92

#### Done — 2026-09-08, PR #121

Same change as B1. The diff writes only rows whose provider-owned columns actually differ.
Measured on the S22 Ultra against a real 1,330-track library: steady-state `refreshLibrary`
dropped from **~3.3–3.5 s to ~0.7–1.0 s**, and the per-scan write volume from **1,330 `UPDATE`s to
0** (`updated=0 unchanged=1330`). The one-off post-migration `displayName` backfill scan is
1,476 ms. `upsertSongs` is deleted. Full table in [[library-reconciliation-design]].

### B3 · Disc-encoded track numbers *(known defect)* — #96

#### Done — 2026-09-06, completed 2026-09-07

`6b0789b` added the `disc` column (schema v9, alongside #89's indices), split the raw MediaStore
value in `decodeDiscAndTrack`, ordered `getSongsByAlbum` / `getSongsByArtist` by
`(disc, trackNumber)` and dropped `AlbumDetailScreen`'s `% 1000` workaround.

A follow-up on 2026-09-07 closed the other half: `updateAudioMetadata` never wrote `disc` and
`insertAllIgnore` skips existing rows, so after `MIGRATION_8_9` backfilled every row to 1, no scan
could ever correct a multi-disc album on an upgraded install. `disc` is now in both the compare
set and the `UPDATE`.

**Deferred half now closed.** Per-disc section headers were **#123**: direction chosen `8ccfe6f`,
spiked `d11bbd5`, shipped `7063112`, recorded `b39fc2c` — canvas, decide, spike, device COMPARE,
merge, all on 2026-09-10. B3 is complete end to end. Notably it is also the first change in the
project that a test *can* see: the disc header is a `Text`, so it reaches the semantics tree, which
is the standing exception to the "no test can see a restyle" limitation.

### B4 · `Rating.FAVORITE` collides with 5★ *(known defect, fixed)* — #97

> **Decided 2026-09-26 — the column below is dropped.** Faves is "rated at or above a threshold"
> by design (the threshold to become a setting), so #97 is a naming defect: rename the fifth star
> and put the threshold in one place. No schema or sync change. See [[faves-threshold-plan]].
>
> **Implemented 2026-09-26.** `Rating.FAVORITE` renamed to `Rating.EXCELLENT`; the threshold lives
> in one place, `Rating.FAVES_THRESHOLD` (= `GREAT`), read by `Rating.isInFaves()`. `SongDao`'s
> `getFavoriteSongs()` is gone — `SongRepositoryImpl.getFavoriteSongs()` now asks
> `SongDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value)` directly. See
> [[faves-threshold-design]] for what was built.

`Song.kt:105-110` — `GREAT(4)`, `FAVORITE(5)`. Same enum value as five stars, so a favourite
cannot also be rated.

**The issue understates it.** `SongDao.kt:223`:

```kotlin
fun getFavoriteSongs(): Flow<List<Song>> = getSongsByMinRating()   // minRating = 4
```

So the **Favourites tab is really a "rated 4 or 5" filter**. A song you rated four stars and never
favourited shows up there, and a song you favourited is indistinguishable from a five-star one.
On review this was decided to be correct, not a bug: Faves *is* "rated at or above a threshold" by
design, so the fix was a naming and single-source-of-truth change, not a new boolean column, a
migration, or a `ConflictResolver` rule. See the implementation note above.

### B5 · Library metadata hygiene — #93

Visible on the device in under a minute of use:

- **`<unknown>` as an artist covering 20 songs across 15 albums** — one tile that is a junk drawer.
- **The same artist listed twice under different scripts** — `(G)I-DLE` and `(여자)아이들`.
- **An album titled `-77.82x-78.29`**, and a "Samsung" album that is almost certainly a bundled
  system file passing the `IS_MUSIC = 1` filter.

A daily driver needs an artist-alias merge, an in-app tag edit for at least title/artist/album, and
a way to hide a file from the library.

#### Planned — 2026-09-10, [[library-hygiene-plan]]

A full plan now exists (written against `c1a83c1`, still uncommitted at the time of this review):
`artist_alias` and `song_override` tables plus a `songs.hiddenAt` column, composed in a
`songs_resolved` `@DatabaseView` so the grids keep grouping and counting correctly; schema v11;
overrides carried across a re-link by the reconciler; all three synced. It is a good plan and this
roadmap does not restate it. **Three things from the second pass bear on it directly**, and all
three are cheaper to settle before Phase 1 than after:

1. ~~**S1 blocks its sync half outright.**~~ **Settled 2026-09-22 — nothing to do here.** The plan
   adds five fields to `FirestoreSongMetadata` and a new `users/{uid}/artistAliases/{docId}`
   collection read back with `toObject`, both deserialised by reflection on field names. The keep
   rule is a wildcard (`…data.sync.Firestore**`), so it already covers `FirestoreArtistAlias` and
   the five new fields; and since `12afba1` the gate **discovers** its subjects from source, so
   they are verified the day B5 merges. Confirmed by running `checkFirestoreKeepRules` against
   #93's own `FirestoreModels.kt`: it checks 5 classes, and forced red it names `getHiddenAt`,
   `getOverrideTitle`, `getOverrideAlbumArtist` and all four `FirestoreArtistAlias` accessors.
   **B5 needs no keep-rule or gate edit of its own.**
2. **S6 undermines its conflict resolution.** The plan arbitrates `hiddenAt` and all four override
   strings by last-write-wins on `songs.lastModified` — the same column `incrementPlayCount`
   bumps on every play. So *playing a track* on device A makes A's tag edit win over a genuinely
   newer edit made on device B. The plan is right that this mirrors how `rating` already behaves;
   the second pass's point is that `rating` behaving that way is itself the bug. Give the edit
   fields their own `overrideModifiedAt` rather than inheriting a broken arbiter — it is one extra
   column now against a migration and a reconciliation later.
3. **Its query retarget is the moment to fix B7.** The plan retargets 18 read queries onto
   `songs_resolved`. The arbitrary-row artwork subquery, `searchArtists`'s `ORDER BY artist`, and
   the History-facet artist-definition mismatch all live inside those same queries. Folding B7 in
   costs almost nothing there and is a second full rewrite of them if deferred.

**Second pass also adds a prerequisite the plan does not cover**: excluding a *folder* — as opposed
to hiding individual songs — needs a path, and `MediaStoreScanner`'s projection has no path column
at all. See B11. The plan's per-song "Hide all" works without it; a folder rule does not, and its
own open question 3 (a junk `albumId` re-acquiring tracks on a later scan) is the case a path
column would answer cleanly.

### B6 · Sync only runs while you are looking at the app — #94 — ✅ **landed 2026-09-11, accepted 2026-12-23**

**Shipped in `918143c` (PR #132).** A `SyncWorker` on a 12h periodic job carrying scan *and* sync, a
throttled one-shot on resume, and an expedited one-shot when playback stops; every trigger routes
through WorkManager. This also closed **A11** and **S9**, and part of **S3**. Tests 402 → **433**.
**All 4 acceptance boxes pass**: box 1 ("play counts reach the other device") was the last, on two
devices with a release build 2026-12-23 ([[two-device-runbook]], step 4.6). #94 is closed.

> **Correction to the finding below.** "No WorkManager dependency in the project at all" was a grep
> of the **source**, not of the resolved classpath. `androidx.work:work-runtime:2.7.1` was already
> present transitively via `androidx.glance:glance-appwidget:1.1.1` — which is why
> `proguard-rules.pro` already carried `InputMerger` keep rules nobody remembered adding. B6 was a
> **version bump to 2.11.2**, not a new dependency, and the manifest's `WorkManagerInitializer`
> removal had to land in the same commit as the Application's `Configuration.Provider` or
> `getInstance()` would throw for Glance. That bump sits *underneath* the widget — see **#133**.

Measured on device (S22 Ultra, 2026-09-11): first sync pushed **1,330 songs in ~106 s** — that is
**S4**'s sequential-round-trip cost on real data, and the best argument yet for batching it. The
second, incremental sync pushed `0/0/0` in ~2.7 s.

*Original finding, kept for the reasoning:*

`MainActivity.kt:45` — `onResume` calls `syncOrchestrator.syncIfSignedIn()`, and that is the only
trigger.

The second pass makes this considerably more urgent than "an app in your pocket never syncs":

- **Sync is scoped to the Activity.** `lifecycleScope.launch` means a rotation, a back-press or the
  system killing the Activity mid-sync **cancels it in place**. `push()` may have completed and
  `pull()` half-run, and `lastSyncTime` is only written after both — so the next sync redoes
  everything, and a device that never sits still never converges.
- **It is unthrottled.** Every resume is a full sync. Screen on, screen off, screen on is three.
  Together with S3 (every sync reads the entire remote collection) that is a real quota and battery
  cost, not a theoretical one.
- **It gives A11's scan a home.** A periodic constrained worker should carry the library scan *and*
  the sync, which fixes both cadences with one dependency.

Add WorkManager: a periodic constrained sync-and-scan, a one-shot expedited sync after playback
ends, and exponential backoff on failure. Move the orchestrator's scope off the Activity.

### B7 · The Artists tab and the History Artists facet disagree about what an artist is — **new**

Task 25b fixed exactly this class of bug for `searchArtists` in the library restyle. Three
instances survived it.

1. **`SongDao.getAllArtists` still reads an arbitrary row for the artwork.** It groups by
   `albumArtist`, but its `COALESCE` fallback subquery matches `s2.artist = songs.artist` — and
   `songs.artist` inside a `GROUP BY albumArtist` is whichever row SQLite happened to keep. So a
   compilation artist gets the cover of an arbitrary member track. `a1da98b` fixed the `ORDER BY`
   half of this bug; the subquery half is still there, and so is the identical copy in
   `getArtistByName` and `searchArtists`.
2. **`SongDao.searchArtists` still has `ORDER BY artist ASC`** (`SongDao.kt:304`) over a
   `GROUP BY albumArtist` — the non-grouped-column ordering `a1da98b` removed from `getAllArtists`,
   left in place one query down.
3. **`ListeningHistoryDao.getRecentlyPlayedArtists` groups by `s.artist`**, while
   `SongDao.getAllArtists` groups by `albumArtist`. They are different populations. Tapping an
   artist tile in the History tab routes to `getArtistByName`, which is
   `WHERE albumArtist = :name` — so **a featured or track-only artist you played is a tile that
   navigates to nothing**. `getRecentlyPlayedAlbums` has the matching inconsistency: it selects
   `s.artist` as the album's artist while `getAlbumsByArtist` selects `albumArtist as artist`.

Fix: pick one definition of "artist" — `albumArtist`, given every other surface uses it — and make
all four queries and both history facets agree. Then add a test that asserts every name the
Artists surfaces can produce resolves through `getArtistByName`.

### B8 · The indices stop at `songs`, and nothing is ever pruned — #176

*(2027-01-01, #176: schema v21 adds `listening_history(songId)` and `playlist_songs(playlistId,
position)`. Nothing is pruned, on purpose: play counts are computed from the plays, a deleted
playlist's members may be their only copy, and a tombstone holds the plays and rating of a file that
may come back. `(songId, playedAt)` is not unique, because one play may be stored once per account.
The text below is the original finding.)*

A6 indexed the five columns `SongDao` filters on, and stopped there.

- **`listening_history` has no index on `songId` or `playedAt`**, no foreign key, and no pruning.
  All three history queries (`getRecentlyPlayed`, `getRecentlyPlayedAlbums`,
  `getRecentlyPlayedArtists`) `INNER JOIN` it against `songs`, group, and run a correlated
  subquery per group. One row is written per play, forever. At a year of daily listening that is
  tens of thousands of rows behind the History tab's hero, and S2 currently *multiplies* it.
- **`playlist_songs` has no index on `playlistId` or `songId`**, and no unique constraint on the
  pair. Every playlist read joins it unindexed. `getAllPlaylistsWithCount` joins it twice.
- **`deletePlaylist` hard-deletes the playlist row and orphans its cross-refs.** There is no
  foreign key and no cascade, so `playlist_songs` accumulates rows pointing at playlists that no
  longer exist. `softDeletePlaylist` leaves them too, which is correct for undo but means nothing
  ever collects them.
- **Song tombstones are never purged.** `deletedAt != 0` rows are permanent by design (they carry
  the miss streak), but there is no policy for "tombstoned for a year, no re-link candidate ever
  appeared". `getAllSongRowsIncludingDeleted()` reads every one of them on every scan.

One migration covers the indices; the pruning wants a decision (a retention window for history, a
purge for cross-ref orphans and long-dead tombstones) before it wants code.

### B9 · Every queue mutation rewrites the whole queue table, untransactionally — **new**

`PlayerRepositoryImpl.replaceQueueRows` (`:470`) is:

```kotlin
queueDao.clearQueue()
queueDao.insertList(queue)
```

with **no `@Transaction`**. `removeFromQueue`, `reorderQueue`, `playNext` and `insertIntoQueue` all
go through it, so moving one item deletes and re-inserts 1,376 rows — and a cancellation or crash
between the two statements leaves the queue table **empty**, losing the restore state entirely.

The KDoc explains the wholesale rewrite as "Room has no upsert-by-position batch op", which is
true, but the fix is smaller than it sounds: wrap it in `@Transaction` today, and consider a
sparse `position` (gaps of 1000) so an insert or reorder touches one row instead of all of them.

Related, same file: **`clearQueue()` (`:588`) clears the timeline tail, not the shuffle tail.**
It removes `mediaItemCount - 1 downTo currentMediaItemIndex + 1` and calls
`queueDao.clearUpcoming(currentIndex)` — both timeline-ordered — while with shuffle on, "up next"
is a different set. This is the same bug class #108 fixed for the up-next strip, and the fix is the
same: ask the player (`nextMediaItemIndex` walked forward) rather than doing index arithmetic.

### B10 · Album art is the deprecated low-res thumbnail, keyed by album — **new**

[[status]] and Phase C both record "album art is visibly pixelated on some rows" as an observation.
The cause is one line — `MediaStoreScanner.kt:99`:

```kotlin
Uri.parse("content://media/external/audio/albumart")
```

That is the legacy `albumart` provider path, undocumented since Android 10, which returns a
downscaled thumbnail. The supported routes are `ContentResolver.loadThumbnail(contentUri, size,
null)` (API 29+, sized to what you actually draw) or the embedded picture via
`MediaMetadataRetriever`. Neither appears anywhere in the source — both greps return zero.

It also means art is stored **per `albumId`, not per track**, so a compilation shows one cover for
every track regardless of what is embedded in the files.

Fix alongside A9, which needs a sized decode anyway.

### B11 · The scanner reads no path column — **new**

`MediaStoreScanner`'s projection is eleven columns and none of them is a path — no
`RELATIVE_PATH`, no `DATA`, no `BUCKET_DISPLAY_NAME`. Consequences:

- **Folder browsing (C8) has no data source.**
- **"Hide this file from the library" (B5) has nothing to key on.**
- The junk entries in B5 (`-77.82x-78.29`, the Samsung system file) are identifiable by folder and
  by nothing else.

Adding `RELATIVE_PATH` and `BUCKET_DISPLAY_NAME` to the projection and a `folder` column to `Song`
is one migration and unblocks two Phase C items and half of B5.

### B12 · Three duplicate *The Ultimate Collection* albums, after #91 — #129

> **Status 2026-09-28: code-complete on `fix/129-album-key`, not merged.** The grid half was
> fixed by #93's regrouping (`04e8f04`). What remained was `albumId` used as the album's identity
> above the DAO, so a tile showing 6 songs played 2. It is now keyed on `(album, albumArtist)`
> everywhere; see [[duplicate-albums-plan]]. **Still owed**: the plan's § (c) device dump (never
> run, no device attached), the new instrumented tests on a device, and the walkthrough. The
> diagnosis below is kept as the record of how the cause was found.

Observed on the S22 Ultra, 2026-09-10 while driving the device for #123's COMPARE. This is the
exact defect B1 existed to end, so it does not get to sit in a backlog: **until it has a root
cause, "no album appears twice" is not an acceptance criterion this phase has met.**

[[status]] records the shape precisely, and the shape is diagnostic: **three tiles, each "2
songs", one single-disc and the other two carrying discs `{3,4}` and `{2,3}`.**

That reads much less like a #91 residual than like **genuinely distinct `albumId`s**. MediaStore
derives `ALBUM_ID` from the album *and its directory* on most devices, so a multi-disc box set
ripped into per-disc folders becomes one album id per folder. Disjoint disc numbers across the
three tiles — `{3,4}` and `{2,3}` do overlap, but neither contains the other — is what a set split
across directories looks like, not what a re-ID duplicate looks like (a re-ID duplicate carries
the *same* tracks under two ids).

If that is what it is, then:

- **The reconciler cannot fix it and was never going to.** All three ids are live, present in the
  scan, and individually correct. `getAllAlbums` groups by `albumId` and faithfully reports three
  albums, because MediaStore says there are three.
- **The real question is whether `albumId` is the right grouping key**, which is a bigger and
  more interesting decision than #91 was — grouping on `(album, albumArtist)` fixes the tiles but
  `getSongsByAlbum`, navigation and the shared-element transition are all keyed on `albumId`.
- **It interacts with #123.** The disc separator just shipped; a box set split across three
  `albumId`s shows discs 3 and 4 under one tile and 2 and 3 under another, so the separator is
  correctly labelling a wrongly-partitioned list.

Two alternatives remain open until the data is read:

1. **A genuine re-link miss.** `LibraryReconciler.relink` is strict 1:1 — a key matching more than
   one disappeared row *or* more than one inserted row produces no re-link at all, so the old rows
   fall through to the miss-streak path and stay live. The design calls that "the correct way to
   fail"; duplicate tiles is what that failure looks like from outside.
2. **Tombstones that never expired**, because the scan cadence is broken (A11) — `MISS_GRACE_MS`
   is 24 hours measured from the first miss, and the only trigger is Home entering composition.

**Diagnose before writing anything.** Dump the rows behind those three tiles — `adb shell run-as`
+ `sqlite3`, or a temporary `logD` over `getAllSongRowsIncludingDeleted()` — and read off
`albumId`, `disc`, `deletedAt`, `firstMissedAt`, `displayName` and `relinkKey()` per track:

| What the dump shows | Case |
|---|---|
| Three live `albumId`s, **disjoint** track sets, differing directories | Distinct album ids — a grouping-key decision, not a bug |
| Two live ids, **identical** track sets | Re-link miss (case 1) |
| An id carrying `firstMissedAt != 0` | Expiry never ran (case 2) |

Do this before #93: if it is the grouping-key case, it changes what `songs_resolved` should group
on, and that view is the central object in [[library-hygiene-plan]].

---

## Phase S — the sync layer *(new, 2026-09-10)*

The first pass never opened this directory. It is the app's distinctive value — the whole reason
SyncPlayer exists rather than being one more local player — and it has **one unit-test class
against fakes** and no release-build verification of any kind.

### S1 · R8 strips the Firestore models, so every pull deserialises to defaults — #127 — ✅ **code-complete 2026-09-22, accepted 2026-12-23**

> **The keep rules shipped in `531a651`** (ahead of #94, so background sync would never run the
> destructive playlist pull unattended). Verified against a fresh release `mapping.txt`:
> `FirestoreSongMetadata` now maps to **itself**, `getPlayCount`/`getRating`/`getLastPlayed`/
> `getLastModified` survive unrenamed, and the no-arg constructor the mapper needs is kept — all
> five `Firestore*` symbols.
>
> **The minified-build gate shipped in `7d8d434`** and was **hardened in `12afba1` (2026-09-22,
> [[s1-gate-hardening-plan]])**. As first merged it carried a hardcoded list of four classes and
> their fields, so a fifth model or a new field was gated by nothing — and `feat/93-library-hygiene`
> adds both without touching `build.gradle.kts` or `proguard-rules.pro`. `checkFirestoreKeepRules`
> now discovers `Firestore*` data classes and their constructor properties from source, asserts the
> no-arg constructor, and fails on a model declared outside the package the keep rule covers.
>
> **The two-device round-trip passed 2026-12-23** on minified builds ([[two-device-runbook]]), and
> #127 is closed. It needed two devices: the failure was asymmetric — the pushing device always
> looked healthy — so one device could show neither the bug nor its fix.

`SyncRepositoryImpl` reads remote documents with Firestore's reflective mapper:

```kotlin
doc.toObject(FirestoreSongMetadata::class.java)!!
```

`CustomClassMapper` binds document fields to Java fields and getters **by name**. `proguard-rules.pro`
keeps `com.google.firebase.firestore.**`, `com.google.firestore.**` and `io.grpc.**` — the
*library* — and keeps nothing at all in `com.jpishimwe.syncplayer.data.sync`.

**Confirmed against the real mapping file** from the release build at
`app/build/outputs/mapping/release/mapping.txt`:

```
com.jpishimwe.syncplayer.data.sync.FirestoreHistoryEvent -> gc.h:
    java.lang.String fingerprint -> a
    long playedAt -> b
com.jpishimwe.syncplayer.data.sync.FirestorePlaylist -> gc.i:
    java.lang.String name -> a
    long createdAt -> b
    long lastModified -> c
    java.lang.Long deletedAt -> d
    java.util.List songs -> e
com.jpishimwe.syncplayer.data.sync.FirestorePlaylistSong -> gc.j:
com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata -> gc.k:
com.jpishimwe.syncplayer.data.sync.FirestoreModelsKt -> R8$$REMOVED$$CLASS$$940:
```

Every field is renamed to a single letter, every getter is inlined away, and the file facade
holding `isDeleted` is removed outright. A document with a `playCount` field has nothing to bind
to on `gc.k`.

*(That mapping file is from the 2026-09-04 release build. It is still the right evidence for
`b39fc2c`: `proguard-rules.pro` has not gained a keep rule for `com.jpishimwe.syncplayer.**` since,
and `isMinifyEnabled = true` is unchanged. Regenerating it is a one-command confirmation, not a
prerequisite.)*

**Two possible shapes, both broken.** Firestore's mapper also needs a no-arg constructor. Kotlin
synthesises one for a data class whose parameters all have defaults, but R8 may strip it as
unreachable, so the observed symptom is either:

- **all-defaults** — `toObject` binds nothing and returns zeros/empties, which is what the table
  below assumes and is the *silent* failure; or
- **a thrown exception** — no usable constructor, which `pull()` propagates and `sync()` catches
  into `SyncStatus.Error`, surfacing in Settings as a raw Firestore message (see S9).

Which one it is decides how you would notice: the first looks like sync doing nothing, the second
looks like sync failing loudly. Neither is sync working, and both are fixed by the same keep rules.

**What that does in a shipped build**, per collection:

| Pull | Deserialises to | Effect |
|---|---|---|
| `songs/{fingerprint}` | `playCount=0, rating=0, lastPlayed=0, lastModified=0` | `ConflictResolver` is max-wins on counts and LWW-by-`lastModified` on rating, so zeros always lose. **Pull is a silent no-op** — remote play counts never arrive. |
| `history/{autoId}` | `fingerprint="", playedAt=0` | `fingerprintToSong[""]` misses, every event is skipped. **Silent no-op.** |
| `playlists/{remoteId}` | `name="", createdAt=0, lastModified=0, songs=[]` | **Destructive.** A remote playlist with no local match takes the `local == null && !remote.isDeleted` branch and **creates an empty, unnamed local playlist**. And `remotePlaylistWins(local, 0)` is `0 >= local.lastModified`, true for any local playlist still carrying `lastModified == 0` — which then has its **name overwritten with `""` and its song list cleared**. |

`push` is unaffected: `pushSongMetadata` writes a literal `mapOf("playCount" to …)` and
`pushPlaylist`/`pushHistoryEvents` serialise *out* of the objects, which obfuscation does not
break. So the failure is **asymmetric** — the device doing the pushing sees a perfectly healthy
sync, and only the receiving device is wrong.

Why nothing caught it: `SyncOrchestratorTest`'s 17 cases all inject a fake `SyncRepository`, so
`toObject` is never called in any test; and all four offline gates build `debug`, where minification
is off.

**Fix:**

```proguard
# The app's own Firestore documents are bound by reflection on field names.
-keep class com.jpishimwe.syncplayer.data.sync.Firestore** { *; }
-keepclassmembers class com.jpishimwe.syncplayer.data.sync.Firestore** {
    <init>();
}
```

or annotate the four data classes `@Keep`. Then, so it cannot regress silently:

- Add a release-variant check that round-trips one document through `toObject` and asserts a
  non-default value. A `connectedAndroidTest` on the `release` variant, or a
  `testProguardFiles`-based unit check, both work; the point is that *some* gate must run minified.
- ✅ Turn on `-keepattributes SourceFile,LineNumberTable` so the next release crash is readable at all.
  *(Active since `7d8d434`. How to read a release stack: [[debugging]].)*

*(That was written while the keep rules were still missing: until S1 landed, every other item in
this phase was latent rather than live, most of them masked by pull returning nothing. The rules
are in as of `531a651`, so the rest of Phase S is live — but nothing below has been re-checked on
a device since.)*

### S2 · Listening history duplicates on every sync, and amplifies between devices

`ConflictResolver.mergeHistoryEvent` dedupes by `(songId, playedAt)`, has seven unit tests, and
**has no production call site**. `SyncOrchestrator.pull()` (`:238`) inserts every remote event
straight into `listening_history` with an auto-generated primary key.

The loop is self-feeding:

1. `push()` sends `getHistorySince(lastSync)` — every local event since the last sync — as new
   auto-id Firestore documents.
2. `pull()`, **in the same `sync()` call**, reads `pullHistoryEvents(userId, lastSyncTime)` with
   the *pre-sync* `lastSyncTime`, because `prefs` is only written after both halves finish. That
   query returns the events this device just pushed.
3. Each one is inserted locally as a fresh row. **Every play becomes two local rows after one
   sync.**
4. On device B the same pulled rows fall inside its own `getHistorySince` window and are pushed
   back as *new* auto-id documents, so the remote `history` collection grows super-linearly with
   the number of devices and syncs.

Everything downstream reads that table: the History tab hero, recently-played albums, recently-
played artists. B8 notes it has no index and no retention policy
(the index came in v21; plays are kept on purpose).

*(2026-12-29: `mergeHistoryEvent` is gone. `SyncPullApplier` now skips plays it already has.)*

Fix, as first written: wire `mergeHistoryEvent` in (it is written and tested), give the Firestore history document a
deterministic id — `"$fingerprint:$playedAt"` — so a re-push is an idempotent overwrite rather than
a new row, and pull with `playedAt > lastSyncTime` strictly, or after the prefs write.

### S3 · Every sync reads the entire remote song collection

`SyncRepositoryImpl.pullAllSongMetadata` (`:43`) is `.collection("songs").get()` with **no
`whereGreaterThan("lastModified", since)`**. Every sync is 1,376 document reads regardless of what
changed. `pullAllPlaylists` is the same shape.

Combined with B6's "sync on every `onResume`, unthrottled", the Firestore free tier's 50k
reads/day is about 36 app resumes. That is a day's ordinary use.

Fix: `whereGreaterThan("lastModified", lastSyncTime)` on both, which the existing `lastModified`
field already supports, plus the throttle from B6.

✅ **The throttle half landed 2026-09-11 (#94).** A resume inside the 30-minute window now skips
the *enqueue* outright — verified on device: `syncNow(force=false) skipped — last sync 45703ms
ago`, no job, no process wake. Screen on/off/on is no longer three syncs. **The full-collection
read is untouched** and is still the expensive half: a 12h periodic job plus resumes now sets the
quota floor.

### S4 · Push is one document write per song, awaited serially

`SyncOrchestrator.push()` (`:120`) is a `for` loop of `pushSongMetadata(...)`, each of which is a
`.set(...).await()` — a full network round trip. On the first sync `lastSync == 0`, so the filter
`it.lastModified > lastSync || (lastSync == 0L && it.lastModified == 0L)` matches essentially the
whole library: **1,376 sequential round trips**, which is minutes of wall clock and 1,376 writes
against a 20k/day free-tier limit.

`pushHistoryEvents` already uses `db.batch()`. Do the same for songs and playlists, chunked at
Firestore's 500-operation batch limit.

### S5 · Pull applies deltas one row at a time, outside any transaction

`SyncOrchestrator.pull()` calls `songDao.applySyncDelta(...)` inside a loop, then
`insertListeningHistory(...)` inside another. There is **no `withTransaction` anywhere in
`SyncOrchestrator`**. Room invalidation is per-table, so N single-row writes are N invalidations of
`songs` — and every one of them re-runs `getAllSongs`, `getAllAlbums`, `getAllArtists` and
re-sorts each with a Collator (on `Dispatchers.Default` since A4, but still).

A first pull of a real library is a re-query storm hundreds deep. `LibraryReconciler` already
demonstrates the pattern to copy: batch the diff, then one `db.withTransaction { }`. Note its
warning about not suspending on unrelated work inside the block — the network calls must stay
outside it, exactly as the scan does.

### S6 · One timestamp arbitrates two independent fields

`ConflictResolver.resolveSongMetadata` decides the rating with:

```kotlin
if (local.lastModified < remote.lastModified) remote.rating else local.rating
```

But `SongDao.incrementPlayCount` also writes `lastModified`. So **playing a track on device A
bumps the timestamp that decides device A's *rating* wins** — a genuinely newer rating set on
device B loses to a play on A that touched nothing about the rating.

Play count and last-played are max-wins and immune. Rating is the only LWW field, and it is
arbitrated by a clock that three different operations move. Give rating its own `ratingModifiedAt`
rather than sharing `lastModified`. (B4/#97 turned out not to need a field of its own — see below.)

Same function, smaller: the `unchanged` early-return ignores `lastModified`, so when only the
timestamp differs it returns `null` and local `lastModified` stays behind remote — the same
document is re-resolved on every future pull, forever. Harmless, but it means "no write needed" is
not actually reached.

### S7 · `pushPlaylist` positions duplicate songs identically

`SyncRepositoryImpl.kt:74` — `position = songs.indexOf(song)` inside a `map` over the same list.
`indexOf` returns the **first** match, so a playlist containing the same track twice pushes two
entries with the same `position`, and O(n²) besides. `mapIndexed` is the fix.

Worth noting because QUE-01 (#45) fixed precisely this identity confusion for the playback queue;
the playlist push kept it.

### S8 · There are no Firestore security rules in the repository

No `firestore.rules`, no `firebase.json`, nothing under version control. For a product whose entire
data model is `users/{uid}/…`, the rules are the only thing standing between one signed-in user and
everyone else's play counts — and they are currently unversioned, unreviewable in a diff, and
impossible to deploy from CI.

Commit the rules, and add the emulator-based rules tests that come with them. The cross-port
contract in `shared/fingerprint-vectors.json` already establishes that this project version-controls
its external contracts; the rules are one.

### S9 · Smaller sync findings

- **`doc.toObject(...)!!`** in both pull methods — one malformed or partial document takes the whole
  sync down with an NPE that surfaces as `SyncStatus.Error`.
- **`SettingsScreenContent.kt:244` renders `syncStatus.message` raw** — an unlocalised exception
  string, straight from Firestore, on screen. Map to a `@StringRes` error type the way
  `PlaybackErrorMapper` already does for playback.
- **`SyncStatus.Success` is seeded from prefs in `init`**, which the KDoc already flags: any future
  consumer treating it as a completion event fires spuriously at startup. Currently harmless.
  *(2026-09-11, #94: the seed is now **async** — `lastSyncTime` moved to DataStore — so it is
  guarded with `update { if (it is Idle) … else it }`. Without that guard the pending seed
  overwrites a `Success(now)` that a just-finished sync had already written. The `Idle &&
  lastSyncTime > 0` branch in `LibraryStatusViewModel`, previously documented as unreachable, is now
  the load-bearing path.)*
- ✅ **Sync is not idempotent under cancellation — fixed 2026-09-11 (#94).** Every trigger now goes
  through WorkManager instead of `lifecycleScope`/`viewModelScope`, so the Activity going away no
  longer cancels a sync in flight. WorkManager retries with exponential backoff, and a
  network-constrained job holds pending rather than failing — verified on device in airplane mode.

---

## Phase C — the features a daily driver needs — #95

Re-verified 2026-09-10 against `8ccfe6f`. Every one of the following still returns **zero matches
across the entire main source set**:

| Feature | Grep | Matches | Why it matters |
|---------|------|---------|----------------|
| Sleep timer | `sleep`, `SleepTimer` | 0 | The single most-used feature in a bedtime music app |
| Equalizer | `Equalizer`, `AudioEffect`, `BassBoost`, `LoudnessEnhancer` | 0 | Samsung Music has one; earbuds make it obvious |
| Playback speed | `setPlaybackSpeed`, `PlaybackParameters` | 0 | Podcasts, audiobooks, practice |
| Crossfade / skip silence | `crossfade`, `skipSilence` | 0 | Live albums and DJ mixes — but see C4 |
| Volume normalization | `ReplayGain`, `normaliz` | 0 | Mixed-source libraries swing wildly in level |
| Lyrics | `lyric`, `lrc` | 0 | The headline reason people keep YouTube Music |
| Folder browsing | `folder` | 0 | The fallback when tags are wrong — see B5, blocked on B11 |
| Sort direction | `ascending`, `descending` | 0 | Sort exists; you cannot reverse it |
| Splash screen | `SplashScreen`, `core-splashscreen` | 0 | — |

Ordered by effort-to-value:

1. **C1 · Sleep timer** — a few hours; pure win. Note it needs a home that outlives the Activity;
   `PlaybackService` is the natural owner, and see G4 before adding a second injector of
   `PlayerRepository`.
2. **C2 · Sort direction toggle** — trivial; the sort infrastructure is already there.
   **Second pass adds the other half**: sort order is not *persisted* either. `LibraryViewModel`
   holds `_sortOrder = MutableStateFlow(SortOrder.BY_TITLE)` in memory, so every cold start forgets
   what you chose. The selected *tab* is persisted to DataStore right next to it; the sort orders
   are not. Do both in one pass.
3. **C3 · Playback speed** — one ExoPlayer call plus a control.
4. **C4 · Gapless — probably already works; verify before planning it.** The first pass listed
   gapless as missing on the strength of a zero grep, but ExoPlayer performs gapless playback
   *within a playlist* automatically for formats carrying gapless metadata (MP3 with LAME/Xing
   tags, AAC), with no API to call — which is exactly why the grep is empty. The real work here is
   (a) **verify it on a live album on the device**, then (b) decide about **crossfade**, which
   ExoPlayer genuinely does not do and which needs two players or a custom `AudioProcessor`. Treat
   C4 as a measurement, not a feature, until the measurement says otherwise.
5. **C5 · Equalizer** — `AudioEffect` bound to the ExoPlayer audio session, plus a UI. Or, much
   cheaper, an `ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL` intent to the system equalizer.
6. **C6 · Lyrics** — `.lrc` sidecar files and embedded `USLT` first; online lookup is a much bigger
   scope with a licensing dimension. Sidecar discovery needs B11's path column.
7. **C7 · ReplayGain** — read the tags, apply as volume adjustment.
8. **C8 · Folder browsing** — a new library tab. **Blocked on B11** — the scanner reads no path.

Also in this phase, from [[status]], the audit, and the second pass:

- **C9 · Now Playing has no landscape layout.** Rotated while expanded, the cover overflows and no
  transport control is reachable. Became reachable when STA-01 (#50) stopped rotation from
  collapsing the sheet.
- **C10 · `PermissionHandler` only wraps `HomeScreen`**, so detail screens keep rendering
  Room-cached data after the permission is revoked.
- **C11 · No splash screen.** `MainActivity` does not use the core-splashscreen API.
- **C12 · Album art is the low-res thumbnail** — now with a root cause, see B10.
- **C13 · The light theme is undesigned** and is what any light-mode device gets by default (#56).
  Either design it or force dark until it is designed.
- **C14 · The widget's play button restarts your album.** *(new)* `PlaybackService.restoreQueueAndPlay`
  (`:244`) reads the queue table and calls `player.setMediaItems(items); prepare(); play()` —
  it never touches DataStore, so it ignores the saved index and position that
  `PlayerRepositoryImpl.restorePlayerState()` reads. Press play on the widget after a reboot and
  you start at track 1 of the queue, position 0. For a widget whose whole purpose is resuming
  without opening the app, that is the feature failing at its one job.
- **C15 · SyncPlayer cannot open an audio file.** *(new)* The manifest has no `ACTION_VIEW`
  intent-filter for `audio/*`, so the app never appears in "Open with" for a track — something the
  default player it is replacing does. One intent-filter plus a single-item playback path.

---

## Phase D — the YouTube Music question — #98

**Decided 2026-09-06 — stay local-only.** Issue #98 is closed; the boundary is recorded in
[[status]] and `CLAUDE.md`. The rest of this section is kept as the rationale.

| Option | What it costs | What you get |
|--------|---------------|--------------|
| **Stay local-only** | Nothing | Keep YTM installed for streaming and discovery. SyncPlayer becomes the local player and the metadata hub — which is what it is already designed to be. |
| **Own the files** | Time, and the friction of acquiring music | Everything you listen to becomes local. No streaming catalogue, no discovery. |
| **Add streaming** | A very large project — auth, an unofficial and unstable API, caching, an entirely new playback path, terms-of-service exposure | True single-app replacement |

The app's distinctive value is the sync layer, and adding streaming is a different, larger product
that would stall all of it. Nothing else in the roadmap depends on this decision.

**Phase S is the reason to feel good about it** — the sync layer being the distinctive value is
exactly why S1 outranked everything else in this document, and why it was the first thing fixed.

---

## Phase E — polish

✅ **Complete as a phase.** When this plan was written, eight audit issues were open: #37, #39,
#47, #67, #70, #72, #77 and #78. **All eight have closed**, #78 (the 114-finding catalogue) and
#67 (four inconsistent interactions) most recently.

Four issues have opened since and are not part of Phase E's original backlog:

- **#122** — `MiniPlayerBarTest`: 5 of 33 cases fail intermittently with "No compose hierarchies
  found". [[status]] records that a locked or dozing device fails ~110 instrumented cases this way;
  worth confirming #122 is not the same environmental cause before treating it as flake.
- **#123** — multi-disc albums have no disc separator. **Shipped 2026-09-10** (`7063112`); the
  deferred half of B3, now closed.
- **#125** — a track change costs ~460ms of dropped frames. **See A9 and A10** — the second pass
  found two candidates the original investigation did not consider.
- **#126** — back from a detail screen lands on Songs, not the originating tab. **Fixed together
  with #130 on 2026-09-10 — same cause; device pass still open.** See below.
- **#130** — the home pivot can desync from its pager: the tab label read "albums" while the songs
  list was still showing, and a swipe resynced it. **Fixed 2026-09-10; device pass still open.**

  The two halves live in different places, which is the setup: `CustomTabRow` is an overlay in
  `NavGraph.kt:242` reading `libraryViewModel.selectedTab` directly, while `pagerState` is
  `remember`ed **inside** `HomeScreenContent` (`HomeScreen.kt:138`), and the two are reconciled by
  a pair of `LaunchedEffect`s (`:150` and `:157`).

  [[status]] gives the repro: **tap a tab label, then immediately tap the filter field.** That
  points straight at the second effect:

  ```kotlin
  LaunchedEffect(selectedTab) {
      val targetPage = tab.indexOf(selectedTab)
      if (pagerState.currentPage != targetPage) pagerState.animateScrollToPage(targetPage)
  }
  ```

  The tab tap updates `selectedTab`, so `CustomTabRow` — which reads the flow directly and lives
  outside the `NavHost` — relabels **instantly**, while the content only follows once that
  suspending `animateScrollToPage` completes. Anything that interrupts the animation mid-flight
  therefore strands the two: the label has already moved and the pager has not. A focus change and
  the IME insets arriving are exactly such an interruption, and once the animation is gone
  **nothing restarts it** — `LaunchedEffect(selectedTab)` will not re-run because `selectedTab`
  did not change again, and `snapshotFlow { targetPage }` will not write back because `targetPage`
  already equals the target. The state is stable-but-wrong, which matches "stayed that way across
  a filter edit". A swipe fixes it because a swipe is the one input that drives `targetPage`
  itself.

  The guard makes it easier to reach, too: it reads `currentPage`, which — as the file's own
  comment eight lines above acknowledges — *flips mid-animation*, so a re-entry during the second
  half of a scroll concludes "already there" and issues nothing.

  Fix shape: stop relying on a cancellable one-shot animation to reconcile the two, and drive the
  label from what the pager actually settled on rather than from the flow. Worth filing with
  **#126**, which is the same `selectedTab` lifecycle area.

  Second, smaller thing in the same pair: `snapshotFlow { pagerState.targetPage }` emits its
  current value the moment it is collected, so **every** entry to Home fires
  `HomeEvent.TabSelected(currentTab)` → `selectTab()` → a DataStore write, for a tab that has not
  changed. Harmless, but it is a disk write on a navigation path.

  **Resolved 2026-09-10 — and that "second, smaller thing" turned out to be #126.** The
  write-back does not merely re-write an unchanged tab: on any entry where the pager is not
  already on the persisted tab it *overwrites* that tab instead of following it. Which tab it
  lands on is the proof — `LibraryTab` runs HISTORY, FAVORITES, **SONGS**, ALBUMS, ARTISTS,
  PLAYLISTS, so Songs is index **2**, not page 0. A pager that had genuinely reset would report
  0 (Compose's only reset path is `measureResult.currentPage?.index ?: 0`, reachable only when
  `pageCount <= 0`, and here it is a constant 6). Index 2 is instead the one place SONGS is a
  hardcoded default: `MutableStateFlow(LibraryTab.SONGS)` in `LibraryViewModel`, arriving through
  the write-back.

  The fix is the shape prescribed above: **one `PagerState`, hoisted to `NavGraph`**, read by both
  halves. The tab row labels itself off `targetPage` (immediate on a tap, and it falls back to
  `currentPage` when a scroll is interrupted, so the halves cannot strand); a tap drives the pager
  directly rather than routing through the ViewModel; `selectedTab` becomes `LibraryTab?` and
  keeps only its persistence job, restored into the pager **before** `NavGraph` starts collecting
  settles; and `selectTab` returns early on an unchanged tab. `HomeEvent.TabSelected` is gone with
  the write-back. Hoisting the state out of the Home destination also means detail navigation no
  longer touches the tab position at all. Details and the pending device checks are in [[status]].

One item observed on device and still worth a COMPARE pass: on the library grids the overflow (⋮)
and play (▶) overlay buttons render as opaque grey blocks over the artwork. [[status]] records that
`OverlayIconButton` was already squared and darkened once because it "read as a rendering
artifact" — on a light cover it still does.

Screen refinement continues in parallel; **Settings** is still the next screen and still has no
canvas, no direction and no plan. Second-pass note on scope: the Settings screen currently contains
exactly three things — sign in/out, sync status, and a manual sync trigger. Phases B, C and G each
want a home there (tag editing, sleep timer, equalizer, folder exclusions, a scan trigger, history
retention, a theme switch). The refinement should be designed against what Settings is going to
hold, not against what it holds today.

---

## Phase G — release engineering and platform *(new, 2026-09-10)*

Not features and not performance — the things that decide whether a defect in a shipped build is
ever *observed*. Phase E emptying out is what makes room for this.

### G1 · Lint has never gated anything

`app/build.gradle.kts:51-53` sets `lint { abortOnError = false }`, and no lint task appears in the
four offline gates. So Android Lint runs during a build, reports whatever it finds, and is ignored.
For an app on `compileSdk 37` / `targetSdk 36` using deprecated MediaStore paths (B10), an
unrequested dangerous permission (G3) and an un-annotated `@Singleton` graph (G4), that is a
detector that would have caught real things in this very review.

Run `.\gradlew.bat lintDebug` once, triage the baseline, then either raise `abortOnError` or commit
a `lint-baseline.xml` and gate on *new* findings. Add it to the offline gates either way.

### G2 · There is no crash reporting, and a release crash is unreadable

Firebase is already a dependency — Auth and Firestore both — and **Crashlytics is not**. For an app
whose defining use case is "playing in your pocket for eight hours", a crash you were not holding
the phone for is currently invisible.

*Corrected 2027-01-01:* this item also said that `-keepattributes SourceFile,LineNumberTable` is commented
out. It has been active since `7d8d434`, so a stack taken by cable is readable: `scripts/retrace.sh`
restores its class names and lines ([[debugging]], #206).

What is left is in [[logging-debugging-plan]]: an on-device log instead of Crashlytics (decided
2026-12-23), and attaching the mapping file in the release workflow, which waits in [[open-gates]].

### G3 · `READ_PHONE_STATE` is declared, never requested, and its listener has never run

`AndroidManifest.xml:6` declares `android.permission.READ_PHONE_STATE`. It is a **runtime**
permission, and `PermissionHandler` requests exactly one thing: `READ_MEDIA_AUDIO`. So
`PlaybackService.registerCallListener()` always takes its early-return branch —

```
W  READ_PHONE_STATE not granted — skipping call listener
```

— which means the call-interruption safety net (`CallStateCallback`, added specifically because car
head units send `AUDIOFOCUS_LOSS` rather than `LOSS_TRANSIENT` during calls) **has never executed on
any install**, while the app carries a scary permission in its Play listing for nothing.

Decide one way or the other: request it with a rationale, or delete the permission, the callback
and the executor. If it stays, also shut down the `Executors.newSingleThreadExecutor()` created for
it — `unregisterCallListener()` drops the callback but leaks the thread — and gate the resume on
"we paused it *and* the user has not pressed pause since", which the current unconditional
`player.play()` does not.

### G4 · `PlayerRepositoryImpl` is unscoped in the Hilt graph — **#134**, fixed 2026-09-13

**Promoted to an issue 2026-09-12 with device evidence, and it now blocks #131.** There is a second
half this section missed: `repositoryScope` is **never cancelled** and the `MediaController` is
**never released** — `PlayerRepository` has no `release()` and `PlayerViewModel` has no
`onCleared()`. So the 500ms tick outlives its Activity for the life of the process. Demonstrated
while testing #131: a track played with the Activity **swiped out of recents** still incremented its
play count, because the process and its foreground service were still alive.

That makes the double-count below concrete rather than predicted: the leaked instance keeps ticking
while the next Activity builds a second one. **Do #134 before #131**, or "counted by the service"
and "counted by a leaked repository" will both fire for one play.

*(The `SongRepository` half of this was fixed in #94 — `918143c` added `@Singleton` and a `Mutex` on
`refreshLibrary()`, since the worker became a second injector. `PlayerRepository` is what remains.)*

`AppModule.kt:38` — `@Binds abstract fun bindPlayerRepository(impl: PlayerRepositoryImpl): PlayerRepository`,
with no `@Singleton` on the binding and none on the class either. Today there is exactly one
injection point (`PlayerViewModel`, activity-scoped), so it behaves as a singleton by accident.

It holds a `MediaController`, a `Player.Listener`, a `MutableStateFlow`, a 500ms tick job and a
`CoroutineScope`. The moment a second injector appears — **#94's WorkManager worker, C1's sleep
timer, any `@AndroidEntryPoint` receiver** — Hilt hands out a second one, and you get two
controllers on one session, two ticks, and **double play counts**. Every other stateful component
in the graph (`SyncOrchestrator`, `SyncRepositoryImpl`, `AuthRepositoryImpl`,
`ArtistImageRepositoryImpl`, `ArtistImageService`) is correctly `@Singleton`; these two bindings
are the exception.

One annotation now, before Phase B and Phase C both add injectors.

**Fixed 2026-09-13.** `PlayerRepository` is `@Singleton`-scoped and released properly (the
`MediaController` is released and `repositoryScope` cancelled). Found complete and tested in a
worktree that had sat unmerged since 2026-09-11/12 — from an untracked earlier session — and
surfaced only during a 2026-09-13 branch-cleanup pass; this file had not recorded it as done.
Re-verified against current `main` before merging: clean merge, all four gates pass. That left
#131 as the only thing between #94's box 1 and a two-device verification, which passed 2026-12-23.

### G5 · Backup and restore have never been specified

**Decided for #180: back up nothing and rely on sync.** `allowBackup="false"`, and
`data_extraction_rules.xml` excludes every domain from cloud backup and device transfer;
`backup_rules.xml` is gone (minSdk 34). The text below is the finding as it stood before.

`AndroidManifest.xml:14-16` sets `allowBackup="true"` and points at `backup_rules.xml` and
`data_extraction_rules.xml` — both of which are the **stock Android Studio templates with every
rule commented out**. So the default applies: the Room database, the DataStore preferences and
`sync_prefs` are all cloud-backed-up and restored onto a new device.

What that means in practice, given B1:

- The restored `songs` table is keyed by the **old device's MediaStore ids**. The first scan sees
  a near-total id mismatch. The guard does not trip (scan size is normal, only the ids differ), so
  the reconciler does the right thing — strict 1:1 re-link by fingerprint + filename — but it does
  it for the whole library in a single transaction on first launch.
- `sync_prefs.last_sync_time` restores too, so the new device believes it has already synced up to
  that moment and **never pushes anything older**.
- `player_queue_ids` restores pointing at ids that no longer exist.

None of this is necessarily wrong, but none of it has been decided. Write the two rules files
deliberately: at minimum exclude `last_sync_time` and the player-restore keys, and decide whether
the library database is worth restoring at all when the reconciler can rebuild it from MediaStore
and sync can rebuild the metadata.

### G6 · One locale, and no locale config

172 strings extracted, 191 `stringResource` call sites, and exactly **two** hardcoded `Text("…")`
literals left — the I18N work (#70) did its job. But `app/src/main/res/` has only `values/`, there
is no `locales_config.xml` and no `android:localeConfig`, so per-app language selection is not
available and there is no second locale to prove the extraction actually works. Adding one
translation is what tests the other 172 strings.

### G7 · Repository hygiene

Small, but they are in every `git status`:

- `nul` — a zero-byte file in the repo root, created by a `> NUL` redirect run under bash. Delete.
- `build_before.log` — a stray 676-byte log from the #92 measurement. Delete or move under `docs/`.
- `.claude/worktrees/agent-a00384d1a022ffaf1/` — an abandoned agent worktree carrying a full `build/`
  directory. [[status]] records that every *spike* worktree is gone; this one is not.
- `gradle/gradle-daemon-jvm.properties` is untracked by deliberate decision (recorded in [[status]])
  — worth a `.gitignore` entry so it stops appearing as untracked noise.

---

## Suggested order

**Worked, in this order** — A2, A3 and A6 first; then A1, so that nothing measured afterwards was
measuring JIT noise; then A4, A5 and A7; then B1 and B2 together, since both needed the same
scanned-vs-stored diff; then B3. Phase D was decided along the way.

**What is left, in order:**

0. ✅ **Done 2026-09-11** — **S1's keep rules** (`531a651`) and **A11 + B6 (#94)** (`918143c`, PR #132).
   What those spawned, in order: **#134 (G4)** → **#131** (play-count capture) → re-test **#94's box 1**
   on two devices. #134 first, or a service-side counter and a leaked repository will both count one play.
   Box 1 passed 2026-12-23.
1. ✅ **S1's second half (#127) — done.** The minified-build gate landed `7d8d434` and was hardened
   `12afba1` (2026-09-22) to discover its own subjects, so #93's fifth model and five new fields
   are gated the day they merge. **The two-device round-trip passed 2026-12-23**, and #127 is
   closed. #133 (widget) was fixed `b5e0466` and is on `main`.
2. ✅ **A9 — experiment and fix done 2026-09-13.** Experiment confirmed the widget as a real,
   repeatable contributor (roughly 2x the legacy jank rate, 3x the missed vsyncs) but did **not**
   reproduce #125's ~460ms drought at this sample size. Fix landed (downsample + cache + pre-warm
   off `Dispatchers.Main`) and re-measured back down to the widget-removed baseline. **#125 itself
   stays open** pending a re-run of the original manual on-screen-skip gesture. See A9 above.
3. **Re-measure cold-launch-then-scroll p99**, this time with a track-change script alongside the
   scroll script. Everything Phase A promised is in the build and none of it has been measured
   together. This is what decides item 4.
4. **Settle A8**, with **A13** (Compose compiler metrics) turned on first so the decision is made
   against a list of non-skippable composables rather than a guess.
5. ✅ **A11 + B6 (#94) — done 2026-09-11.** It did fix the most separate items, as predicted:
   A11's scan-on-every-Home, B1's cadence, B6's pocket problem, S9's cancellation problem and S3's
   throttle. See B6 for the correction to its premise (WorkManager was already on the classpath).
6. ✅ **A10 (#128) — done 2026-09-13.** `persistCurrentState`/`syncQueueState` no longer redo
   1,376-entry work on an ordinary transition; found unmerged in a worktree from an earlier
   session (with a queue-persistence regression fix on top) during a branch-cleanup pass, verified
   against current main, merged. **A12 still open.**
7. **C1–C3** — sleep timer, sort direction *(plus persistence)*, playback speed. Small, and they
   immediately change how the app feels to live with. ✅ **G4/#134 done 2026-09-13** (same
   branch-cleanup pass as A10) — `PlayerRepository` is released and scoped as a singleton, so C1's
   second injector is no longer the hazard it was.
8. **B12's diagnosis (#129)** — one `sqlite3` dump of the three *Ultimate Collection* tiles. It is twenty
   minutes and it decides whether #91 has a residual, whether `albumId` is the wrong grouping key,
   or whether nothing is wrong at all. Do it before **9**, because case 1 changes what
   `songs_resolved` should group on.
9. **Close the two residual #91 gates** — the manual delete/move acceptance walkthrough, and the
   Compose-**screen** instrumented re-run a locked keyguard blocked. The walkthrough is also where
   B12's case 2 and case 3 would show themselves.
10. **S2–S6** — history dedup, incremental pull, batched push, one transaction, and splitting the
    LWW timestamp. **S4 now has a measured number: ~106 s to push 1,330 songs** on a first sync. All five are in one file and one class; do them as a single sync-correctness
    pass with `SyncOrchestratorTest` extended to cover them. **S6 before B5**, so the hygiene
    plan's overrides inherit a working arbiter instead of a broken one.
11. **B7 folded into B5's query retarget** — one artist definition, settled while those 18 queries
    are already being rewritten rather than in a second pass over them.
12. **B11 → B5 (#93) → C8** — the path column, then [[library-hygiene-plan]] with S1 and S6
    already landed, then folder browsing on top of both.
13. **B8** — indices added in schema v21 (#176), nothing pruned. As first written: one
    indices-and-retention migration. Can ride along with B5's schema v11 rather than taking a bump of its own.
14. **B4 (#97) — implemented 2026-09-26, no longer coupled to B5.** The favourite-column direction
    below was dropped on review: Faves is "rated at or above a threshold" by design, which is a
    naming fix (`Rating.EXCELLENT`, one `FAVES_THRESHOLD` constant), not a schema change. See
    [[faves-threshold-plan]] and [[faves-threshold-design]].
15. **G1, G2** — lint gate and crash reporting, at whatever point you want to start believing the
    absence of bug reports.

Everything after that is Phase C's larger features (C4–C7) and the Settings
refinement — which, per Phase E, should be designed against what B/C/G are all going to want to
put in it.

---

## Acceptance for the phase as a whole

- [x] **Sync round-trips on a release build** — a play count set on one device arrives on another,
      verified on a minified APK, with a gate that would catch it regressing *(S1, #127)*.
      **The gate landed 2026-09-13** (`checkFirestoreKeepRules` in CI) and was **hardened
      2026-09-22** (`12afba1`) to discover its own subjects; **the two-device round-trip
      passed 2026-12-23** on v1.2.1-1
- [ ] Cold-launch-then-scroll p99 under 40ms on the S22 Ultra, from ~95ms at the start — **not
      re-measured since A1**, which left it at ~44ms with A4/A5/A7 still to come
- [ ] **A track change draws frames for its whole duration** — #125 either fixed or attributed,
      with `DECK_MAX_FRAME_STEP_MS` re-examined afterwards *(A9/A10, #128)*. **Both A9 and A10 are
      now fixed (2026-09-13)**, neither reproduced #125's ~460ms drought — #125 still needs its own
      re-run of the original manual gesture before this box can check
- [x] No `Collator` sort, `Palette.generate` or DataStore write on `Dispatchers.Main` — 2026-09-04
      (A4/A5/A7). **A10 (2026-09-13)** stopped `persistCurrentState()` from joining the queue ids
      on the main thread on every track change; it now only runs when the queue itself changed
- [x] A deleted file disappears from the library on the next scan, with its play count re-linked
      if the file merely moved — 2026-09-08 (#91); the manual walkthrough is the open check
- [ ] **No album appears twice** — was ticked on 2026-09-08 (#91) and is **un-ticked as of
      2026-09-10**: three *The Ultimate Collection* tiles on the real library (#129). Re-tick only
      on a diagnosis, not on a fix — the distinct-`albumId` case would mean the criterion was wrong
- [x] **The library rescans without the user navigating to Home** *(A11 + B6)* — #94, 2026-09-11
- [ ] Sleep timer, playback speed and sort direction shipped — and the sort survives a restart
- [x] The streaming decision recorded in [[status]] — 2026-09-06, stay local-only (#98)
- [ ] The four offline gates green, the instrumented suite device-run, **and at least one gate
      running against a minified build**
