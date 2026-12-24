---
type: plan
feature: widget
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/widget
---

# Opening the app from the widget — plan (issue #165)

**Written**: 2026-09-28, against `427a498` on `origin/main`. Nothing on `main` references #165
(`git log origin/main --grep=165` matches only an unrelated 2026-08-24 docs commit), and no branch
or worktree carries work on it. Line numbers below are `origin/main`'s, not `refactor/list-row`'s.
Related: [[widget-plan]] (W1/W2, the widget's transport and restore paths), [[status]].

> **The symptom is unconfirmed.** #165 says "bugged state" and nothing more. This plan therefore
> opens with a device repro matrix, and **Layer 0 (the repro) must run before any code is
> written.** Several defects below exist by code reading whatever the repro shows; which one the
> user actually saw decides nothing about whether they get fixed (see Open question Q0), but it
> does decide which the issue is closed against.

---

## Re-checked against `main` at `d5968fc` (2026-09-28)

This plan was written against `427a498`. The #163/#164 merge (`78f3c44`) then landed, and it
touches `PlayerRepositoryImpl`'s restore path. The line references below are updated to
`d5968fc`. **The findings stand.** C1 is unchanged: `restoreQueue()` still skips a live queue, and
`restorePlayerState()` still seeks the live player with no guard. The merge adds four things for
F1 to account for:

- **`restoreSavedState()` now ends in `setShuffle(shuffleEnabled)`, after the seek, not a raw
  `shuffleModeEnabled =`** (`:655-674`). On a live session this is a no-op when shuffle is
  already on. If the saved flag is on and the live one is off, it deals a fresh current-first
  order. F1's adopt branch skips restore entirely, so it never calls this. That is correct,
  because the live session already holds both its shuffle flag and its order.
- **A `dealtOrder` field now lives on the `@Singleton`** (`:690-691`), consumed by
  `pendingOrder()` for about 300ms after a shuffle-on or `playSongs()`. On a reused singleton, the
  adopt branch should **set `dealtOrder = null` before seeding**. The Activity may have died
  inside that window, and the order is meaningless to a new Activity. `pendingOrder()` does drop a
  stale order on its own (size, current index or shuffle-off mismatch), but an explicit reset
  keeps the seed deterministic.
- **Seed the neighbour slots and count through `syncNeighbourIndices()`** (`:726`), not by reading
  `nextMediaItemIndex` directly. That function now carries the pending-order logic and the
  `upNextCount` walk. Adopt test 3 ("shuffle + repeat-all: neighbour slots seeded") should assert
  through it.
- **A new `onTimelineChanged` listener** (`:186-194`) calls `syncNeighbourIndices()`. After
  `addListener`, the controller's first timeline callback re-syncs the slots, so a missed seed
  there heals itself, but the rest of the seed does not.

The service side (`ShuffleReshuffler`, which reshuffles on `PLAYLIST_CHANGED` with shuffle on)
does not touch the widget-open path. W2's service-side restore gets a fresh current-first deal,
which is the intended behaviour.

## Re-checked 2026-10-13 against `main` at `75b4341` and `refactor/list-row` at `2120f13`

**Still unfixed and the findings stand.** No commit on `main` or any branch fixes #165. The issue
is open with no comments, and the symptom is still unconfirmed. Since `89f4d72`, `main` has not
touched any file this plan cites (`MainActivity`, `NavGraph`, `PlayerRepositoryImpl`,
`PlaybackService`, `NowPlayingWidget`, `PlayerSheetPanel`, `PlayerViewModel`). The `main` line
numbers above and below are still right: `initialize()` is still `:301-326`, with no seed of
`_playbackState` from a live controller; `restorePlayerState()` (`:618`) still seeks with no
liveness guard; `restoreQueue()`'s guard is still `:635`.

**`refactor/list-row` (select mode, 7 commits ahead of `main`) moves the UI anchors and adds a
case.** Whichever lands second must rebase onto the other.

- `NavGraph.kt` is **353** lines on the branch (334 on `main`). The intent effect is `:241-243`,
  `overlayVisible` is `:212` (now `&& !selectionMode.active`), and the `BackHandler` is `:305`.
  F2.2's extraction of the effect matters more here, because it is the only part of this plan that
  takes NavGraph down.
- **C9 — intent open during select mode (new, branch-only).** `PlayerSheetPanel.kt:74` drops
  `NowPlayingSurface` entirely while `hideMiniPlayer` (= `selectionMode.active`, `NavGraph.kt:323`)
  is set ("Select mode only ever starts collapsed"). A widget or notification tap while a list is
  in select mode therefore runs `sheetState.expand()` with **no surface to show**. That is C2's
  expanded-but-invisible sheet again, this time with a song playing. The sheet's `BackHandler` is
  registered after the NavHost, so it wins: the first Back collapses the invisible sheet instead
  of leaving select mode. If the user leaves select mode another way first, Now Playing appears
  already expanded. Predicted from code; needs device row **R14**.
- **F2 consequences.** The `sheetShown` invariant (F2.3) becomes
  `isExpanded && currentSong != null && !selectionMode.active`. The intent effect must not expand
  while select mode is active. `SelectionModeHost` (`ui/selection/SelectionState.kt:79`) only
  *reports* select mode, so nothing above the screen can end it. See **Q7**.

| Row | Process / Activity | Playback | Surface before | Setup | Code predicts | Tests |
|-----|-------------------|----------|----------------|-------|---------------|-------|
| **R14** | Warm (branch build only) | Playing | **Songs tab in select mode** | Long-press a row to enter select mode, then Home key | Nothing visible changes or a blank expanded sheet; Back collapses an invisible sheet; select mode survives | C9 |

**Q7 — Intent open while in select mode (C9).**
- A: Defer. The effect waits until `selectionMode.active` is false, then opens Now Playing. Select
  mode stays as the user left it, and Now Playing opens as soon as they leave it.
- B: Exit select mode, then expand. Add an `exitRequest` to `SelectionModeHost` that each
  selecting screen observes and acts on. The tap does what it says, but every select-mode screen
  needs new wiring (Songs, Faves, History, album, artist, playlist, queue).
- C: Drop the request. The app comes to the front in select mode, and Now Playing does not open.
- **Recommendation: B.** A widget tap is an explicit "show me Now Playing", and a selection is
  cheap to lose. If seven call sites is too much for a bug fix, use A.
- **Decided 2026-10-13: B.** The user chose it. Implement the `exitRequest` on `SelectionModeHost`
  and wire all seven selecting screens; test case 5 (C9) covers the exit-request path.

## Context

### The wiring

- `NowPlayingWidget.kt:32-38` — the widget body launches `MainActivity` with
  `FLAG_ACTIVITY_SINGLE_TOP | FLAG_ACTIVITY_CLEAR_TOP` and `EXTRA_OPEN_NOW_PLAYING = true`.
- `PlaybackService.kt:137-146` — **the media notification's session activity is the identical
  intent.** Everything below applies to a notification tap too; #165 is not widget-only.
- `MainActivity.kt:25` — `openNowPlayingSignal` is a plain `mutableIntStateOf` **field of the
  Activity**, not saved state. `onCreate` (`:30`) bumps it from `getIntent()`; `onNewIntent`
  (`:36-40`) calls `setIntent(intent)` and bumps it.
- `NavGraph.kt:230-232` — `LaunchedEffect(openNowPlayingSignal) { if (signal > 0) sheetState.expand() }`.
  Unconditional: it does not look at the player state at all.
- `PlayerSheetPanel.kt:61-65` — the **whole panel** (Now Playing *and* the mini player) sits inside
  `AnimatedVisibility(visible = playerState.currentSong != null)`.
- `NavGraph.kt:202` hides the status line + tab row when `sheetState.isExpanded`; `:294` arms a
  `BackHandler` on the same flag. Neither checks whether the panel is actually on screen.
- `PlayerViewModel.kt:67-71` — `init` launches `playerRepository.initialize()`; `onCleared()`
  (`:222`) calls `release()`. The repository is a `@Singleton` (`AppModule.kt:48-50`, #134/G4), so
  a second Activity in the same process re-`initialize()`s **the same instance and the same
  `_playbackState`**.
- `PlayerRepositoryImpl.initialize()` (`:300-325`) — `buildAsync().await()`, `addListener`, then
  `restoreQueue()` then `restorePlayerState()`.
  - `restoreQueue()` (`:634-635`) returns early when `mediaItemCount > 0` ("service alive — don't
    clobber").
  - `restorePlayerState()` (`:618-632`) has **no such guard**: it reads DataStore and calls
    `restoreSavedState()` → `controller.seekTo(savedIndex, savedPositionMs)` (`:668-670`) against
    whatever the service is doing.
  - **Nothing seeds `_playbackState` from an already-populated controller.** A `Player.Listener`
    added after connection gets no initial callbacks; state only moves when a callback fires.
- `PlaybackService.kt:215-269` — with no UI alive, the service persists index/position **only on
  `onIsPlayingChanged` and `onMediaItemTransition`**. Mid-track, the saved position is the moment
  the track started (≈0) or the last pause.

### What that adds up to — the candidate "bugged states"

| ID | Candidate | Reached when | Predicted symptom (from code, unverified) |
|----|-----------|--------------|--------------------------------------------|
| **C1** | **Live session never adopted.** The service already holds a queue; `restoreQueue` skips, nothing seeds state, and `restorePlayerState` seeks the live player to the saved index/position. | Process alive, Activity absent: playback started from the widget's own PLAY (W2 path), from the notification / Bluetooth / Auto, or the Activity was destroyed while music played. | (a) Fresh process-singleton: `currentSong` stays `null` → **no mini player, no Now Playing**, and with C2 the tab row is gone too. (b) Re-used singleton: a **stale snapshot** — the song/queue/position/play state from when the last Activity died. (c) Either way, **the audio jumps back** to the start of the current track or the last pause point. (d) If the saved index differs, the transition fires with reason SEEK, so `currentSong` appears but `queue` stays empty (no `syncQueueState()`). |
| **C2** | **Sheet expanded with no panel.** The expand runs while `currentSong == null`; the panel is invisible but `progress` reaches 1. | Any cold open where the song is not yet (or never) known: empty queue; C1(a); the restore window. | Status line + tab row fade out, the NavHost's top inset drops to 0, **Back is swallowed once** (collapses an invisible sheet). Permanent until Back if the queue is empty or C1(a) holds. |
| **C6** | **Cold-start race** (the issue's lead). Expand before connect + restore land. | Process dead, queue restorable. | The sheet travels up empty; Now Playing then enters with `MiniPlayerEnter` (slide from half below + fade) *already expanded*. A glitchy entry rather than a broken state. |
| **C3** | **Signal replayed on recreation.** The field resets to 0 and `onCreate` re-reads the retained intent → `signal == 1` → expand again. | Rotation (no `configChanges` in the manifest); process death + restore; reopening from Recents after the task was started by the widget. `onNewIntent`'s `setIntent` makes any later widget/notification tap "stick" the same way. | User collapsed Now Playing; rotating or returning re-opens it. |
| **C4** | **Now Playing over the permission screen.** `PermissionScreen` wraps only `HomeScreen` (inside the NavHost); the sheet is outside it. Queue restore reads Room, which does not need `READ_MEDIA_AUDIO`. | Permission revoked. | Now Playing expands over the permission flow; play fails with `NO_PERMISSION`. |
| **C5** | **Back stack cleared by `CLEAR_TOP`.** | Warm tap while on a detail screen. | *Expected negative*: `CLEAR_TOP` acts on Activities, there is one, and Compose `NavHost` does not re-handle `onNewIntent`. In the matrix only to rule it out. |
| **C8** | **Now Playing under an open queue sheet.** `showMiniQueue` is `rememberSaveable`; the queue sheet is a `ModalBottomSheet` window over everything. | Left the app with the mini-bar queue sheet open. | Now Playing expands *beneath* the modal. |

C1 is the strongest candidate: it is deterministic, it needs exactly the flow a widget user does
(play from the widget, later tap the widget body), it would read as "bugged" rather than "slow",
and it is not a race — which fits a report vague enough to say "bugged state" rather than
"flickers". The issue's own lead (C6) is real but is the mildest of the set.

**Found in passing, out of scope** (file separately if confirmed): `NavGraph.kt:215-219` restores
status-bar icons to `!isSystemInDarkTheme()` on collapse while the app is forced dark
(`SyncPlayerApp.kt:15`), so with the *system* in light mode the icons go dark-on-dark after any
collapse. Also, `NavGraph.kt` is 334 lines on `main` — over the cap with no recorded exception
(same shape as #135). This plan must not grow it.

## Scope

**Included**
- Layer 0: the device repro matrix below, and recording which rows reproduce.
- F1: adopt a live session on connect (C1). F2: gate the intent-driven expand on real content, and
  make "expanded" chrome depend on the panel being shown (C2, C6). F3: consume the open request
  once (C3). F5: close the mini-bar queue sheet on an intent-driven open (C8) — only if R11
  reproduces.
- Unit and instrumented tests for the above.

**Not included**
- C4 (permission screen) — belongs to the existing open gate "`PermissionHandler` only gates
  `HomeScreen`" in CLAUDE.md; see Q6.
- C5 — no fix unless R7 unexpectedly reproduces.
- Any widget visual change; any change to the service's restore/persist cadence (W2).
- The status-bar icon defect above.

---

## Layer 0 — device repro matrix (run first, no code)

### Setup (once per session)

Git Bash. **Debug build** for the matrix (`run-as` needs a debuggable build); motion is judged
later on release (see Verification). If an instrumented run happened since the last install, the
app is **gone** and its data wiped — reinstall, restore the library backup
(`C:\Users\ishim\SyncPlayer-backups\`) and re-grant, per the memory note. Never run
`connectedAndroidTest` on the daily driver as part of this plan without that backup.

```bash
export MSYS_NO_PATHCONV=1
ADB="C:/Users/ishim/AppData/Local/Android/Sdk/platform-tools/adb.exe"
PKG=com.jpishimwe.syncplayer
"$ADB" devices
"$ADB" shell wm density                       # expect 560 (3.5px/dp), not 3.2
"$ADB" shell dumpsys package $PKG | grep -E "versionName|lastUpdateTime"
"$ADB" shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
"$ADB" shell pm grant $PKG android.permission.POST_NOTIFICATIONS
mkdir -p .repro165
```

Find the widget body once: `"$ADB" exec-out screencap -p > .repro165/home.png`, read the
coordinates of the widget's **title text** (not a transport button), and set `WX=… WY=…`.

### Probes (run around every row)

```bash
# Who owns the active session -- Samsung Music usually does. The row is void unless SyncPlayer is.
"$ADB" shell dumpsys media_session | grep -iE "package=|active=|state=PlaybackState"
"$ADB" shell pidof $PKG                        # empty = process dead
"$ADB" shell dumpsys activity activities | grep -iE "syncplayer.*(ActivityRecord|intent)"
"$ADB" logcat -c
```

Tap and capture (start the recording in its own background call first):

```bash
"$ADB" shell screenrecord --time-limit 8 /sdcard/r165.mp4      # background call
"$ADB" shell input tap $WX $WY                                 # the real widget PendingIntent
"$ADB" exec-out screencap -p > .repro165/<row>-1s.png          # ~1s after the tap
"$ADB" exec-out screencap -p > .repro165/<row>-4s.png          # ~4s after
"$ADB" shell uiautomator dump /sdcard/ui.xml
"$ADB" pull /sdcard/ui.xml .repro165/<row>-ui.xml              # are the tab labels present?
"$ADB" pull /sdcard/r165.mp4 .repro165/<row>.mp4
"$ADB" shell dumpsys media_session | grep -iE "package=|state=PlaybackState|description"
"$ADB" logcat -d -v time > .repro165/<row>.log
grep -ic syncplayer .repro165/<row>.log                        # 0 = the run is worthless
```

Intent-equivalent for scripted A/B (confirm once that it matches the real tap on R5 before trusting
it; `-W` prints `LaunchState: COLD|WARM|HOT`; **never** suppress `am start` output):

```bash
"$ADB" shell am start -W -n $PKG/.MainActivity -f 0x24000000 \
  --ez com.jpishimwe.syncplayer.extra.OPEN_NOW_PLAYING true
```

Killing the process **without** `force-stop` (force-stop puts the package in the stopped state and
can invalidate its PendingIntents, so a dead widget afterwards is an artefact — it gets its own
row, R12):

```bash
"$ADB" shell input keyevent KEYCODE_HOME
"$ADB" shell run-as $PKG kill -9 $("$ADB" shell pidof $PKG)
"$ADB" shell pidof $PKG                        # must print nothing
```

Record for every row: what is on screen at 1s and 4s; whether the **tab row / status line** are
present (uiautomator); whether a **mini player or Now Playing** is present; what **one Back press**
does; the session position **before and after** the tap (a jump back = C1c); song/queue shown vs
`dumpsys media_session`'s description.

### The matrix

| Row | Process / Activity | Playback | Surface before | Setup | Code predicts | Tests |
|-----|-------------------|----------|----------------|-------|---------------|-------|
| **R1** | Cold (process dead) | Paused, queue restorable | — | Play in app, pause, kill process | Sheet travels up empty, NP enters late already expanded | C6 |
| **R2** | Cold | Empty queue | — | **AVD or second device only** (emptying the queue on the daily driver risks the real queue): remove every queue item, kill process | Tab row + status line vanish, no player, Back swallowed | C2 |
| **R3** | Process alive, **no Activity ever** | Playing (widget-started) | — | Kill process; tap widget **PLAY**; confirm session is SyncPlayer and playing; wait 30s | No mini player / NP, tab row gone, **audio jumps back** to ≈0 | **C1a**, C2 |
| **R3b** | as R3 | Playing, after a widget **NEXT** | — | As R3, then widget NEXT, wait 30s | As R3; jump back to the start of the new track | C1a/c |
| **R3c** | as R3 | Paused (widget-started) | — | As R3, then widget PAUSE | No player, tab row gone; no audible jump | C1a |
| **R4** | Process alive, **Activity destroyed** | Playing | Home | `"$ADB" shell settings put global always_finish_activities 1`; open app, play, Home; widget NEXT; wait 30s. **Revert to 0 afterwards.** | **Stale snapshot** (pre-NEXT song, frozen position), audio jumps back | **C1b/c** |
| **R5** | Warm (Activity alive, backgrounded) | Playing | Home | Home key | Works: NP expands over live state | control |
| **R6** | Warm | Paused | Home | Home key | Works | control |
| **R7** | Warm | Playing | **Album detail** | Open an album, Home key | NP over detail; Back → **album detail still there**; Back → Home | C5 (expect negative) |
| **R8** | Warm → **rotate** | Playing | Home | After R5, Back to collapse, then `settings put system accelerometer_rotation 0`, `user_rotation 1`, then `user_rotation 0` | **NP re-expands** on rotation | C3 |
| **R9** | **Process death + restore** | Paused | Home | After R6, collapse, Home, kill process, reopen from Recents (`input keyevent KEYCODE_APP_SWITCH`, tap the card) | **NP re-expands** | C3 |
| **R10** | Cold, **permission revoked** | Paused | — | `"$ADB" shell pm revoke $PKG android.permission.READ_MEDIA_AUDIO` (kills the process). **Re-grant afterwards.** | NP over the permission flow | C4 |
| **R11** | Warm | Playing | **Mini-bar queue sheet open** | Open the queue from the NEXT band, Home key | NP under the modal queue sheet | C8 |
| **R12** | **Force-stopped** | — | — | `"$ADB" shell am force-stop $PKG` | Tap may do nothing (artefact); else as R1 | artefact check |
| **R13** | Warm, in foreground on a detail screen | Playing | Artist detail | Pull the shade, tap the **media notification** | Same as R5/R7 — confirms the shared intent | control |

**Exit of Layer 0**: a table of rows × observed symptom, appended to this doc under "Repro
results", plus the user's confirmation of which row matches what they saw. Then resolve the open
questions, then implement.

---

## Approach — a fix per cause

### F1 — adopt a live session on connect (C1)

`PlayerRepositoryImpl.initialize()` splits into two branches after `addListener`:

- **Service already holds a queue** (`mediaItemCount > 0`): *adopt* it. Do not restore, **do not
  seek**. Seed every field of `_playbackState` from the controller in one `update`: `currentSong`
  (from `currentMediaItem`, then the same Room-backed replacement the transition listener does),
  `queue` + neighbour slots (`syncQueueState()`), `playbackState` (from `playbackState` /
  `isPlaying`), `isShuffleEnabled`, `repeatMode`, `duration`, `currentPosition`, `playbackError`
  (from `playerError`). Start the position tick if `isPlaying`.
- **Service empty**: today's `restoreQueue()` + `restorePlayerState()`, unchanged.

Extract the Room-backed current-song replacement out of `onMediaItemTransition` into one private
function both callers use, so the two paths cannot drift. Extract the post-connect body into
`internal suspend fun onControllerConnected(controller: MediaController)` so it is unit-testable
without `MediaController.Builder` (the existing tests reach private fields by reflection; this
seam avoids adding more of that).

This fixes C1a/b/c for **every** entry point, the launcher icon included.

`PlayerRepositoryImpl.kt` is an accepted 300-line exception (CLAUDE.md); the net growth should
stay small because the adopt path reuses `syncQueueState()` and the extracted song binder.

### F2 — expand only onto real content (C2, C6)

1. **A "session ready" signal.** `initialize()` flips it true once either branch of F1 has finished;
   `release()` flips it false. Carried as a field on `PlayerUiState` (or a sibling `StateFlow`; see
   Q2).
2. **Gate the intent-driven expand.** Move the effect out of `NavGraph.kt` into its own composable
   (e.g. `ui/navigation/NowPlayingIntentEffect.kt`, which also takes NavGraph *down* in size). On a
   new signal it waits for the first player state that is ready **or** has a `currentSong`; it
   expands if there is a song and **drops the request** if the session is ready with none (empty
   queue). No timeout (see Q2).
3. **Invariant: no expanded-but-invisible sheet.** In `NavGraph`, derive
   `val sheetShown = sheetState.isExpanded && playerState.currentSong != null` and use it for
   `overlayVisible` (`:202`) and the `BackHandler` (`:294`). And when `currentSong` becomes `null`
   while `progress > 0`, snap the sheet to 0 — this also covers the queue being emptied from Now
   Playing, not just #165. See Q3.
4. **Entry motion** for a cold open (panel entering and sheet expanding at once) — see Q4. Judge on
   a **release** build.

### F3 — consume the open request exactly once (C3)

Replace the two bare `if (intent.wantsNowPlaying()) signal++` with one pure decision,
`shouldOpenNowPlaying(intent, isRestoring)`, in a small file beside `MainActivity`:

- `onCreate`: open only if `savedInstanceState == null` (not a rotation, not a process-death
  restore) **and** the intent is not `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` (Recents relaunching the
  widget's base intent) — see Q5.
- `onNewIntent`: open whenever the extra is present (a genuine new tap).

Rotation needs nothing else: `rememberPlayerSheetState` already saves `isExpanded`
(`PlayerSheetState.kt:138-151`), so a sheet the user left open stays open and one they collapsed
stays collapsed.

### F5 — close the mini-bar queue sheet on an intent open (C8), only if R11 reproduces

In the effect from F2, set `showMiniQueue = false` before expanding (hoisted as a callback).

### Not fixed here

C4 (Q6), C5 (expected negative).

---

## Tasks

Commit per fix so each is attributable to its row. Scopes: `fix(playback)` for F1, `fix(nav)` for
F2/F3/F5, `test(...)` folded into each fix commit or following it.

### Layer 0 — repro (no code)
- [ ] Run R1–R13; append "Repro results" to this doc; user confirms the matching row.
- [ ] Resolve Q0–Q6.

### Layer 1 — dependencies
- None.

### Layer 2 — data (F1)
- [ ] Extract `onControllerConnected(controller)` from `initialize()`.
- [ ] Extract the Room-backed current-song binder from `onMediaItemTransition`.
- [ ] Adopt branch (`mediaItemCount > 0`): seed state, no restore, no seek, start the tick if playing.
- [ ] Session-ready flag set at the end of both branches, cleared in `release()`.
- [ ] `assembleDebug`.

### Layer 3 — ViewModel
- [ ] Nothing new unless Q2 picks a sibling flow: then expose it from `PlayerViewModel` beside
      `uiState`. `assembleDebug`.

### Layer 4 — UI (F2, F3, F5)
- [ ] `NowPlayingIntentEffect` composable (own file), gated as above; delete `NavGraph.kt:228-232`.
- [ ] `sheetShown` for `overlayVisible` and `BackHandler`; snap-to-collapsed when the song goes null.
- [ ] `shouldOpenNowPlaying(intent, isRestoring)` + `MainActivity` wiring.
- [ ] F5 only if R11 reproduced.
- [ ] Entry motion per Q4.
- [ ] `assembleDebug`.

### Layer 5 — tests (below), then the four gates.

### Layer 6 — docs
- [ ] `widget-open-app-design.md` (what was built, the confirmed row, decisions).
- [ ] [[status]] entry; CLAUDE.md snapshot only if a known-defect line changes.

---

## Tests

### Unit (JUnit 5 + MockK, `app/src/test`)

`data/PlayerRepositoryImplAdoptSessionTest.kt` — drives `onControllerConnected` with a relaxed
mock controller (build `MediaItem`s with `MediaItem.Builder`, as
`PlayerRepositoryImplTransitionTest` does):
1. Live and playing (count 3, index 1, `isPlaying`): `currentSong` is item 1, `queue.size == 3`,
   `currentQueueIndex == 1`, `PLAYING`; **`seekTo` never called**, `clearMediaItems` /
   `addMediaItems` never called.
2. Live and paused: `PAUSED`, no seek.
3. Live with shuffle + repeat-all: flags and neighbour slots seeded.
4. Stale singleton: state holds song A, `release()`, connect a live controller on song B →
   `currentSong` is B (the C1b regression).
5. Empty controller: the restore path still runs and seeks to the saved index/position (pins
   today's cold behaviour).
6. Ready flag: false before, true after each branch, false after `release()`.

`ShouldOpenNowPlayingTest.kt` (mocked `Intent`): extra + fresh → true; extra + restoring → false;
extra + `LAUNCHED_FROM_HISTORY` → false (per Q5); no extra → false; null intent → false.

If F2's wait/expand/drop decision is written as a pure function of `PlayerUiState`, a
`NowPlayingOpenDecisionTest` covering: not ready + no song → wait; song → expand; ready + no song →
drop.

### Instrumented (`app/src/androidTest`, `createAndroidComposeRule<ComponentActivity>`, no Hilt)

`ui/navigation/NowPlayingIntentEffectTest.kt` — host the extracted effect with a real
`PlayerSheetState` and a `MutableStateFlow<PlayerUiState>`; `mainClock` driven:
1. Signal 1 while not ready → `progress == 0` after the clock advances; then a state with a song →
   `progress == 1`.
2. Signal 1, then ready with no song → `progress` stays 0.
3. Signal 1 → expanded → collapse by hand → recompose with the same signal → stays collapsed.
4. (F5) queue-sheet dismiss callback invoked before expand.
5. (C9, once `refactor/list-row` is on `main`) Signal 1 while select mode is active → `progress`
   stays 0. Then, per Q7, either it expands after select mode clears (A), the exit request fires
   (B), or it stays 0 (C).

The Activity-level paths (rotation, Recents, process death) are **not** covered by an
instrumented test: there is no Hilt test runner in `androidTest`, and adding one is out of scope
for a bug fix. They are covered by `ShouldOpenNowPlayingTest` plus matrix rows R8/R9.

**Running the instrumented suite uninstalls the app and wipes the daily driver's library.** The
offline gate is `assembleDebugAndroidTest` (compile only). Run `connectedAndroidTest` on an AVD, or
on the phone only after the backup/restore procedure in the memory note.

---

## Open questions

**Q0 — Fix everything found, or only the confirmed cause?**
- A: Fix only what the matrix reproduces and the user confirms.
- B: Fix F1–F3 whatever the repro shows. Each one is a defect by code reading (an audible rewind, a
  swallowed Back, a re-opening sheet). Commit them separately, and make F5 conditional on R11.
- **Recommendation: B.** Close #165 against the confirmed row, and note the others in the design doc.
- **Decided 2026-09-28: B.**

**Q1 — What should the UI show during the connect window on a re-used singleton?**
- A: Leave the stale snapshot until F1's seed overwrites it, usually within one connect (tens of ms).
  No flicker when the song has not changed, which is the common case.
- B: Reset `_playbackState` to defaults in `release()`. Never stale, but the mini player animates
  out and back in on every Activity re-creation.
- **Recommendation: A.** F1's seed makes the stale window short, and B's exit/enter would be visible
  every time.
- **Decided 2026-09-28: A.**

**Q2 — How does the effect know the session is ready?**
- A: An explicit flag set by `initialize()` (a field on `PlayerUiState`, or a sibling `StateFlow`).
  Exact, and it lets the effect tell "not yet" from "never".
- B: A timeout (`withTimeoutOrNull(~2s)` waiting for `currentSong`). No new state, but it guesses: a
  slow cold start drops a legitimate open, and an empty queue keeps a 2s window open.
- **Recommendation: A, as a `PlayerUiState` field.** It rides the existing flow, and
  `PlayerUiState()`'s default of `false` is correct for every fixture.
- **Decided 2026-09-28: A, as a `PlayerUiState` field.**

**Q3 — Add the "no expanded-but-invisible sheet" invariant (F2.3), or only gate the intent?**
- A: Gate the intent only. The minimal change for #165.
- B: Also derive `sheetShown` for the overlay and Back, and snap to collapsed when the song goes null.
- **Recommendation: B.** The same broken state is reachable without the widget, by emptying the
  queue while Now Playing is open, and the invariant costs a few lines.
- **Decided 2026-09-28: B.**

**Q4 — Entry motion when the open races the panel's first appearance (a cold open).**
- A: Wait for `MiniPlayerEnter` to finish, then run the expand spring. Two motions in a row.
- B: Snap straight to expanded when the panel first appears in response to an intent. The app
  launch is the transition. Warm opens keep the spring.
- C: Run both at once (today's behaviour, minus the empty travel).
- **Recommendation: B**, but it is a motion decision. Judge it on a **release** build against R1
  before landing.
- **Decided 2026-09-28: B, provided it passes the release-build check against R1.**

**Q5 — Should reopening from Recents re-open Now Playing when the task was started by the widget?**
- A: No. Ignore `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`, because Recents is "go back to the app", not
  "tap the widget again".
- B: Yes. Keep today's behaviour for that one path.
- **Recommendation: A.**
- **Decided 2026-09-28: A.**

**Q6 — C4 (Now Playing over the permission screen): fix here or leave it to the existing gate?**
- A: Leave it. CLAUDE.md already carries "`PermissionHandler` only gates `HomeScreen`" as an open
  gate, and the real fix is moving the permission gate above the NavGraph, which is a larger change.
- B: Cheap guard here: skip the intent expand while `READ_MEDIA_AUDIO` is not granted.
- **Recommendation: A**, and record R10's result under that gate. If R10 is the row the user
  actually hit, revisit.
- **Decided 2026-09-28: A.**

---

## Verification

1. **The four offline gates**:
   `.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`.
   These are local only while GitHub billing blocks CI.
2. **Instrumented**: `NowPlayingIntentEffectTest` green on an AVD, or on the phone with the
   backup/restore procedure.
3. **Device re-run of the matrix on the fix build** (debug, for `run-as`):
   - R1: Now Playing appears with the right song, with no empty travel.
   - R2: the app opens on Home, with the tab row and status line present and Back behaving normally.
   - R3/R3b/R3c: Now Playing shows the playing song and full queue, and **the session position
     does not move backwards** (`dumpsys media_session` before/after).
   - R4: shows the post-NEXT song and a live position (not stale), with no jump back.
   - R5/R6/R7/R13: unchanged (controls). R7 keeps the album detail.
   - R8/R9: a collapsed sheet stays collapsed.
   - R11 (if F5): the queue sheet closes and Now Playing opens.
   - Session owner is `com.jpishimwe.syncplayer` in every row. `grep -ic syncplayer` on each log is
     non-zero.
4. **Motion (Q4) on a release build** (`assembleRelease` + install). Kill the process with
   `am kill $PKG` after backgrounding while paused (`run-as` does not work on release). Check R1 and
   R5 by screen recording.
5. Revert device settings: `always_finish_activities 0`, `accelerometer_rotation 1`, and re-grant
   `READ_MEDIA_AUDIO`.
6. Close #165 only after step 3, naming the confirmed row.

## Repro results

**Run 2026-12-24** on the tablet (SM-X930), installed debug build 1.2.2-1, offline, through
`scripts/device-test.sh` (data restored and checked afterwards). Bluetooth was off: a connected
headset was sending `MEDIA_PAUSE` half a second after every play.

| Row | Result | Observed |
|-----|--------|----------|
| R1 | Works, one new defect | `kill -9` restarted the service with an empty player, so the app restored the queue. Now Playing opened on the right song, but showed **0:00 while the player was at 0:30** |
| R3 | **Reproduced** (C1a, C1c, C2) | No mini player, Now Playing, tab row or status line while audio played. Position jumped from about 0:59 back to 0:30. The first Back only brought the tabs back |
| R3b | **Reproduced** | Same screen; the new track jumped from about 0:30 back to 0:00 |
| R3c | Reproduced | Same screen; paused, no jump |
| R4 | **Reproduced** (C1b, C1c) | Activity removed by swiping it from Recents (not `always_finish_activities`). Reopened showing the **previous song as PLAYING** while the next one was audible, which jumped back to 0:00 |
| R5 | Works | Control |
| R6 | Works, except 0:00 | Control; same paused-position defect as R1 |
| R7 | Works | Album detail survives (C5 negative) |
| R8 | **Reproduced** (C3) | A collapsed Now Playing re-opened on rotation |
| R9 | **Reproduced** (C3) | Widget-started task, collapsed, process killed, reopened from Recents: Now Playing re-opened |
| R11 | **Reproduced** (C8) | Now Playing expanded under the queue sheet |
| R14 | **Reproduced** (C9) | The widget tap changed nothing visible. The first Back left select mode and showed Now Playing already expanded |
| R2, R10, R12, R13 | Not run | |

The reports of 2026-12-24 on #165 match R3, R3b and R4. A stutter, as opposed to a skip back, was not
observed. The 0:00 on a paused restore is not one of C1–C9: the position tick only runs while
playing, so nothing publishes the restored position.
