---
type: design
feature: background-sync
status: complete
tags:
  - type/design
  - status/complete
  - feature/background-sync
---

# Background sync (#94) — Design

## Overview

Sync no longer depends on the app being open. A `SyncWorker` runs on a 12-hour periodic WorkManager
job that carries both the MediaStore rescan and the metadata sync, plus a throttled one-shot on app
resume and an expedited one-shot when playback stops. Every sync trigger in the app now routes
through WorkManager, so none of them can be cancelled by the Activity going away. Along the way this
closes **A11** (the library scan gate that could never fire), **S9**'s cancellation problem, part of
**S3**'s unthrottled-resume cost, and lands the keep-rule half of **S1 (#127)**.

## What was built

**Layer 0 — S1's keep rules**
- `app/proguard-rules.pro`: `-keep class …data.sync.Firestore** { *; }` plus a `<init>()` rule.
  Background sync makes #127 dangerous rather than merely broken — an unattended, destructive
  playlist pull — so this had to land first.

**Layer 1 — WorkManager**
- `gradle/libs.versions.toml`, `app/build.gradle.kts`: `work = "2.11.2"`, `androidxHilt = "1.4.0"`;
  `work-runtime-ktx`, `hilt-work`, `ksp(hilt-compiler)`.
- `SyncPlayerApplication.kt`: implements `Configuration.Provider` (a Kotlin `val`), injecting
  `HiltWorkerFactory`.
- `AndroidManifest.xml`: removes `androidx.work.WorkManagerInitializer` from `InitializationProvider`.

**Layer 2 — data**
- `di/DataStoreModule.kt`: `SharedPreferencesMigration(ctx, "sync_prefs", keysToMigrate = setOf("last_sync_time"))`.
- `data/sync/SyncOrchestrator.kt`: `lastSyncTime` is now a `StateFlow<Long>` off DataStore;
  `sync()` / `syncIfDue()` return a `SyncOutcome`; `hasPendingChanges()`; `markSyncingOptimistically()`.
- `data/LibraryScanGate.kt` **(new)**: the persisted 24h rescan gate, shared by the worker and
  `LibraryViewModel`.
- `SongDao` / `PlaylistDao` / `ListeningHistoryDao`: `SELECT EXISTS(...)` pending-change queries.

**Layer 3 — worker**
- `data/sync/SyncWorkRunner.kt` **(new)**: all of `doWork()`'s logic as an injectable class.
- `data/sync/SyncWorker.kt` **(new)**: `@HiltWorker` adapter + `workResultFor` / `SyncWorkResult`.
- `data/sync/SyncScheduler.kt` + `SyncSchedulerImpl.kt` **(new)**: the three scheduling entry points.
- `di/AppModule.kt`: `@Singleton` on `bindSongRepository`; `SongRepositoryImpl.refreshLibrary()`
  gains a `Mutex`.

**Layer 4 — call sites**
- `MainActivity.kt`, `SettingsViewModel.kt`, `LibraryStatusViewModel.kt`, `LibraryViewModel.kt`,
  `HomeScreen.kt`, `PlaybackService.kt`.

**Layer 5 — tests**: +31 (402 → **433**), all passing. New `LibraryScanGateTest`,
`SyncWorkResultTest`, `SyncWorkRunnerTest`; rewritten `SyncOrchestratorTest`.

## Design decisions

- **WorkManager was already here.** #94 and the roadmap both say "no `androidx.work` dependency in
  the project at all — zero matches". That was a grep of *source*, not of the resolved classpath:
  `androidx.work:work-runtime:2.7.1` arrives transitively via `androidx.glance:glance-appwidget:1.1.1`,
  which is also why `proguard-rules.pro` already carried `InputMerger` keep rules nobody added. So
  Layer 1 was a **version bump under Glance**, not a new dependency — and the manifest edit and
  `Configuration.Provider` had to land together, because removing `WorkManagerInitializer` makes
  `WorkManager.getInstance()` throw for the incumbent user.

- **Scan and sync share one job.** Per the roadmap's sequencing item 5. One periodic job fixes A11's
  missing cadence, B1's grace-period assumption and B6's pocket problem at once.

