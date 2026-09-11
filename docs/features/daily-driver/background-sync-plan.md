---
type: plan
feature: background-sync
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/background-sync
---

# SYNC-B6 (#94) — background sync via WorkManager

*Revision 2 — corrected after an Opus review pass. Changes from r1 are marked **[R]**.*

## Context

`MainActivity.onResume` is the only sync trigger in the app (`MainActivity.kt:45`). For an app whose
premise is syncing metadata across devices, that means a phone playing in your pocket never syncs,
an interrupted sync never retries, and `lifecycleScope` cancels a sync in flight the moment the
Activity goes away.

The roadmap's second pass sharpened this into four defects that one change fixes:

- **B6 (#94)** — no background sync at all.
- **S9** — sync is Activity-scoped, so a rotation or back-press cancels it mid-flight; `lastSyncTime`
  is written only after *both* halves complete, so the next sync redoes everything.
- **S3 (partly)** — every resume is a full unthrottled sync, and every sync reads the entire remote
  song collection. Screen on/off/on is three full syncs.
- **A11** — `LibraryViewModel.lastScanTimestamp` is an in-memory `MutableStateFlow` seeded to
  `System.currentTimeMillis()`, so its 24-hour gate can never fire, and `HomeScreen.kt:67`'s
  `LaunchedEffect(Unit) { refreshLibrary() }` re-runs a full MediaStore scan on every Home entry.

**[R] Correction to the issue's premise.** #94 and the roadmap both say "no `androidx.work`
dependency in the project at all — zero matches". That was a grep of the *source*, not of the
resolved classpath. `androidx.work:work-runtime:2.7.1` is already merged in transitively:
`app/build/intermediates/merged_manifest/debug/.../AndroidManifest.xml:243` carries
`androidx.work.WorkManagerInitializer`, and the blame report attributes lines 238–264 to
`[androidx.work:work-runtime:2.7.1]`. That is also why `proguard-rules.pro:23-28` already carries
`InputMerger` keep rules nobody remembers adding. Confirm the source with
`.\gradlew.bat :app:dependencies --configuration debugRuntimeClasspath` as the first implementation
step (Glance is the likely origin).

Four decisions confirmed with the user during planning:

1. **Fold in S1's (#127) proguard keep rules first.** Background sync makes #127 dangerous rather
   than merely broken: in a release build every `pull()` deserialises to defaults, and for
   playlists that is destructive. Today it only fires when you open the app.
2. **The worker carries the library scan as well as the sync**, and A11's gate is made real.
3. **Every sync trigger routes through WorkManager**, including Settings' "Sync now".
4. **`lastSyncTime` moves from `sync_prefs` into the `app_state` DataStore**, with a
   `SharedPreferencesMigration` so nobody re-pushes their whole library.

Cadence: **12h periodic**, **30 min resume throttle**, Home's scan gate stays 24h.

## Scope

**Included:** the WorkManager version bump and Hilt wiring; `SyncWorker` + `SyncWorkRunner` +
`SyncScheduler`; periodic, resume and post-playback scheduling; exponential backoff; S1's keep
rules; `lastSyncTime` → DataStore; A11's persisted scan gate via a shared `LibraryScanGate`.

**Excluded:** S2–S8. #127's *regression-gate* half (a test that runs against a minified build) stays
on #127; only its keep rules land here.

**[R] #94's acceptance box 1 cannot be ticked by this change.** "Play counts generated with the app
closed reach the other device" has a second half this does not fix: play counting lives at
`PlayerRepositoryImpl.kt:261`, driven by a `MediaController` that exists only because the
activity-scoped `PlayerViewModel` created it. Swipe the Activity away and counting stops; start
playback from Android Auto or a Bluetooth button with no Activity and nothing is ever counted, so
there is nothing for the worker to sync. **File "move play counting into `PlaybackService`" as its
own issue before implementing**, and point box 1 at it.

---

## Layer 0 — S1's keep rules

`app/proguard-rules.pro`:

```proguard
# The app's own Firestore documents are bound by reflection on field names, so R8 must not
# rename them or strip the synthesised no-arg constructor. See #127.
-keep class com.jpishimwe.syncplayer.data.sync.Firestore** { *; }
-keepclassmembers class com.jpishimwe.syncplayer.data.sync.Firestore** {
    <init>();
}
```

`Firestore**` covers all five affected symbols — `FirestoreSongMetadata`, `FirestorePlaylistSong`,
`FirestorePlaylist`, `FirestoreHistoryEvent` (`FirestoreModels.kt:8,19,36,50`) and the
`FirestoreModelsKt` facade holding `isDeleted`. Verify by regenerating
`app/build/outputs/mapping/release/mapping.txt` and confirming the field names survive.

## Layer 1 — WorkManager bump, manifest, Application

**[R] This is a version bump, not a new dependency, and its two halves must land in one commit.**
Removing `WorkManagerInitializer` makes `WorkManager.getInstance()` throw `IllegalStateException`
unless the Application implements `Configuration.Provider` — and the transitive owner (Glance) can
call `getInstance()` without us. Never leave the tree in a state where one half is in.

`gradle/libs.versions.toml` — add `work = "2.11.2"` and `androidxHilt = "1.4.0"`, plus
`androidx-work-runtime-ktx`, `androidx-hilt-work`, `androidx-hilt-compiler`. (`androidx.hilt` is
already at 1.4.0 via `hiltNavigationCompose`; a distinct key avoids renaming the existing entry.)
An explicit `implementation` on `work-runtime-ktx:2.11.2` overrides the transitive 2.7.1.

`app/build.gradle.kts` — `implementation(libs.androidx.work.runtime.ktx)`,
`implementation(libs.androidx.hilt.work)`, `ksp(libs.androidx.hilt.compiler)` alongside the existing
`ksp(libs.hilt.android.compiler)`. Both KSP processors coexist — `hilt-compiler:1.4.0` ships its own
`SymbolProcessorProvider` service entry.

**[R]** `SyncPlayerApplication.kt` — `Configuration.Provider` is a Kotlin **`val`**, not a method:

```kotlin
@HiltAndroidApp
class SyncPlayerApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
```

**[R]** `AndroidManifest.xml` — remove the default initialiser, `android:value` included:

```xml
<provider
    android:name="androidx.startup.InitializationProvider"
    android:authorities="${applicationId}.androidx-startup"
    android:exported="false"
    tools:node="merge">
    <meta-data
        android:name="androidx.work.WorkManagerInitializer"
        android:value="androidx.startup"
        tools:node="remove" />
</provider>
```

**[R] Drop r1's rationale note about keeping WorkManager off the cold-start path** — it was wrong
twice. WorkManager is *already* initialised at cold start today by `InitializationProvider`, and
`MainActivity.onResume` is itself on that path. The real reason to remove it is that
`WorkManagerInitializer` calls `WorkManager.initialize(ctx, Configuration.Builder().build())` and
never consults `Configuration.Provider`, so the Hilt factory would be silently ignored.

Gate: `assembleDebug`. **Re-check the Glance widget on device** — it is the incumbent WorkManager
user and this bump is under it.

## Layer 2 — data layer

`di/DataStoreModule.kt` — **[R]** add the migration with an explicit key set:

```kotlin
produceMigrations = { ctx ->
    listOf(SharedPreferencesMigration(ctx, "sync_prefs", keysToMigrate = setOf("last_sync_time")))
}
```

Import from `androidx.datastore.preferences`, not `androidx.datastore.migrations`. The explicit key
set matters: `MIGRATE_ALL_KEYS` makes `shouldRunMigration` return `true` unconditionally, re-opening
`sync_prefs` on every process start on the DataStore init path. With a key set it returns `false`
once the key is present. Adding `produceMigrations` to a store that already holds
`library_selected_tab` is safe — DataStore keeps no per-store migration bookkeeping, and existing
keys are never overwritten.

`data/sync/SyncOrchestrator.kt`
- Drop `@ApplicationContext Context` + `SharedPreferences`; inject `DataStore<Preferences>` and
  `@ApplicationScope CoroutineScope` (both already provided — `DataStoreModule`, `SyncModule.kt:41-44`).
- **[R]** `lastSyncTime` becomes a flow with a *synchronous* start, so `LibraryStatusViewModel`'s
  `combine` is not gated on file I/O:
  ```kotlin
  val lastSyncTime: StateFlow<Long> =
      dataStore.data.map { it[KEY_LAST_SYNC_TIME] ?: 0L }
          .stateIn(appScope, SharingStarted.Eagerly, 0L)
  ```
  Without this, `status` sits at `initialValue = NeverSynced` until the first DataStore read lands —
  a "Never synced" flash that does not happen today.
- **[R]** The `init` seed of `_syncStatus` moves into `appScope.launch`, which races the first real
  sync: `MainActivity.onResume` enqueues immediately, `sync()` sets `Syncing` → `Success(now)`, and
  the still-pending seed then overwrites it with the *old* timestamp. Guard it:
  ```kotlin
  _syncStatus.update { if (it is SyncStatus.Idle) SyncStatus.Success(saved) else it }
  ```
- Return an outcome instead of swallowing silently:
  ```kotlin
  enum class SyncOutcome { SUCCESS, NOT_SIGNED_IN, SKIPPED_TOO_SOON, FAILED }
  suspend fun sync(): SyncOutcome
  suspend fun syncIfDue(minIntervalMs: Long): SyncOutcome   // replaces syncIfSignedIn()
  ```
  `sync()` keeps its `try/catch` and its `SyncStatus.Error` assignment; it just also reports.
- **[R]** Read `lastSyncTime` **once** per sync and thread it through. There are three reads today
  (`:82` log, `:101` in `push`, `:235` in `pull`); change to `push(userId, lastSync)` /
  `pull(userId, lastSync)`. No consistency hazard exists — nothing writes between them — but three
  suspend DataStore collections per sync where one would do.
- `suspend fun hasPendingChanges(): Boolean` — **[R]** back it with `SELECT EXISTS(...)` DAO queries,
  not `getAllSongsList()`. r1's version loaded 1,376 rows to answer a boolean and `push()` then
  loaded them again, on every pause. **[R]** Note the two predicates differ and must not be
  conflated: songs and playlists test `lastModified > lastSync || (lastSync == 0L && lastModified == 0L)`;
  history tests `playedAt > lastSync`. Extract the songs/playlists predicate — currently inlined
  twice in `push()` — into one private helper.

**[R]** `data/LibraryScanGate.kt` **(new)** — the worker and `LibraryViewModel` must agree on one
persisted `library_last_scan` key, so the gate belongs in `data/`, not duplicated in both:

```kotlin
@Singleton
class LibraryScanGate @Inject constructor(private val dataStore: DataStore<Preferences>) {
    suspend fun isDue(now: Long, intervalMs: Long): Boolean   // absent key => 0L => DUE
    suspend fun markScanned(at: Long)
}
```

**[R] The absent-key default is `0L`, not `currentTimeMillis()`** — seeding it to "now" is precisely
the A11 bug. A fresh install must scan. **[R] `markScanned` is called on the success path only**:
`LibraryViewModel.kt:270` currently stamps *before* the scan and `:272-278` swallows the exception.
In memory that self-heals on process restart; persisted, a revoked permission or an unmounted card
would block all rescans for 24 hours across restarts.

This also resolves the file-size problem: it lifts `lastScanTimestamp`, `refreshError` and the gate
arithmetic out of `LibraryViewModel.kt`, which is **already 345 lines** — over CLAUDE.md's 300 cap
and not on the exception list.

Gate: `assembleDebug`.

## Layer 3 — the runner, the worker and the scheduler

**[R]** `data/sync/SyncWorkRunner.kt` **(new)** — all of `doWork()`'s logic, as an injectable class,
so it is JVM-testable with the existing fakes instead of needing a Hilt instrumentation runner:

```kotlin
@Singleton
class SyncWorkRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncOrchestrator: SyncOrchestrator,
    private val songRepository: SongRepository,
    private val authRepository: AuthRepository,
    private val scanGate: LibraryScanGate,
) {
    suspend fun run(spec: SyncWorkSpec): SyncOutcome
}
```

`run()`:
1. If `spec.requirePendingChanges` and `!syncOrchestrator.hasPendingChanges()` → `SUCCESS`.
2. **[R]** Resolve auth via `authRepository.authState.first()`, not `currentUserId`. On a
   cold-started background process `firebaseAuth.currentUser` may not have restored yet; `authState`
   is `stateIn(…, Eagerly, currentStateFromAuth())` so it always has a value. Without this the
   periodic sync silently no-ops forever — exactly acceptance criterion 1.
3. If `spec.includeScan`, `READ_MEDIA_AUDIO` is granted (plain `ContextCompat.checkSelfPermission` —
   `PermissionHandler` is a composable) and `scanGate.isDue(now, 24h)` → `songRepository.refreshLibrary()`,
   then `scanGate.markScanned(now)` **on success only**.
4. `syncOrchestrator.syncIfDue(spec.minIntervalMs)`.

`data/sync/SyncWorker.kt` — **[R]** a ~10-line adapter. The `@AssistedInject` constructor shape is
the single most common `@HiltWorker` failure, so spell it out; the two `@Assisted` parameters must
come first, in this order:

```kotlin
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val runner: SyncWorkRunner,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result =
        when (workResultFor(runner.run(specFrom(inputData)), runAttemptCount)) { ... }
}

internal fun workResultFor(outcome: SyncOutcome, runAttemptCount: Int): SyncWorkResult
// FAILED + runAttemptCount < MAX_ATTEMPTS -> RETRY ; FAILED at cap -> FAILURE ; else SUCCESS
```

`SyncWorkResult` is app-owned — `ListenableWorker.Result` has no usable `equals`. **[R]** The cap is
load-bearing only for the one-shots: for a periodic `WorkSpec` both `Success` and `Failure` take
`resetPeriodic()`, which resets `runAttemptCount` and re-arms the period, so `FAILURE ≡ SUCCESS`
there. That is the desired behaviour; just do not read it as "periodic work gives up".

`data/sync/SyncScheduler.kt` (interface) + `SyncSchedulerImpl.kt`, following the project's
`Repository`/`RepositoryImpl` idiom so `SettingsViewModelTest` can fake it:

```kotlin
interface SyncScheduler {
    fun ensurePeriodicSyncScheduled()
    suspend fun syncNow(force: Boolean)
    fun syncAfterPlayback()
}
```

**[R]** Corrections to r1's scheduling:

- **The throttle moves into `SyncSchedulerImpl`**, not just the worker. r1 enqueued an *expedited*
  one-shot on every resume and evaluated the 30-min window inside the worker — so screen on/off/on
  was still three scheduled jobs, three process wakes, and three draws against the expedited quota,
  which is what demotes the syncs you actually care about. Read `lastSyncTime` before enqueuing.
- **[R] Only `syncAfterPlayback()` is expedited.** Periodic and resume-triggered work is ordinary.
- **[R] Distinct unique work names**, or `syncNow(force = true)` gets silently swallowed by a
  pending post-playback job carrying `minInterval = 30 min`:

| Method | Unique name | Policy | Expedited | Spec |
|---|---|---|---|---|
| `ensurePeriodicSyncScheduled` | `sync_periodic` | `ExistingPeriodicWorkPolicy.KEEP` | no | scan + sync, `minInterval = 0` |
| `syncNow(force)` | `sync_now` | `REPLACE` if `force` else `KEEP` | no | sync only, `minInterval = 0` if forced else 30 min |
| `syncAfterPlayback` | `sync_after_playback` | `ExistingWorkPolicy.KEEP` | yes | sync only, `requirePendingChanges = true` |

  **[R]** `KEEP` rather than r1's `UPDATE` for the periodic request: `UPDATE` is a DB write plus a
  `JobScheduler.schedule` on every resume. It does not reset the 12h period, so `UPDATE` was safe —
  just not free. Reserve it for a version-gated spec change.

All requests use `Constraints(requiredNetworkType = NetworkType.CONNECTED)` and
`setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, SECONDS)` (min is 10s, so 30s passes). Expedited
requests carry `setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)`; minSdk 34 ≥ 31
means `getForegroundInfo()` is never called, so no notification is needed, and a network constraint
is compatible with expedited (only content-URI triggers, `requiresCharging`, `requiresBatteryNotLow`,
`requiresDeviceIdle` and a non-zero initial delay are rejected).

Constants: `PERIODIC_INTERVAL = 12h`, `RESUME_MIN_INTERVAL = 30min`, `SCAN_GATE = 24h`.

`di/SyncModule.kt` — `@Binds` for `SyncScheduler`.
**[R]** `di/AppModule.kt:34-35` — add `@Singleton` to `bindSongRepository`, and a `Mutex` around
`SongRepositoryImpl.refreshLibrary()`. Without it the worker gets its own `SongRepositoryImpl`, its
own `MediaStoreScanner` and its own `LibraryReconciler`, and two reconcile passes can interleave.
r1's claim that `SongRepositoryImpl` is stateless is correct — but it is the *concurrency*, not the
instance count, that bites, and with #129 (three duplicate *Ultimate Collection* albums) open and
undiagnosed this is a poor moment to add a second unsynchronised reconcile path.

Gate: `assembleDebug`.

## Layer 4 — call sites

| File | Change |
|---|---|
| `MainActivity.kt` | Inject `SyncScheduler` instead of `SyncOrchestrator`. `onResume` → `ensurePeriodicSyncScheduled()` + `syncNow(force = false)`. |
| `ui/settings/SettingsViewModel.kt` | **[R]** *Add* `SyncScheduler`; it keeps `SyncOrchestrator` for `syncStatus` in `uiState` (`:29-42`). `SyncNow` → `syncScheduler.syncNow(force = true)`. **[R]** Routed through a network-constrained job, tapping it offline enqueues work that never starts and `syncStatus` never changes — the button visibly does nothing. Have the scheduler set `SyncStatus.Syncing` optimistically, or observe `getWorkInfosForUniqueWorkFlow("sync_now")`. |
| `ui/navigation/LibraryStatusViewModel.kt` | Fold `syncOrchestrator.lastSyncTime` into the `combine` as a third flow. **[R]** The KDoc at `:31-37` and `SyncOrchestrator.kt:53-58` both say the `Idle && lastSyncTime > 0` branch "is unreachable"; after this change it is *the* load-bearing path. Update both, and rename `LibraryStatusViewModelTest.kt:39` (`...unreachable after task 10, kept as a floor`). |
| `ui/shared/LibraryViewModel.kt` | `lastScanTimestamp` + `refreshError` gate → the injected `LibraryScanGate`. `onAppResumed()` consults it. Stamp on success only. |
| `ui/home/HomeScreen.kt` | **[R] Delete `LaunchedEffect(Unit) { refreshLibrary() }` (`:67-69`) outright** — do *not* change it to `onAppResumed()`. `:70-80` already registers a `LifecycleEventObserver` calling `onAppResumed()` on `ON_RESUME`, and `LifecycleRegistry` catches a newly-added observer up to the current state. Keeping both would fire the gate twice on every Home entry, racing two async DataStore reads. |
| `service/PlaybackService.kt` | Inject `SyncScheduler` (it is already `@AndroidEntryPoint`, `:34`); add a second `Player.Listener` next to `widgetListener` (added in `onCreate`, `:87`) calling `syncAfterPlayback()` on `onIsPlayingChanged(false)` and `onPlaybackStateChanged(STATE_ENDED)`. Unique-work `KEEP` plus the pending-changes guard debounce a pause-resume flurry. |

**[R] File-size cap.** `LibraryScanGate` takes `LibraryViewModel` back under 300. `PlaybackService.kt`
(277) and `SyncOrchestrator.kt` (247) will both cross it. Decide per file at implementation time —
a real seam, or an exception entry in CLAUDE.md alongside the two existing ones. Do not split for
line count alone.

Gate: `assembleDebug`.

## Layer 5 — tests

- `SyncOrchestratorTest` — replace the mockk `Context` + `SharedPreferences` setup with the existing
  `app/src/test/.../data/FakeDataStore.kt` (it implements `data` and `updateData` over a
  `MutableStateFlow`, so `edit {}`, `.first()` and `.map{}` all work; `LibraryViewModelSavedStateTest`
  already uses it this way). **[R]** Pass a `CoroutineScope(UnconfinedTestDispatcher())` as the
  `@ApplicationScope` — `SyncModule.kt:44` is `CoroutineScope(SupervisorJob())` with no dispatcher,
  so it lands on `Dispatchers.Default`, and the orchestrator is built in `@BeforeEach` *outside*
  `runTest`, which would make the two seeding tests (`:347-376`) flaky. `MainDispatcherRule`'s
  dispatcher is `private` with no accessor, so it cannot be reused.
  New cases: `syncIfDue` skips inside the window and runs outside it; `sync()` returns
  `SUCCESS`/`FAILED`/`NOT_SIGNED_IN`; `hasPendingChanges` across all three predicates; **[R]** the
  seed does not clobber a completed sync.
- **[R]** New `SyncWorkRunnerTest` — the pending-changes guard, the auth resolution, the scan gate
  and the success-only stamp, all JVM-testable now that the logic is out of the worker.
- New `SyncWorkResultTest` — `workResultFor` across outcomes and the retry cap.
- New `LibraryScanGateTest` — absent key means due; stamp then not due; interval boundary.
- `SettingsViewModelTest` — fake `SyncScheduler`; assert `SyncNow` calls `syncNow(force = true)`.
- **[R]** `LibraryViewModelTest.kt:307` — `onAppResumed does not trigger refresh on fresh ViewModel`
  **inverts**. It passes today only because of `LibraryViewModel.kt:124`'s
  `MutableStateFlow(System.currentTimeMillis())`, which *is* the A11 bug. A fresh install with no
  stored key must now refresh.
- `LibraryStatusViewModelTest` — the added `lastSyncTime` flow, and the renamed "unreachable" case.

Gate: `testDebugUnitTest`, then `ktlintCheck` and `assembleDebugAndroidTest`.

**Known test gap** for the design doc: `SyncWorker` itself gets no instrumented test — `androidTest`
has no Hilt runner (`app/build.gradle.kts:24` is the stock `AndroidJUnitRunner`, and there is no
`hilt-android-testing`). With the `SyncWorkRunner` extraction the worker is a ~10-line adapter over
tested pieces. `work-testing:2.11.2` is already in the Gradle cache if the real thing is wanted later.

## Verification

Four offline gates:
```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Layer 0: `.\gradlew.bat assembleRelease`, then grep
`app/build/outputs/mapping/release/mapping.txt` for
`com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata` and confirm the field names survive.

On-device:
1. `adb shell dumpsys jobscheduler | grep syncplayer` — the periodic job is registered after one
   app open. Confirm the Glance widget still updates after the WorkManager bump.
2. Force a run: `adb shell cmd jobscheduler run -f com.jpishimwe.syncplayer <jobId>`. **[R] On a
   debug build only** — `util/Log*.kt` gates `logD`/`logW` on `BuildConfig.DEBUG`, so
   `sync() completed successfully` and `refreshLibrary:` never appear in release. Verify the release
   build (the one Layer 0 exists for) by watching the second device's data instead.
3. **[R] Two separate tests, expecting opposite results.** (a) Play several tracks with the app
   *backgrounded but alive* → counts recorded, post-playback sync fires, counts appear on device 2.
   (b) Play with the Activity *swiped away* → expect **zero** counts, because `PlayerViewModel` and
   its `MediaController` died with it. (b) failing is the known gap, not a regression.
4. **Offline retry (acceptance 2):** airplane mode, trigger a sync, confirm the job stays pending on
   the network constraint, then re-enable and confirm it runs.
5. Confirm backing out of an album/artist/settings screen no longer logs `refreshLibrary:` (A11) —
   **[R]** debug build only, same logging reason as step 2.

## Documentation

**[R]** `docs/process.md` Step 2 wants a feature plan in `docs/features/<feature>/`. Write
`docs/features/daily-driver/background-sync-plan.md` (this document) and, after implementation,
`background-sync-design.md`. The design doc must carry: the corrected "WorkManager was already
transitively present" premise; the acceptance-box-1 gap; and **[R]** a note that G5's cheapest
backup fix disappears — `last_sync_time` was one `domain="sharedpref" path="sync_prefs.xml"` line to
exclude, and now shares `datastore/app_state.preferences_pb` with `library_selected_tab` and
`library_last_scan`, which backup rules cannot separate.

Then update `daily-driver-roadmap.md` (A11, B6, S9, S1's keep-rule half), `docs/status.md` and the
CLAUDE.md snapshot. The checked-in baseline profile predates this change; regenerating it needs a
device and is a follow-up, not a gate.
