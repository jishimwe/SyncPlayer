---
type: plan
feature: sleep-timer
status: planned
tags:
  - type/plan
  - status/planned
  - feature/sleep-timer
---

# C1 (#95) — sleep timer

Part of [[daily-driver-roadmap]], Phase C, item C1. The first entry in #95's "suggested order".
Planned against `origin/main` at `427a498` (2026-09-28); the working checkout is `refactor/list-row`.

## Context

A sleep timer is the most-used feature in a bedtime music app, and SyncPlayer has none. #95's grep
(`sleep`, `SleepTimer`) still returns zero matches across `app/src/main` on `origin/main`, and
`git log origin/main -i --grep=sleep` finds five commits, all unrelated (#108, #122, #123 and the
2026-09-03 audit record, which only mention the word). There is no prior branch, issue or design to reconcile with. No GitHub issue
exists for the timer on its own either; #95 says to split each feature out as it is picked up.

The roadmap's C1 note is the design constraint: **the timer needs a home that outlives the
Activity; `PlaybackService` is the natural owner.** #131 is the precedent. Play counting lived in
`PlayerRepositoryImpl`'s tick, which is driven by a `MediaController` that exists only while the
activity-scoped `PlayerViewModel` does. Swipe the Activity away and the counting stopped. A sleep
timer built the same way fails in the worst possible way: you set it, lock the phone, the system
reclaims the Activity, and the music plays all night. #131 moved counting to
`service/PlayCountTracker.kt`, a plain `@Inject` class the service attaches to its own `ExoPlayer`
in `onCreate()` and detaches in `onDestroy()`. The timer follows the same pattern.

What the code looks like today (`origin/main`):

- `service/PlaybackService.kt` has **339 lines**, over the 300-line cap and not on CLAUDE.md's
  exception list. It builds the `ExoPlayer` and the `MediaLibrarySession`, and it holds the call
  listener, the widget mirror (`widgetListener`, `WidgetSnapshot`, the conflated `widgetUpdates`
  channel, `persistPlaybackPosition()`), the #94 sync listener, and `playCountTracker.attach(...)`.
  **The timer must not grow this file**, so the first layer is an extraction.
- `service/PlaybackLibrarySessionCallback.kt` (252 lines) owns `onCustomCommand`. Its KDoc says
  "nothing else sends custom commands to this session". Only the widget's three transports
  (`WidgetPlaybackCommands`) use it.
- `data/PlayerRepositoryImpl.kt` (743 lines, an accepted exception) wraps the app's
  `MediaController`. `PlayerViewModel` (226 lines) reads `playerRepository.playbackState`.
- **Nothing live writes `Player.volume`.** `service/AudioFocusHandler.kt` has fade code, but no
  class uses it. ExoPlayer manages focus itself (`setAudioAttributes(..., true)`), and its focus
  ducking is a separate multiplier from the user volume `setVolume` sets. A fade-out therefore owns
  `player.volume` outright. Do not revive `AudioFocusHandler` for this.
- The service builds `ExoPlayer` without `setWakeMode(...)`, though the manifest has `WAKE_LOCK`.
  That matters for a timer that must fire with the screen off. See *Risks*.
- **Now Playing has no overflow menu.** Its only chrome is two `NowPlayingCornerBlock`s: collapse
  at the top start and queue at the top end (`NowPlayingScreenContent.kt`, 272 lines). The one line
  of text that states playback state is `NowPlayingStateLabel` (`NowPlayingComponents.kt`).
  Every entry point for the timer is therefore a **new visible surface**.

## Scope

**Included**

- A service-scoped `SleepTimer` that pauses playback at a deadline or at the end of the current
  track. It survives the Activity, and every playback path is covered: the app, the widget,
  Bluetooth, Android Auto.
- The state flow from that timer to `PlayerViewModel`, then to Now Playing.
- One in-app entry point, plus a remaining-time indicator. Both come out of the
  canvas → decide → spike → COMPARE loop. **This plan does not choose a visual.**
- The `PlaybackService` extraction that makes room for the timer.
- Unit tests on virtual time, a `…Content` composable for the picker, and string resources.

**Excluded, unless an open question below pulls them in**

- A notification custom action, a widget control, Android Auto exposure (Q7).
- Persisting a running timer across process death (Q6).
- A Settings entry. Settings is parked as #155 and is an open design question in its own right.
  A "default duration" preference would live there, if ever.
