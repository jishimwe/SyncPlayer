---
type: plan
feature: logger
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/logger
---

# Logging and Debugging Methodology - Plan

**Written** 2026-12-22 against `0cf57b8`. Extends [[logger-plan]] / [[logger-design]] (the existing
helper), implements G2 of [[daily-driver-roadmap]]; tracked in #206, replaces #178.

**Corrected** 2027-01-01 against `7811235`, after the sync rewrite (`d9b50aa` to `16793d1`), #179 and the
artist image changes. Line numbers in Tasks are from that commit. The app was not built or run for the correction.

## Context

The app has a logging helper but no methodology. On the tablet (debug) that is workable. On the
phone (release, daily driver, not debuggable) a failure leaves almost nothing behind, and nobody has
written down how to read what it does leave.

What was checked for this plan, and how:

| Fact | Evidence |
|---|---|
| `logD`/`logW` really disappear from release, message text included | The strings `AuthState: SignedIn uid=` and `pushSongMetadata: ` are absent from the dex of the 2026-12-20 minified APK; `sync() failed` is present |
| The caller prefix is useless in release | R8 merges `logE` into `kotlin.jvm.internal.Intrinsics` and renames `SyncOrchestrator` to `ob5`. Apart from the Firestore models, only ten app classes keep their names, so `callerInfo()` returns `unknown` or an unrelated kept class. Read from mapping and dex, not yet seen on a device |
| Release stack traces are recoverable | `-keepattributes SourceFile,LineNumberTable` has been active since `7d8d434`; `retrace` turned `ob5.d(SourceFile:40)` into `SyncOrchestrator.sync(SyncOrchestrator.kt:129)` |
| The mapping is not lost, only awkward | `release.yml` attaches no `mapping.txt`, but AGP documents that it embeds it in the AAB, which is attached. The 13.5 MB AAB size fits that; no AAB was opened |
| A trace does not say which mapping it needs | `-renamesourcefileattribute SourceFile` (`proguard-rules.pro:21`) overrides R8's default `r8-map-id-<id>` |
| Playback errors are only seen while the UI is alive | `onPlayerError` is handled in `PlayerRepositoryImpl`, which exists only with the Activity. `PlaybackService` has no error listener, so widget, car and pocket failures reach nothing of ours. Media3 prints its own `Playback error` to logcat |
| Android Auto failures are silent to us | Seven `serviceScope.future { }` blocks in `PlaybackLibrarySessionCallback` turn an exception into a failed future. Media3 logs `Library operation failed` to logcat and the car shows an empty list |
| A cancelled scan is reported as a failure | `SyncWorkRunner.kt:61` catches `Exception`, so a worker stopped during its scan logs `scan failed`. The same fault in `SyncOrchestrator` was fixed in `d9b50aa` |
| An unreadable document is invisible | The live sync (`Firestore*Cloud` and `Server*Sync`) logs nothing when it drops one. History, playlists and aliases queue a retry. Song states do not: `ServerSongStateSync` skips the document and moves its progress past it. Only the one-time import of old data logs, at `SyncRepositoryImpl.kt:208`, with a `logW` that release strips |
| Playlist names reach the release log | `ServerPlaylistSync.kt:99` puts them in an exception message, which `logE("sync() failed", e)` prints |
| The Firebase SDKs print the uid themselves | Bytecode of `FirebaseAuth` (`Log.d`, `about user ( <uid> )`) and Firestore's `SyncEngine` (`Write failed at users/<uid>/...`); both strings are in our minified dex |

## Scope

**Included:** a logging policy, readable release crashes, an on-device diagnostic log with export,
debug-build tooling, and `docs/debugging.md`.