- **The throttle lives in the scheduler, not the worker.** Evaluating the 30-minute window only
  inside `doWork()` would still cost a scheduled job and a process wake per resume. Screen
  on/off/on must not enqueue three jobs against the same window.

- **Only the post-playback job is expedited.** Expedited quota is finite; spending it on periodic
  and resume work is what demotes the syncs that matter.

- **Three distinct unique work names.** `sync_now` and `sync_after_playback` sharing a name under
  `KEEP` would let a pending post-playback job (carrying `minInterval = 30 min`) silently swallow an
  explicit "Sync now" tap.

- **`markSyncingOptimistically()` only on an explicit tap.** A network-constrained job can sit
  pending indefinitely, and nothing clears `Syncing` until the worker actually runs. Applied to the
  resume path this painted "Syncing" into the library chrome on every offline app open and left it
  there — worse than today, where the direct call fails fast to `Error`. `force = true` is exactly
  the case the optimistic marker was introduced for.

- **The `init` seed is guarded.** Moving it into `appScope.launch` races the first real sync;
  without `update { if (it is Idle) … else it }` a completed `Success(now)` gets overwritten by the
  stale saved timestamp.

- **The scan gate's absent-key default is `0L`.** Seeding it to `System.currentTimeMillis()` *is*
  the A11 bug — it makes a fresh install's first scan look as though it already happened.
  `markScanned` fires on the success path only, or a revoked permission would block rescans for 24h
  across restarts.

- **`SyncWorkRunner` holds the logic; `SyncWorker` is a ~10-line adapter.** `androidTest` has no
  Hilt runner, so logic left inside `doWork()` would be untestable. This keeps the guard, the auth
  resolution, the scan gate and the outcome mapping all JVM-testable with the existing fakes.

- **`@Singleton` + `Mutex` on `SongRepository`.** The worker is a second injector. The repository is
  stateless, so the instance count is harmless — but two unsynchronised `LibraryReconciler` passes
  are not, with #129 open and undiagnosed.

## Device verification (S22 Ultra / Android 16, 2026-09-10)

Confirmed:

- **A full sync runs end to end.** `sync() starting … lastSyncTime=0` → push 1,330 songs
  (19:42:35 → 19:44:21, **~106 s**), 1 playlist, 216 history events → pull (~12 s) →
  `sync() completed successfully`. That ~106 s is **S4's sequential-round-trip cost measured on
  real data**, and it is the strongest argument yet for batching the song push.
- **The resume throttle works.** A cold start 45 s after a sync logged
  `syncNow(force=false) skipped — last sync 45703ms ago` and enqueued nothing at all — no job, no
  process wake. This is S3's unthrottled-resume cost closed.
- **The periodic job is armed correctly**: `sync_periodic` → JobScheduler id 20,
  `TIME=+11h40m41s` (12 h period), network-constrained.