- Any streaming concern. SyncPlayer is a local player; the timer only pauses the local `ExoPlayer`.

## Approach

### Where it lives (Q1 decides; recommendation shown)

**Recommended: an in-process `@Singleton` that the service attaches to its player, the way
`PlayCountTracker` is attached.**

```
PlaybackService.onCreate ──attach(player, serviceScope)──▶ SleepTimer (@Singleton)
PlaybackService.onDestroy ─detach()────────────────────▶     │  state: StateFlow<SleepTimerState>
                                                             │  start(...) / cancel()
PlayerViewModel ──inject SleepTimerRepository (interface)──▶─┘
```

- The service owns the player, and the timer holds a reference to it only between `attach` and
  `detach`. The countdown runs on the service's `serviceScope` (Main, the player's application
  thread), so every `Player` call is on the right thread. Nothing about it depends on an Activity.
- The UI and the service share one process. That is already true of `PlayerRepository` and
  `PlayCountTracker`, so the ViewModel can read the same `StateFlow` directly, without IPC. It sees
  the timer through a small `data/SleepTimerRepository` interface, bound to the singleton in
  `AppModule`. The ViewModel tests then use a fake, and `PlayerRepositoryImpl` (743 lines) is not
  touched.
- `start()` while detached (no service, so nothing is playing) is refused and returns `false`. The
  UI only offers the timer when there is a current song, so this path is a guard, not a flow.
- `detach()` cancels any running timer and restores the volume. When the service dies, the timer
  dies with it, and so does the playback it was meant to stop.
- **G4 hazard check:** this adds an injector of `SleepTimerRepository`, not a second injector of
  `PlayerRepository`. The singleton binding keeps it to one timer per process.

**Alternative, B:** a custom `SessionCommand` (`SET_SLEEP_TIMER` / `CANCEL_SLEEP_TIMER`) sent
through the app's `MediaController`, with state published back as session extras
(`MediaSession.setSessionExtras` → `MediaController.Listener.onExtrasChanged`). This is the
Media3-native shape, and any controller (notification, Auto, the widget) could drive it. It costs
command plumbing through `PlayerRepositoryImpl`, the file that is already the largest exception in
the codebase, plus a Bundle schema and asynchronous state. **Recommendation: A now.** If Q7 adds a
notification or Auto control, add a thin session command then, whose handler calls the same
singleton. A does not rule B out.

### State model

```kotlin
sealed interface SleepTimerState {
    data object Off : SleepTimerState
    /** Counting down to [deadlineElapsedMs] on the elapsed-realtime clock. */
    data class Counting(val deadlineElapsedMs: Long, val totalMs: Long) : SleepTimerState
    /** Will pause when the current item ends. */
    data object EndOfTrack : SleepTimerState
}
```

Q2/Q3 may add a variant (for example `FinishingTrack` after the deadline passes). The shape stays
sealed either way.