**Excluded:** performance tracing (#125), analytics, remote log upload, Firebase Performance, a
logging library, a screenshot harness, lint as a gate (#177), and changing how sync handles an unreadable
song state (this plan only makes it visible).

## Approach

### 1. Logging policy

The Android tag stays `SyncPlayer`, so `adb logcat -s SyncPlayer` keeps working.

| Call | Use it for | Debug logcat | Release logcat | Diagnostic file |
|---|---|---|---|---|
| `logD` | Developer trace. May mention library content | yes | stripped by R8 | no |
| `logI` *(new)* | One line per milestone: a sync run, a pause and its reason, a process exit | yes | yes | yes |
| `logW` | Something was wrong and the app carried on degraded | yes | **yes (change)** | yes |
| `logE` | An operation the user or a schedule asked for failed. Pass the throwable | yes | yes | yes |

**Why promote `logW`.** Its call sites include exactly what a release needs to report: the
reconciler's guard tripping and documents being skipped. There are only four, so auditing them is cheap.

**Subsystem label.** `logI`/`logW`/`logE` take a required `LogTag`: `SYNC`, `AUTH`, `PLAYBACK`,
`SESSION`, `WIDGET`, `LIBRARY`, `IMAGES`, `M3U`, `APP`. The stack-walking caller prefix stays in debug
and is dropped in release. The alternative, keep rules for every call site, grows the APK to
preserve names that `retrace` recovers anyway.

**Never log, in any build:** ID tokens, email, display name, the full uid.
**Only in `logD`:** song titles, artist and playlist names, file paths, Firestore payloads. In
`I`/`W`/`E` text use the song id, the fingerprint or a count. This covers the messages of exceptions we
throw ourselves, because `logE` prints them and `redact()` cannot recognise a name.

As a second line of defence, `Logger.kt` gets a pure `redact()` applied to every message and to the
throwable text written to the file: `users/<segment>` becomes `users/***`, and email addresses are
masked. It cannot cover what the Firebase SDKs print, which is why **the diagnostic file is written
by our own logger and is never a dump of logcat**.

**Caught exceptions**

1. In a `suspend` context, `catch (e: CancellationException) { throw e }` comes first.
   `NowPlayingWidgetUpdater.kt:70` is the reference.
2. Every other catch logs, or carries a comment saying why silence is right (the user dismissing the
   sign-in sheet is one).
3. Log once, where the failure is handled. Do not log and rethrow.
4. Repeating failures log on change, not per item. An offline pass over the artist list can write one
   `logE` per uncached artist, which would flush the file.
5. `runCatching` is not used around suspending calls, because it swallows cancellation.

### 2. Release failure visibility

**De-obfuscation.** Attach `mapping-<tag>.txt.gz` to each GitHub release (96.5 MB raw, 7.3 MB
gzipped) and remove `-renamesourcefileattribute SourceFile`. Each obfuscated frame then carries the
map id, which also appears in the mapping header and the dex, so a trace can be matched to its
mapping with certainty. The AAB copy stays as the fallback for releases already out.

**Crash capture, compared**

| | Do nothing | `ApplicationExitInfo` | Local log and crash handler | Crashlytics |
|---|---|---|---|---|
| Java crash stack | By cable, from the system's DropBox (3 days by default in AOSP) | Reason only, no stack | Yes | Yes |
| ANR | By cable | Yes, with trace | Via exit info | Yes |
| Killed for memory, force-stopped, frozen | By cable | **Yes** | Via exit info | Mostly no |
| Sync or playback failure that did not crash | No | No | **Yes** | Only if recorded: last 8 non-fatals per session, sent at next launch |
| Tells you unprompted | No | No | No | **Yes, by email** |
| Data leaves the phone | No | No | Only when exported | Stack traces, device model and installation ids go to Google, kept 90 days |
| Cost | None | Platform API | Around 200 lines (estimate), 1 MB of storage | SDK, Gradle plugin and mapping upload; APK growth unmeasured |

**Recommendation: the local log, with `ApplicationExitInfo` folded into it.** Most of what goes
wrong here is not a crash: a sync that skipped documents, music that stopped in a pocket, an empty
list in the car. Crashlytics would miss those by default, while its main strength, reaching users
you cannot talk to, matters little with one user and one cable. The privacy difference is real but
small, because Google already holds the account and listening history through Firestore. Crashlytics'
one real advantage is that it alerts you.

**Decided 2026-12-23: no Crashlytics for now** (#178 still assumes it). The app is not expected to go
to the Play Store, and with one user the local log is enough. Adding it later costs about the same.
**Revisit if someone else starts using the app**, since their phone cannot be plugged in.

**What the log must answer after the fact**

| Question | Line that answers it |
|---|---|
| Did sync run last night, and what happened? | One `SYNC` line per run: trigger, attempt, outcome, duration, pulled and pushed counts, unreadable documents, Firestore error code. Outcomes keep apart "too soon", "another sync is running" and "account changed", which today read as `SKIPPED_TOO_SOON` or a failure |
| Did it fail or was it stopped? | A separate `SYNC` line with WorkManager's stop reason. A Firestore write waits for the server and has no timeout here, so a stalled network ends as a stopped worker, not an exception |
| Why did the music stop? | `PLAYBACK`: each `playWhenReady` change with its reason (focus loss, headphones unplugged, remote), suppression changes, and errors with `errorCodeName` and media id |
| Did the process die? | `APP`: one line per past exit with reason and importance, written at next start |
| Why was the car's list empty? | `SESSION`: operation name and exception |

Example: `2026-12-22 08:14:03.112 I SYNC after_playback attempt=0 SUCCESS 4213ms pulled=12/3/0/1 pushed=5/3/0/1 unreadable=0`

Counts are history, song states, aliases, playlists: the order in which `ServerHistorySync` syncs them.

### 3. Debug tooling

| Tool | Decision | Why |
|---|---|---|
| StrictMode | **Add**, log only | Free. Thread policy: detect all. VM policy: closeables, registrations, activity leaks, unsafe intents, incorrect context, cleartext. Not VM `detectAll()`: untagged-socket reports would come from every Firestore and Coil connection. No death penalty, because the instrumented suite runs on debug |
| Media3 `EventLogger` | **Add**, debug only | Already on the classpath; one line. Best view of player behaviour there is |
| WorkManager log level `DEBUG` | **Add**, debug only | One line in the existing `Configuration` |
| Compose stack traces, `ComposeStackTraceMode.Auto` | **Add**, both builds | One line; names the composable in a composition crash. Documented as free until a crash on minified builds. Our `mapping.txt` already holds its 4,473 entries |
| LeakCanary | **Not permanently** | Stable is 2.14, from April 2024, and 3.0 is still alpha. One Activity, and StrictMode covers Activity and registration leaks. The one real leak so far (#134) was a repository's scope and controller, which it does not watch by default. `debugging.md` documents adding it on a throwaway branch |
| Timber | **No** | Would replace a 57-line helper without solving anything in the table above |
| Firestore SDK logging | **On demand** | Very noisy and prints document contents |
| Runtime switch for verbose logs in release | **No** | Stripping `logD` is what guarantees its content cannot leak |

### 4. `docs/debugging.md` (outline)

1. **Which build, which device.** Phone: signed release only, read-only `adb`. Tablet: debug, or a
   local `assembleRelease`, which falls back to debug signing and so installs over the debug build
   without losing data. Always confirm the installed build first
   (`adb shell dumpsys package com.jpishimwe.syncplayer`: version, `DEBUGGABLE` flag).
2. **Triage table**: symptom, first place to look, likely causes.
3. **Reproduce**: smallest steps on the tablet; if it only happens in release, use the local release
   build, since the difference is then R8 or timing.
4. **Capture**, by subsystem:

   | Subsystem | Capture | Trap |
   |---|---|---|
   | Any crash or exit | Exported log; `dumpsys dropbox --print data_app_crash`; `dumpsys activity exit-info <pkg>`; `logcat -b crash -d` | DropBox and logcat hold other apps' data: filter before saving |
   | Sync worker | `dumpsys jobscheduler`; `am broadcast -a androidx.work.diagnostics.REQUEST_DIAGNOSTICS -p <pkg>`; `cmd jobscheduler run -f -n androidx.work.systemjobscheduler <pkg> <job id>` | WorkManager delays a periodic run forced before its window. Use "Sync now" to test the path. The diagnostics broadcast is documented for debug builds only |
   | Widget | `logcat -b events -d`, looking for `am_crash` and `am_proc_bad`; `dumpsys activity broadcasts` | A silent tap usually means the system refuses to start the process, and opening the app clears it |
   | MediaSession | `dumpsys media_session`, confirming SyncPlayer owns the active session | Samsung Music often owns it. The controller answers from a masking timeline for about 300 ms |
   | Android Auto | Desktop Head Unit with `adb forward tcp:5277 tcp:5277`; tags `SyncPlayer`, `MediaSessionStub`, `AudioFocus` ([[android-auto-fixes-plan]]) | Phone-only playback does not reproduce car focus bugs |

5. **De-obfuscate**: `scripts/retrace.sh <tag or local> trace.txt`. For older releases, extract
   `BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map` from the AAB. Use `mapping.txt`,
   not `mapping.prt`, which is written before the Compose entries are added. Android Studio's Logcat
   retraces by itself with AGP 9; expect that for local builds, not for one installed from GitHub.
6. **Verify the fix**: a unit test that fails first; the tablet debug build; a local release build if
   the change touches reflection, keep rules, workers or the widget; then the phone, after a release.
7. **Reporting**: the repository and its issues are public, and an export can hold file paths. Never attach
   a raw export. Paste only the lines that matter, with paths and names removed.

## Tasks

Each phase ships alone, in order. Phase 5 can move to any point after Phase 1, whose script and doc the
others use. All phases end with `/gates`. **No existing log call is deleted**; levels and wording change
where listed, and approving this plan approves that ([[process]] asks for it).

### Phase 1 - Readable release crashes (S)

**Built 2027-01-01, except the `release.yml` item**, which the maintainer adds by hand: the lines are in
`docs/gates/206-release-mapping.md`. Until then releases carry no mapping. Two differences from the text
below: the marker `pushSongMetadata: ` is not used, because release never runs that function and R8
drops it whatever `logD` does; and `retrace.sh` refuses a mapping whose id differs from the trace's.

- `app/proguard-rules.pro`: remove `-renamesourcefileattribute SourceFile` and its comment.
- `scripts/check-release-apk.sh` *(new)*, taking an APK and a mapping. Fails unless the dex map id
  equals the mapping's `pg_map_id`, `r8-map-id-` is present, the debug-only marker strings are absent,
  and a positive control (`sync() failed`) is present. Markers: `AuthState: SignedIn uid=` and
  `syncNow(force=false) skipped`. Not `pushSongMetadata: `: only `LegacySyncProtocol` still reaches it,
  the app never creates that class, and R8 should remove it whether or not logs are stripped. The script
  also checks that each marker still exists in source, so a renamed message cannot make the check pass
  while verifying nothing. A marker must come from code the app runs, which the script cannot check.
- `.github/workflows/release.yml`: after the keep-rule step, run the script, gzip the mapping, attach it.
- `.github/workflows/ci-shared.yml`: run the script after the R8 gate. No extra build. Add `util/`, `service/`,
  `SyncPlayerApplication.kt` and the script itself to the `RISKY` paths; otherwise a PR for phase 4 or 5 can
  skip the check until it is on `main`.
- `scripts/retrace.sh` *(new)*: fetch and cache a tag's mapping with `gh release download`, or use the local one.
- `docs/debugging.md` *(new)*, linked from `CLAUDE.md` and [[Home]]. Correct the stale
  "keep-attributes is commented out" claims in [[daily-driver-roadmap]] (G2 and S1).

**Verify offline:** `assembleRelease`, then the script passes; breaking each condition makes it fail;
`retrace.sh local` resolves a hand-written frame. **Only the next release proves** the asset is attached.

### Phase 2 - Policy and silent catches (M)

**Built 2027-01-02.** Line numbers below are from `7811235`. Differences from the text: a playlist file that cannot be
read or written now logs too, the unreadable-document line holds no exception class, `LibraryViewModel` writes one line per artist pass, and `SortOrder` moved to its own file
to keep `LibraryViewModel` under the line cap. The sign-in catches moved to `ui/settings/SignIn.kt`, where they have tests. The tablet check is in
`docs/gates/206-logging-policy.md`.

- `util/Logger.kt`: `logI`, `LogTag`, `redact()`, release `logW`, caller prefix in debug only.
- Existing call sites:

  | Site | Change |
  |---|---|
  | `SyncRepositoryImpl.kt:208` | One `logW` per collection: count, first document id, exception class. Today it is one per document, with the uid in the path |
  | `ArtistImageService.kt:39` | `logD`: no picture is an answer, not a fault |
  | `ArtistImageRepositoryImpl.kt:46` | `logD`, plus one `logW` without the name when the failure type changes. Today release prints the artist name |
  | `NowPlayingWidgetHelpers.kt:92` | `logW` without a stack; a track with no cover is not an error |
  | `AuthRepositoryImpl.kt:45` | Drop the email |
  | `AuthRepositoryImpl.kt:45,70`, `SyncOrchestrator.kt:127`, `ServerHistorySync.kt:60`, `LegacySyncProtocol.kt:22` | Shorten the uid to its last four characters |
  | Remaining `logW`/`logE` | Add a `LogTag`; text already complies |

- Unreadable documents in the live sync: one `logW` per collection and run, with the count and the first
  document id, in `ServerHistorySync`, `ServerSongStateSync`, `ServerAliasStateSync` and `ServerPlaylistSync`.
  A write refused because the stored document is unreadable counts too. Alias and playlist ids hold a hash or
  a generated id, not a name.
- `ServerPlaylistSync.kt:99`: the exception message carries a count. The names still have to reach the
  on-screen sync error, so they travel in a field of their own exception type.

- Silent catches that gain a log: `LibraryViewModel.kt:230,294`, `PlaylistViewModel.kt:224,269,286`,
  `MetadataViewModel.kt:81`, `SettingsViewModel.kt:52`, `SettingsScreen.kt:66`, `NowPlayingSkin.kt:238`.
- Cancellation rethrown first: `SyncWorkRunner.kt:61`, `LibraryViewModel.kt:230`, `SettingsViewModel.kt:52`,
  `WidgetActionCallbacks.kt:60`, `NowPlayingSkin.kt:238`. `SyncOrchestrator` already does this and restores
  its status.
- `SettingsScreen.kt`: also catch `GoogleIdTokenParsingException`. It is not a
  `GetCredentialException`, so today it would crash the app.
- `docs/style-guide.md`: its repository example catches `Exception` in a `suspend` function. Fix it
  and add the five rules. Update [[logger-design]].

**Tests:** `LoggerTest` (redaction, formatting, which level goes where for a given build flag);
`SyncOrchestratorTest` (a cancelled sync that had synced before goes back to `Success`; `SyncChangeDuringSyncTest`
already covers `Idle`);
`SyncWorkRunnerTest` (a cancelled scan propagates); one summary for many bad documents, in each of the four
live sync classes; the oversized-playlist error shows the names and does not log them.
**Verify:** `check-release-apk.sh` on a local release. On the tablet, tap "Sync now" twice quickly:
no false failure in the header.

### Phase 3 - Subsystem events (M)

**Built 2027-01-02, the playback half**: the two worker handlers, `PlaybackEventLogger` and the session callback.
**Left: the sync half**, which is every item below that names a `Sync…` class, and it waits for the maintainer.
Differences from the text:

- `PlaybackEventLogger` also writes a line for the end of the queue and for a stop. Neither changes `playWhenReady`,
  so the music would stop with no line. A start after them, or after an error, is `play again`, for the same reason.
- Once the music has stopped, only an error or a new start is written. Media3 also reports unplugged headphones or a
  call after a pause or the end of the queue, and that line would hide why the music stopped.
- It prints a media id only if that is a number. Another app can send any text, and a browse id holds an artist or
  album name.
- "User request" is every `play()` or `pause()` call: the app, the widget, a headset and the car look the same.
- A refused foreground service is one line per play, because Media3 tries again at each notification update. Media3
  drops the refusal when no listener is set, so setting one replaces nothing.
- The session helper also logs an `Error`, which is what a class removed by R8 throws. It prints the callback's name
  and no ids. An exception's own message can still hold part of an id that another app sent.
- `service/` and `SyncPlayerApplication.kt` are not in the `RISKY` paths of `ci-shared.yml` yet, see phase 1.

The device checks are in `docs/gates/206-playback-events.md`.

- `SyncReport` *(new)*: the counts of one run. `SyncProtocol.sync()` returns nothing today. `SyncOrchestrator`
  creates the report and passes it in, and `ServerHistorySync`, `ServerSongStateSync`, `ServerAliasStateSync`
  and `ServerPlaylistSync` each fill in their part. A return value would be lost when a run fails, and a
  failed run must still report what it had done.
- `SyncWorkSpec`: a `trigger` field (`periodic`, `now`, `resume`, `after_playback`), set in `SyncSchedulerImpl`
  and carried through the worker's input data. Work queued by an older version has no trigger: log `unknown`.
- `SyncOutcome`: separate values for "another sync is running" and "account changed". Keep the first a success
  for WorkManager and the second retried, as today; only the log line changes.
- `SyncOrchestrator` and `SyncWorkRunner`: write the per-run summary line.
  `SyncWorker`: log the stop reason, then rethrow.
- `HygieneSync` and `LegacySyncProtocol` are not touched: they only serve the old protocol.
- `SyncPlayerApplication`: `setWorkerInitializationExceptionHandler` and
  `setWorkerExecutionExceptionHandler`. Without them WorkManager absorbs a worker that throws or
  cannot be constructed, which is the shape an R8 mistake would take.
- `service/PlaybackEventLogger.kt` *(new)*: a `Player.Listener` attached in `PlaybackService.onCreate`,
  like `ShuffleReshuffler`, plus Media3's `onForegroundServiceStartNotAllowedException`. A separate
  class so that it can be tested, and because `PlaybackService.kt` (266 lines) is close to the line cap. `PlayerRepositoryImpl` keeps owning
  the on-screen error and is not touched.
- `PlaybackLibrarySessionCallback`: one private helper around the seven `serviceScope.future` blocks
  that logs and rethrows. Cancellation, which is how the service shuts down, is rethrown without a log.
  This is the exception to rule 3, because Media3 is the handler and only logs to logcat.

**Tests:** `PlaybackEventLoggerTest`, summary formatting, a partial report after a failed run, the trigger's
round trip through the input data, a throwing browse tree is logged and still
fails the future. **Device only:** real focus-loss reasons, stop reasons, and the car path on the
Desktop Head Unit.

### Phase 4 - Diagnostic log, crash capture, export (M)

- `util/DiagnosticLog.kt` *(new)*: `I`/`W`/`E` to `noBackupFilesDir/diagnostics/`, two files of 512 KB,
  one writer thread. Every line is flushed as it is written, or the lines before a kill, the ones that matter
  most, are lost. That directory is never part of Auto Backup, whatever the backup rules say
  (#180 turned backup off altogether). The full stack is written with `stackTraceToString()`: Android's own
  formatter returns nothing when an `UnknownHostException` is in the cause chain, which is what being offline produces.
- `util/CrashRecorder.kt` *(new)*: writes the crash with version and build type, waits briefly for the
  writer, then **always calls the previous handler** so the system still records it. Installed in
  `attachBaseContext`, so it covers Firebase start-up and the Hilt graph.
- `util/ExitReasons.kt` *(new)*: at start, off the main thread, logs exits newer than the last one
  seen, and the main-thread part of an ANR trace.
- `SyncPlayerApplication`: wiring, and `ComposeStackTraceMode.Auto`.
- Export through `CreateDocument`, as M3U export already does, so no `FileProvider` or new permission.
  One plain row in Settings, with its string in resources.

**Tests (JVM, temp folder):** rotation, ordering, redaction in the file, crash handler chaining, no
deadlock when the writer thread itself crashes. `SettingsViewModelTest` and `SettingsScreenContentTest`
for the row.

**Device only, on the tablet with a local release build:**

1. `adb shell am crash com.jpishimwe.syncplayer`, reopen, export: crash and exit reason both present.
2. Play a track whose file was deleted after the scan: the error line names the code, and
   `retrace.sh local` makes its stack readable. This is the end-to-end R8 check.
3. Force-stop, reopen: exit logged as user-requested.
4. Search the export for the account's email and uid: no hits.

### Phase 5 - Debug tooling (S)

- `SyncPlayerApplication`: StrictMode and WorkManager `DEBUG`, both behind `BuildConfig.DEBUG`.
- `PlaybackService.onCreate`: `EventLogger`, behind `BuildConfig.DEBUG`.
- Run once through browse, play, sync and widget on the tablet. File real findings as issues; record
  accepted noise in [[debugging]]. Do not fix them in this phase.

**Verify:** `check-release-apk.sh` gains `EventLogger` as an absent marker. **Device only:** the triage pass.

## Dependencies

**The plan adds none.** Versions checked 2026-12-22 for what was considered and left out. Check them
again before adopting either.

| Library | Version | Compatibility |
|---|---|---|
| `com.google.firebase:firebase-crashlytics` | 21.1.1, through the BOM 35.3.0 already in the catalog | An R8 crash on AGP 9 (firebase-android-sdk #7367) was resolved by 20.0.1 |
| `com.google.firebase.crashlytics` plugin | 3.0.8 | Needs AGP 8.1+, Gradle 8.0+, google-services 4.4.1+; the project has 9.3.2, 9.5.0 and 4.6.0. **No official statement covers AGP 9.3**, so a branch build is the proof |
| `com.squareup.leakcanary:leakcanary-android` | 2.14 | No plugin, so no AGP coupling. Its own screen is cut off on Android 15+; the logcat report works |

APIs used by phases 3 to 5 were confirmed in the cached artifacts: WorkManager 2.12.0, Media3 1.11.0,
Compose runtime 1.13.1.

## Open questions

Nothing open blocks a phase. Decided on 2026-12-23:

- **Q1, may crash data go to Google?** No, see Release failure visibility.
- **Q2, where does "Export diagnostics" live?** One plain row in Settings, which #155 absorbs later.
- **Q3, how much library content may the on-device log hold?** Ids only in our own text. Exception
  messages are kept as they are, so a file path can appear: it often explains a playback error, and
  nothing leaves the phone unless exported. Messages of exceptions we throw ourselves follow our own text
  rule. If Crashlytics is ever added, strip messages from what is
  sent.
- **Q4, should debug builds get their own `applicationId` (`.debug`)?** Not for now. Release on the
  phone and development on the tablet already covers most of the risk, and it would need a second
  Android app in the Firebase console and a refreshed `GOOGLE_SERVICES_JSON` secret. Revisit if both
  builds are needed on one device. This plan works either way.

## Risks

- **Promoting `logW` exposes a message nobody audited.** Four sites today; `redact()` is the backstop.
- **The crash handler breaks crash reporting.** It must never throw and must always chain. Tested, and checked on a device.
- **The file fills with noise.** Log-on-change plus rotation. Expected volume is tens of KB a day, an estimate to check after a week.
- **Phases 2 and 3 edit the new sync code**, the riskiest layer. They add logs and counts only; what is sent, fetched or retried does not change. Phase 3 needs its own review for that.
- **Collisions with work in progress.** #155 overlaps at the Settings row.
- **The repository is public.** The attached mappings are harmless, since the source is public too. An exported log is not: see Reporting.

## Verification

- [ ] `/gates` green after each phase
- [ ] `check-release-apk.sh` passes locally (done 2027-01-01) and in `release.yml`
- [ ] The next release carries its mapping, and `retrace.sh <tag>` works from a clean checkout
- [ ] The four Phase 4 device checks pass on the tablet
- [ ] After a week on the phone, one export answers: did every sync run, why did playback stop each time, did the process die
- [ ] [[logger-design]] updated, #178 closed or amended