- **Offline retry (#94 acceptance box 2)**, read straight off `dumpsys jobscheduler`:
  in airplane mode the job's required `CONNECTIVITY` sat in `Unsatisfied constraints` — held
  pending, not failed — and moved to `Satisfied constraints` the moment the network returned,
  leaving only `TIMING_DELAY` (the unelapsed period).
- **A11 confirmed**: album→back, artist→back, Settings→back produced **zero** `refreshLibrary:`
  lines, where every one of those was previously a full MediaStore scan.
- **No crash on cold launch** — the manifest / `Configuration.Provider` pairing is sound.
- **The incremental push filter works.** A second sync read `lastSyncTime=1789062274939` back out of
  DataStore and pushed `0 songs / 0 playlists / 0 history` in ~2.7 s. Settings independently showed
  "Last sync: Sep 10, 7:44 PM", so the value round-trips correctly.
- **"Sync now" feedback, both directions** (the `markSyncingOptimistically` gate): the resume path
  left the chrome reading "SYNCED now", while an explicit Settings tap showed "Syncing…" with a
  spinner immediately. Which is exactly the split the `if (force)` gate exists for.
- **Play counting works with the app backgrounded, and also after a recents-swipe** — see the
  corrected #131 note under Known gaps.

Ruled out, having first looked like a regression: `sync_periodic` was observed `ENQUEUED` with
**Job Id `null`** and no OS job. That is the documented post-force-stop state for *any* app —
force-stop cancels a package's JobScheduler jobs, and WorkManager's `ForceStopRunnable` re-arms
them on next launch, which is exactly what happened (same WorkSpec UUID `c243a3af`, new job id 20).
The app's standby bucket was **10 = ACTIVE**, so vendor throttling was not involved either. The
real residual is a platform one, not a defect: **a force-stop, or a vendor "sleep", leaves
background sync dead until the user next opens the app** — which blunts the pocket problem this
change exists to solve.

## Known gaps

- **#94's acceptance box 1 is not ticked**, but the gap is **narrower than first written**. Device
  testing corrected this: with the app backgrounded *and* with the Activity **swiped from recents**,
  a play count increments normally (`playCount 0 → 1` in both cases). Swiping from recents destroys
  the Activity but not the process — `PlaybackService` keeps it alive, and nothing cancels
  `PlayerRepositoryImpl`'s `repositoryScope` or releases its `MediaController`, so the 500 ms tick
  at `PlayerRepositoryImpl.kt:261` keeps counting for the life of the process. (That leak is itself
  the concrete path to **G4**'s double-count hazard: the binding is unscoped, so the next Activity
  builds a *second* repository and tick while the first still runs.)

  What remains genuinely uncounted is only **a process where `MainActivity` never ran** — Android
  Auto, a Bluetooth button, or the widget's `restoreQueueAndPlay()` cold start. There
  `PlayerViewModel` never calls `initialize()`, so no tick exists. **Not yet reproduced on device**:
  a force-stopped app's widget `PendingIntent`s are inert, the `MediaLibraryService` cannot be
  started from shell (`Requires permission BIND_MEDIA_BROWSER_SERVICE`), and `am kill` will not kill
  a process with running services. Tracked, with corrected scope, in **#131**.
- **`SyncWorker` has no instrumented test.** `androidTest` has no Hilt runner and there is no
  `hilt-android-testing`. Mitigated by the `SyncWorkRunner` extraction. `work-testing:2.11.2` is
  already in the Gradle cache if the real thing is wanted.
- **Still unverified on device**, all blocked by a secured lockscreen and/or a single device:
  - **The Glance widget is stale — confirmed, attribution still open.** The home-screen widget sat
    on "Hey Jude – The Beatles" through a cold launch, a track skip, and two further tracks played
    in-app. **Whether #94 caused it is unproven**: #125 and #128 are open widget defects already,
    and the WorkManager bump (2.7.1 → 2.11.2) is underneath Glance, which is the incumbent user.
    Needs a retest against a pre-#94 build before it is blamed here.
  - **Playback in a process where `MainActivity` never ran** — see the #131 note above for why it
    could not be staged.
  - **Cross-device convergence** — needs a second device.
- **The `SharedPreferencesMigration` is unobserved.** `shared_prefs/sync_prefs.xml` does not exist
  on the test device (it had never completed a sync while signed in), so `lastSyncTime=0` on first
  run is correct rather than a migration failure — but the migration branch itself never executed.
- Note `logD`/`logW` are gated on `BuildConfig.DEBUG`, so the release build that Layer 0 exists for
  must be verified by watching a second device's data, not by logcat.
- **G5's cheapest backup fix is gone.** `last_sync_time` used to be one
  `domain="sharedpref" path="sync_prefs.xml"` line to exclude from cloud backup; it now shares
  `datastore/app_state.preferences_pb` with `library_selected_tab` and `library_last_scan`, which
  file-granular backup rules cannot separate. No longer matters: #180 backs up nothing.
- **Two files are over the 300-line cap** and need a decision (a seam, or an exception entry in
  CLAUDE.md alongside the existing two): `SyncOrchestrator.kt` at **319** — proposed seam: extract
  `push()`/`pull()` into a `SyncTransfer` collaborator; and `LibraryViewModel.kt` at **349**, which
  was already 345 and over cap *before* this change — proposed seam: extract the three per-tab flow
  blocks, mirroring the `QueueSheet` / `QueueSheetSections` precedent. Neither was split here.
- **The baseline profile predates this change** and needs regenerating on a device.