**The deadline is absolute, not a tick counter.** The timer stores `deadline = now + duration`,
read from an injected `ElapsedClock` (`SystemClock.elapsedRealtime()` in production, the test
scheduler's `currentTime` in tests). It re-checks `now >= deadline` whenever it wakes. A tick loop
that counts delays drifts, and it stalls when `Handler` uptime stops in deep sleep. An absolute
deadline cannot drift. At worst it fires late, and see *Risks* for that.

**Remaining time reaches the UI as the deadline, not as a per-second stream from the service.**
`PlayerViewModel` exposes a separate
`sleepTimer: StateFlow<SleepTimerUiState>`, deliberately kept out of `PlayerUiState` so the timer
cannot recompose the deck. It maps `Counting` to a remaining value with a 1 Hz ticker that runs
only while the state is `Counting` and the flow has subscribers (`WhileSubscribed(5000)`, matching
`uiState`). The UI needs whole minutes or seconds, not the service's precision.

### Behaviour

What is settled by construction:

| Event | Behaviour |
|---|---|
| Deadline reached, playing | Pause (or fade, then pause; Q3). **Pause, not stop**: the queue, the notification and the resume position stay, so a morning Play continues from where sleep cut in. `persistPlaybackPosition()` already runs on `onIsPlayingChanged`, so the resume point is saved for free. State → `Off`. |
| Deadline reached, already paused | Nothing to pause. State → `Off`. |
| Queue ends (`STATE_ENDED`) before the deadline | The timer is moot. Cancel → `Off`. |
| User cancels mid-fade | Restore the pre-fade volume immediately. |
| Any exit from a fade (fired, cancelled, detached) | **Restore `player.volume`**. Otherwise the next Play is silent. This is the single most likely bug in the feature, and it gets its own tests. |
| Service destroyed (`onDestroy`) | `detach()` → cancel, restore volume, → `Off`. |
| Process death | The timer is gone, and so is the playback. Q6 decides whether anything re-arms. |
| New timer while one runs | Replaces it. There is only ever one. |

What is a product decision, so it goes under *Open questions*: the presets (Q2), fade-out and
"finish the track" at expiry (Q3), pause during a countdown (Q4), skip during end-of-track (Q5),
persistence (Q6), and where the controls and indicator go (Q7, Q8).

**End-of-track mechanism:** `ExoPlayer.pauseAtEndOfMediaItems = true` pauses *before* the
transition. The next Play then starts the next track at 0:00, and no audio from it leaks.
Pausing in `onMediaItemTransition` instead would let the next track start first. The flag is global
to the player, so the timer sets it on `EndOfTrack` and clears it on fire, on cancel and in
`detach()`. It has to be cleared on every path; a flag left set pauses after every song forever.
Note the interaction with **repeat-one**: the flag pauses at the end of each loop, which is the
correct reading of "end of this track".

### The `PlaybackService` extraction

The service is at 339 lines, and the timer adds an `@Inject`, one `attach` and one `detach`. The
extraction happens first, in its own commit, as a behaviour-preserving refactor:

- **Move the widget mirror out** into `service/PlaybackWidgetMirror.kt`. That is `widgetListener`,
  `WidgetSnapshot`, the conflated `widgetUpdates` channel and its single consumer loop,
  `updateWidget()` and `persistPlaybackPosition()`, about 130 lines with their comments. It is the
  largest cohesive block, it closes over only `player`, `serviceScope`, `savedSessionWriter` and a
  `Context`, and it already has an attach-shaped lifecycle: add the listener and start the consumer
  in `onCreate`. It gets the same `attach(player, scope)` / `detach()` shape as `PlayCountTracker`.
  The comments that record the #133 ordering fix and W2 must move with the code, verbatim.
- The service lands at about 210 lines plus the timer's lines. That leaves headroom for Phase C's
  later service work (playback speed, the equalizer's audio-session binding).
- The alternative seam is the call-interruption block (about 60 lines). It is smaller and does not
  get the file far enough under the cap to be worth a commit of its own.

This refactor touches the #133 fix (widget update ordering). Before it lands: build, install, and
check that the widget still follows eight rapid skips, as in the #133 verification recorded in
[[status]].

## Tasks (build order)

Each layer ends with `.\gradlew.bat assembleDebug`. Per the working agreement, say what each layer
does and why before starting it.

**0. Housekeeping (user action).** File "C1: sleep timer" as its own issue, split out of #95 as
#95 asks, and reference it in the commits. Resolve Q1–Q8 one at a time before Layer 5.

**1. Refactor: extract `PlaybackWidgetMirror`.** Behaviour-preserving.
- New: `service/PlaybackWidgetMirror.kt`.
- Modified: `service/PlaybackService.kt` (shrinks).
- All four gates, plus the widget device check above. Separate commit:
  `refactor(playback): lift the widget mirror out of PlaybackService`.

**2. Model.**
- New: `model/SleepTimerState.kt` (sealed interface above) and `model/SleepTimerRequest.kt`
  (`Duration(ms)` / `EndOfTrack`, shaped by Q2).

**3. Service.**
- New: `service/SleepTimerPolicy.kt`. A pure `object` in the spirit of `PlayCountPolicy`, holding
  the deadline arithmetic and the fade curve: `volumeAt(remainingMs, fadeMs, baseVolume)`,
  clamped, and monotone. No Android types, so it tests trivially.
- New: `service/SleepTimer.kt`. The `@Singleton` with `attach`/`detach`/`start`/`cancel`/`state`,
  a `Player.Listener` for `STATE_ENDED` and item transitions, the countdown job, the fade job, and
  `pauseAtEndOfMediaItems` handling. Target ≤ 200 lines. If Q3 adds a fade and Q5 adds skip rules
  and it grows past that, split the fade into `SleepTimerFade.kt`.
- New: `service/ElapsedClock.kt`. A `fun interface` with a Hilt `@Provides` of
  `SystemClock::elapsedRealtime`.
- Modified: `service/PlaybackService.kt`. `@Inject lateinit var sleepTimer: SleepTimer`,
  `sleepTimer.attach(player, serviceScope)` beside `playCountTracker.attach`, and
  `sleepTimer.detach()` in `onDestroy` **before** `player.release()`.

**4. Repository and DI.**
- New: `data/SleepTimerRepository.kt`. The interface: `state`, `start(request): Boolean`,
  `cancel()`.
- Modified: `di/AppModule.kt`. `@Binds @Singleton` of `SleepTimer` → `SleepTimerRepository`,
  with a comment tying it to G4 (one instance per process).

**5. ViewModel.**
- Modified: `ui/player/PlayerViewModel.kt` (226 lines, stays under 300). It injects
  `SleepTimerRepository`, exposes `sleepTimer: StateFlow<SleepTimerUiState>`, and handles the new
  events.
- Modified: `ui/player/PlayerEvent.kt`. Adds `StartSleepTimer(request)` and `CancelSleepTimer`,
  plus `ExtendSleepTimer` only if Q2 wants it.
- New: `ui/player/SleepTimerUiState.kt`. The UI-side projection (`Off`, `Counting(remainingMs)`,
  `EndOfTrack`) and the 1 Hz mapping as a testable top-level function.
- Modified tests: `PlayerViewModelTest`, `PlayerViewModelReleaseTest` and
  `PlayerViewModelSavedStateTest` all construct the VM, so each gains the fake repository argument.

**6. UI, through the screen-refinement loop** ([[screen-refinement-prompt]], mandatory). This
covers the entry point and the indicator. **Nothing below is drawn yet, and this plan does not
pre-empt the canvas.**
1. **CAPTURE.** Screenshot Now Playing as it is on the S22 Ultra, populated and with an empty queue,
   and the queue sheet, plus the notification and the widget if Q7 keeps them in play. Density is
   3.5 px/dp, not 3.2. Run `wm density` first.
2. **PROTOTYPE.** Canvas at `.design/sleep-timer/` with 360×760dp artboards. It holds the chosen
   entry point(s) from Q7 in two or three directions, the picker open, a timer counting, end-of-track
   armed, and (if Q3 keeps a fade) the fading state. Read the shipping counterparts first:
   `QueueSheet` for a sheet, `SongOverflowMenu` for a menu, `NowPlayingCornerBlock` and
   `NowPlayingStateLabel` for the Now Playing chrome. 2A's standing decisions hold, among them
   "the accent appears nowhere on this screen".
3. **DECIDE.** One question at a time. Record the direction in
   `docs/features/screen-refinement/sleep-timer-ui-plan.md`, per the prompt.
4. **SPIKE.** Build it in its own worktree (copy `local.properties` and `google-services.json` in).
   - New: `ui/player/SleepTimerPicker.kt`, the stateful wrapper, and
     `ui/player/SleepTimerPickerContent.kt`, the pure, previewable, testable content. Their final
     names follow the chosen form (sheet, dialog or menu).
   - New: the indicator composable, wherever Q8 puts it.
   - Modified: `NowPlayingScreen.kt`, to collect `viewModel.sleepTimer` and pass it down, and
     `NowPlayingScreenContent.kt`, to wire the entry point. **It is at 272 lines**, so the picker's
     show/hide state and invocation go in a small `ui/player/NowPlayingSleepTimer.kt` host,
     not inline.
   - Modified: `res/values/strings.xml`. Every label, preset, content description and remaining-time
     format goes here as a string resource, `<plurals>` for "N minutes", the `np_`/`cd_` prefixes
     as the existing keys use them. No hardcoded strings.
5. **COMPARE**, on a **release build**. Judge any sheet motion there, not on debug. Put each
   screenshot beside its artboard.
6. **LAND OR DISCARD.**

**7. Design doc.** `docs/features/sleep-timer/sleep-timer-design.md` after landing. Update
[[daily-driver-roadmap]] C1, tick #95's first box, and record the change in [[status]].

## Verification

### Unit tests (JUnit 5, MockK, `runTest` + `StandardTestDispatcher`; the whole suite, since `--tests` does not filter)

The timer is tested on virtual time. `advanceTimeBy` drives the delays, and the injected
`ElapsedClock` reads `testScheduler.currentTime`, so both clocks move together. The mock `Player`
and the captured-listener pattern are copied from `PlayCountTrackerTest`.

- `SleepTimerPolicyTest`: deadline arithmetic, and the fade curve at its start, midpoint and end,
  clamped to [0, base] and monotone.
- `SleepTimerTest`:
  - Duration: no pause at `deadline - 1ms`, and exactly one `pause()` at the deadline. State then
    goes `Counting` → `Off`.
  - `start` while detached returns `false` and leaves the state `Off`.
  - Replacing a running timer: only the second deadline fires.
  - `cancel()` stops the pause from ever happening.
  - `STATE_ENDED` before the deadline → `Off`, with no pause call.
  - End-of-track sets `pauseAtEndOfMediaItems = true`, and **clears it** on fire, on cancel and on
    `detach()`. Three separate tests.
  - Fade, if Q3 keeps it: volume steps down across the window, then `pause()`, then **volume
    restored to the pre-fade value**. Cancel mid-fade restores it. `detach()` mid-fade restores it.
  - The pause/skip behaviour exactly as Q4 and Q5 decide it.
  - `detach()` → `Off`, and no job left in the scope.
- `SleepTimerUiStateTest`: the remaining-time projection, and the fact that the ticker does not run
  while the state is `Off`.
- `PlayerViewModelSleepTimerTest` (fake `SleepTimerRepository`): each event reaches the repository,
  and `sleepTimer` reflects repository state.

**Instrumented:** `SleepTimerPickerContentTest` (Compose). Every preset is reachable by its string,
and a selection emits the right `StartSleepTimer` request. The indicator's text reaches semantics,
so here, unlike most restyles, a test can see it.

### The four gates

```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

These run after Layer 1 and again at the end. CI is blocked on billing, so green is local only;
say so when reporting.

### Device acceptance (S22 Ultra, release build)

1. Set 1 minute (a debug-only preset or a shortened constant is acceptable for this step only).
   Swipe the app out of recents, lock the screen, wait. Playback pauses. **This is the #131 lesson
   verified.**
2. Same, started, then play from the **widget**. The timer still fires.
3. End-of-track: arm it mid-song. The song ends, and the next does not start. Play resumes on the
   next track at 0:00. Repeat-one pauses at the loop.
4. After a fired timer, including a faded one, press Play. **Full volume.**
5. Screen off for a 15-minute timer. It fires within a few seconds of the deadline (see *Risks*).
6. Samsung Music owns the media session on this device. Check the active session before driving
   playback over adb.

## Risks

- **Firing late with the screen off.** `Dispatchers.Main` delays run on `Handler` uptime, which
  stops in deep sleep. While audio is actually playing the device is not in deep sleep, so the
  deadline check runs. But ExoPlayer has no `setWakeMode`, and whether the app's looper is serviced
  promptly between buffer fills on One UI is unmeasured. Device step 5 measures it. If it fires
  late, the fix is `setWakeMode(C.WAKE_MODE_LOCAL)` on the builder, which is a one-line change with
  a battery cost. Scope that as its own decision rather than folding it in silently. An
  `AlarmManager` backstop is the heavier fallback, and it needs exact-alarm permission on 34+.
  **Avoid it unless step 5 fails.**
- **Volume left at 0.** Covered by construction (every exit path restores) and by three tests.
- **`pauseAtEndOfMediaItems` left set.** Same treatment.
- **The widget-mirror extraction regresses #133.** It is a separate commit with its own device
  check, so it can be bisected or reverted alone.

## Open questions

The user resolves these one at a time. Each has options and a recommendation. None is decided here.

**Q1. Where does the timer live?**
- A. An in-process `@Singleton` `SleepTimer`, attached to the service's `ExoPlayer` like
  `PlayCountTracker`. The VM reads it through a `SleepTimerRepository` interface.
- B. A custom `SessionCommand` through the app's `MediaController`, with state returned as session
  extras. Any controller can drive it, but it means plumbing through `PlayerRepositoryImpl` (743
  lines) and asynchronous state.
- *Recommendation: A.* It survives the Activity just as well. If Q7 adds a notification or Auto
  control, add a thin session command then, whose handler calls the same singleton.
- **Decided 2026-09-28: A.**

**Q2. Which durations are offered?**
- A. Fixed presets, for example 15 / 30 / 45 / 60 / 90 min, plus "end of this track".
- B. A plus a custom duration (a slider or a number entry).
- C. A plus "+10 min" to extend a running timer.
- *Recommendation: A for v1.* It is the smallest picker to draw. Add C
  only if living with it shows the need. Leave custom duration out, since the presets span the real
  range.
- **Decided 2026-09-28: A.**

**Q3. What happens at the moment the timer expires?**
- A. Pause immediately.
- B. Fade out over the last N seconds (for example 30), then pause.
- C. Let the current track finish, then pause (the timer "hands over" to end-of-track at expiry).
- D. A per-timer toggle between C and A/B.
- *Recommendation: B, with N = 30 s, no toggle.* A hard cut is what wakes a sleeper. C makes the
  real stop time unpredictable by up to a whole track, which on a live album is ten minutes or more.
  End-of-track remains available as its own preset for anyone who wants C.
- **Decided 2026-09-28: B, N = 30 s, no toggle.**

**Q4. Does the countdown keep running while playback is paused?**
- A. Yes, a wall-clock deadline. If it expires while paused, it clears silently.
- B. No, it freezes with playback and resumes with it.
- C. A manual pause cancels the timer.
- *Recommendation: A.* "Stop in 30 minutes" means 30 minutes of the clock, and it is the simplest correct implementation (one deadline, no pause bookkeeping).
- **Decided 2026-09-28: A.**

**Q5. In end-of-track mode, what does a manual skip do?**
- A. Retarget. The timer now pauses at the end of whichever track is playing.
- B. Cancel the timer: the user is awake and choosing.
- C. Pause immediately on the skip.
- *Recommendation: A.* It is exactly what `pauseAtEndOfMediaItems` does with no extra code, and it
  matches the label "end of this track".
- **Decided 2026-09-28: A.**

**Q6. Should a running timer survive process death or a restart?**
- A. No. The timer is in memory, and it goes when the process goes, together with the playback it
  would have stopped.
- B. Persist the deadline in the `app_state` DataStore and re-arm on the service's next `onCreate`
  if the deadline is still in the future.
- C. A, but remember the last-used preset so the picker can highlight it.
- *Recommendation: A for v1, and C is a cheap follow-up.* A resumed session after a crash that
  pauses itself minutes later, for no reason visible, is a worse surprise than a lost timer. Note
  that the elapsed-realtime deadline would not survive a reboot anyway.
- **Decided 2026-09-28: C, in v1, not as a follow-up.** The running timer stays in memory. The
  last-used preset is persisted in the `app_state` DataStore so the picker can highlight it. That
  adds a small DataStore key, plus its read and write, to the repository layer and its tests.

**Q7. Where can the timer be set?** (The canvas draws only what is chosen here.)
- A. Now Playing, as a new affordance. Its form (a third corner block, an overflow menu, a control
  in the rating or transport rows) is for the canvas.
- B. The queue sheet header.
- C. A media-notification custom button (a Media3 `CommandButton` via `setMediaButtonPreferences`,
  handled in `PlaybackLibrarySessionCallback.onCustomCommand`), for example tap-to-cycle presets.
  This works with the app closed, but it takes a notification slot on One UI.
- D. The home-screen widget (Glance). It is space-constrained, and its COMPARE only just closed.
- E. Settings. This is parked as #155, and at most would hold a default.
- *Recommendation: A only, for v1.* It is where a listener already is at bedtime, and it keeps the
  change inside one screen's refinement loop. C is the strongest follow-up, since it works without
  opening the app. D and E, no.
- **Decided 2026-09-28: A + B.** The entry point goes on both Now Playing and the queue sheet
  header, so the canvas covers two surfaces and both need a device COMPARE. Both open the same
  picker `…Content`. C stays the follow-up.

**Q8. Where does a running timer show its remaining time?**
- A. On Now Playing, inside `NowPlayingStateLabel`'s line (for example "PLAYING · 23 MIN").
- B. On the entry-point affordance itself (a badge or countdown on the control).
- C. Also on the mini player.
- D. Also in the media notification's subtitle.
- And separately: minutes only, or mm:ss in the final minute?
- *Recommendation: A or B, whichever the canvas makes read better, on Now Playing only, in whole
  minutes, switching to seconds in the last minute.* The state label already owns "say the state in
  words". C crowds the mini player, which already carries a ~29dp NEXT band. D depends on Q7-C.
- **Decided 2026-09-28: the canvas picks between A and B.** Not on the mini player or the
  notification. Show whole minutes, then seconds in the last minute.

## Dependencies

None new. `ExoPlayer.pauseAtEndOfMediaItems`, `Player.volume`, the session-extras API and
`CommandButton` are all in Media3 1.11.0, which is already in the catalog. `kotlinx-coroutines-test`
and MockK are already test dependencies.
