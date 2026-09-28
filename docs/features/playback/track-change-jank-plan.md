---
type: plan
feature: playback
status: planned
tags:
  - type/plan
  - status/planned
  - feature/playback
---

# Track-change frame drought: measure it, then fix it (plan, issue #125)

**Written**: 2026-09-28, against `427a498` on `origin/main`. `git log origin/main --grep=125` finds
only `8191d09` (A9's widget decode fix), `34ebcb8` (the roadmap's second pass) and `c1a83c1` (the
#108 deck record). No commit claims to fix #125 itself. Background is in [[daily-driver-roadmap]]
§ A9 and § A10, [[status]] § "Now Playing — 2A" and Known defects item 3, and [[widget-plan]] (W12).

> **This plan comes before any code.** Phase 1 is measurement only. Do not write a fix until the
> Phase 1 trace has attributed the droughts. #125 exists because four plausible causes were
> guessed and then ruled out, one after another. The suspect ranking below is a list of things to
> **look for** in the trace. It is not a list of things to change.

---

## Re-checked against `main` at `d5968fc` (2026-09-28)

This plan was written against `427a498`. The #163/#164 merge (`78f3c44`) landed after it. The line
references below are updated to `d5968fc`. **The ranking stands.** A skip, the gesture this issue is
about, gains no new blocking work. `ShuffleReshuffler` reshuffles only on shuffle-on and
`PLAYLIST_CHANGED`, never on a `SEEK` or `AUTO` transition. Suspect 3's fix is still needed: the
play/pause/shuffle/repeat callbacks still call `persistCurrentState()` with
`includeQueueIds = true`. Four details change:

- **`onTimelineChanged` now runs `syncNeighbourIndices()`** (`:186-194`), which means a full
  1,329-step `upNextCount()` walk plus `pendingOrder()`. It is busy time, not sleep, so it cannot
  explain `S`. **But how often it fires per skip is unmeasured.** ExoPlayer reports
  `TIMELINE_CHANGE_REASON_SOURCE_UPDATE` when a newly prepared item's window updates, so one skip
  may cost more than one walk. **Add an `SP#repo:timeline` marker** next to `SP#repo:transition`
  in Phase 1, and count the slices per skip.
- **Every timeline change also crosses the session boundary.** The controller receives the
  1,330-window timeline from the session. The `ShuffleDealer` KDoc measures about 300ms for that
  hand-off on a queue replacement. That cost has always been paid on a timeline change; the merge
  did not add it. If `SP#repo:timeline` fires on a plain skip, look in the trace for the session's
  `PlayerInfo` binder traffic next to it. That traffic is a candidate for the Media3 fan-out
  suspect.
- **"Shuffle all" is different now.** `playSongs()` is a single `setMediaItems(items, start,
  TIME_UNSET)`, and the order starts at the playing track, so a shuffled run now really holds all
  1,329 songs. The 1b queue condition is unchanged in wording, but it is **not comparable with
  #108's numbers** in one respect: #108's run went through clear + add + seek and a
  random-position order. It matters only if the up-next count walk shows up in the trace.
- **`PlaybackService.kt` is now 350 lines** (it was 339), because `ShuffleReshuffler` is attached
  in `onCreate`. Any instrumentation added there should stay minimal, and the sleep-timer plan's
  widget-mirror extraction reduces it.

## Context

### The defect

Every track change loses about **460ms of frames, in 2–3 separate stalls**, both playing and
paused. During the stalls the app's main thread is in state `S` (asleep), not running. The
evidence (#108, 2026-09-10) came from a release build on an S22 Ultra running Android 16, with a
1,329-track queue and the display forced to `1080x2400` / `420dpi`. It was collected with
`graphicsLayer` and frame-clock timestamps, `atrace` and `dumpsys SurfaceFlinger`:

- the deck's `LaunchedEffect` was dispatched **90–290ms** after the composition that introduced
  the new song;
- **130–290ms** of a 300ms deal passed with **no frame drawn**;
- the longest main-thread slice was **36.8ms**, and during the droughts the thread was in `S`.

These were ruled out, each by a measurement: main-thread CPU work, VRR throttling, ExoPlayer decode,
the Palette swatch, and GC. Do not re-test them.

### What has changed since, and what it does and does not prove

- **A9 (`8191d09`, 2026-09-13)** moved the widget's album-art decode off the composition path. It
  downsamples, caches, and pre-warms the art on IO.
- **A10 (2026-09-13)** stopped `onMediaItemTransition` from joining the queue ids and rebuilding
  the queue on an ordinary transition.
- **#133 (`b5e0466`)** made widget updates serial, through a conflated channel. **W12
  (`9758d85`)** split each widget update into two phases (text first, art second), so a transition
  that changes the cover now runs **two** `updateAll` passes.
- **#131 (`55c51be`)** moved play counting into `PlayCountTracker` on the service's player.

The A9 run (2026-09-13) is the only track-change measurement since #108. It **did not reproduce
the drought**, and that result has been read as weak evidence against the widget. **It is not
evidence either way.** That run measured with `dumpsys gfxinfo`, and gfxinfo only records frames
the app *drew*. A frame that was never drawn is missing from its histogram. The "no frame past
150ms" finding therefore says nothing about droughts, and CLAUDE.md already warns about exactly
this. What the run *did* show is real: 3x the missed vsyncs with the widget placed.

The run also differed from #108 in two ways that could hide the cost:

1. **It used `KEYCODE_MEDIA_NEXT` from adb, not the on-screen button.** A key event bypasses the
   Compose click path, so it may skip work the button triggers. There is also a trap here: on
   this device, media-key dispatch often goes to **Samsung Music**, not SyncPlayer (see the auto
   memory note on `media_session` dispatch).
2. **The skips were 1.5s apart.** Glance's `SessionWorker` keeps a session alive for
   `initialTimeout = 45s` (`glance-1.1.1`, `SessionWorker.kt:55`). Ten skips 1.5s apart all land
   on one **warm** session. In ordinary listening, tracks change minutes apart, so each change
   starts a **cold** session: WorkManager enqueues and starts the worker, loads the layout
   config, and runs a full first composition. The scripted run never exercised that path.

### A fact the ranking depends on (checked in the 1.1.1 sources)

Glance's `SessionWorker` runs on **`Dispatchers.Main`**
(`androidx/glance/session/SessionWorker.kt:76`,
`override val coroutineContext: CoroutineDispatcher = Dispatchers.Main`). `PlaybackService` has
no `android:process`, so the service, ExoPlayer's application looper, the `MediaSession`, the
app's `MediaController`, the Compose UI **and** the widget's composition all share **one main
thread**. `AppWidgetSession.processEmittableTree` calls these on that thread:

- `appWidgetManager.updateAppWidget(id, rv)`: a synchronous binder call to `system_server` that
  carries the `RemoteViews` and their bitmaps (`AppWidgetSession.kt:184`);
- `getAppWidgetInfo` and `getAppWidgetOptions`;
- `GlanceAppWidgetManager.getGlanceIds`, which calls `getAppWidgetIds`.

A thread blocked in a synchronous binder call shows exactly the reported signature: state `S`,
with no app slice around it unless `binder_driver` is traced. The #108 trace did not include
`binder_driver`.

---

## Scope

**In:**

- A Perfetto capture recipe for release builds.
- A fixed repro gesture and a matrix of conditions.
- A pass/fail threshold.
- Attribution of each drought to a waker.
- A ranked list of suspects, each with a fix hypothesis.
- A Macrobenchmark that can see undrawn frames.
- A decision on `DECK_MAX_FRAME_STEP_MS`.

**Out:**

- #99's first-pass (cold-screen) jank.
- The p99 re-measurement for Phase A.
- A8.
- The widget's COMPARE.
- Any restyle.
- Moving playback into a separate process.

---

## Suspects, ranked

For each suspect: what it is, where it lives, and **what it looks like in the trace**. Line numbers
are `origin/main` at `427a498`.

### 1. The widget's Glance session composing and publishing on the main thread (HIGH)

`PlaybackService.widgetListener` (`PlaybackService.kt:215`) calls `updateWidget()` on
`onMediaItemTransition`, on `onIsPlayingChanged`, and on `onTimelineChanged`, shuffle, repeat and
`IDLE`/`ENDED`. One consumer on `serviceScope` (Main) drains these snapshots and runs
`NowPlayingWidgetUpdater.update` (`NowPlayingWidgetUpdater.kt:15`). Per transition that is:

- **Phase 1:** `getGlanceIds`, then `updateAppWidgetState`, then `updateAll`. That is a Glance
  recomposition of **both** responsive sizes (`SizeMode.Responsive(setOf(STANDARD, TALL))`,
  `NowPlayingWidget.kt:71`), then `translateComposition`, then `updateAppWidget` (binder). All of
  it runs on Main, inside the `SessionWorker`.
- **Phase 2** (whenever the cover changed): `WidgetArtCache.getOrDecode` twice and `swatchOf` on
  IO, then a second `updateAppWidgetState` and `updateAll`. That is a second double-size
  composition, and a binder call that now carries **two bitmaps**.
- **Lock contention.** `WidgetArtCache.getOrDecode` is `@Synchronized` and **decodes while holding
  the monitor** (`WidgetArtCache.kt:50-66`). The composable `AlbumArt` makes the same call from
  inside composition (`NowPlayingWidgetSections.kt:166`), which runs on Main. When phase 2's IO
  decode of a cold cover overlaps with a composition that is still running from phase 1, the main
  thread blocks on the monitor for the rest of the decode. The decode includes a `ContentResolver`
  open into MediaProvider. W12 measured decode plus Palette at 181ms cold.
- A **cold** session (the first change more than about 45s after the previous one) adds the
  WorkManager start-up and a full first composition on Main.

Why it ranks first:

- It runs on the main thread (confirmed above).
- It sleeps in binder calls and on a monitor, which matches `S`.
- It naturally produces **2–3 stalls**: phase 1, phase 2, and the `isPlaying` snapshot.
- It is the one component that A9's placed-versus-removed run already showed costs frames.
- It runs whether or not Now Playing is open, and whether playback is on or paused.

**In the trace:**

- main-thread `S` slices under `binder transaction`, with an AIDL name like
  `AIDL::java::IAppWidgetService::updateAppWidgetIds::server` or `getAppWidgetOptions` on the
  `system_server` side;
- `Lock contention on a monitor lock (owner tid: N)` slices (`dalvik` category), where tid N is a
  `DefaultDispatcher-worker` thread;
- `Choreographer#doFrame` gaps that line up with those slices.

### 2. Media3's session and notification fan-out on the main thread (MEDIUM-HIGH)

ExoPlayer's application looper is Main, because `PlaybackService.onCreate` builds it with no
`setLooper`. On each transition, the `MediaSession` does two things on that looper:

- It updates the platform session through the legacy stub: `setMetadata` (including the artwork
  bitmap from its `BitmapLoader`) and `setPlaybackState`. Both are binder calls into
  `system_server`'s `MediaSessionService`.
- It rebuilds the media notification and posts it with `NotificationManager.notify` or
  `startForeground`. These are also binder calls into `system_server`, and they carry the artwork.

The session also dispatches to the in-process `MediaController`. That is not IPC, but it is more
work posted to the same looper. None of this has app-level trace slices, so the #108 `atrace` would
show it only as `S`. SystemUI (the shade and lock-screen media player) then redraws in its own
process and competes for CPU and GPU.

**In the trace:** main-thread `binder transaction` slices whose server side is `system_server`,
with AIDL names on `ISession` or `INotificationManager`. Watch the server-side duration: a long one
means lock contention inside `system_server`, not in the app.

### 3. What PlayerRepositoryImpl still does on the main thread per transition (LOW for the sleep, cheap to fix)

- **`onIsPlayingChanged` still calls `persistCurrentState()` with the default
  `includeQueueIds = true`** (`PlayerRepositoryImpl.kt:86`), and so do shuffle and repeat
  (`:183`, `:210`). A skip during playback usually passes through a brief `BUFFERING`, which fires
  `onIsPlayingChanged(false)` and then `(true)`. That is **two full 1,329-item `joinToString`s of
  the queue ids**, plus two DataStore writes of a roughly 10KB string. A10 fixed the transition
  path and missed this one. The queue mutators already persist their own ids (see the comment at
  `:107-114`), so this path does not need to.
- `syncNeighbourIndices()` calls `upNextCount()`, which walks the whole timeline in play order,
  1,329 `getNextWindowIndex` calls (`:797-814`). That is CPU work, probably under 1ms.
- There are **two new Room observers** per transition: `getSongById(...).collect` (`:125`) and
  `PlayerViewModel.currentSongRating`'s `flatMapLatest`. Their queries run off Main.

This is all **busy** time, not sleep, so it cannot explain `S`. It is on the list because it is on
the frame budget, and because the DataStore writes share the IO dispatcher that suspect 1's
phase-2 decode needs. A slow IO pool lengthens how long the monitor in suspect 1 is held.

**In the trace:** main-thread `Running` time under `onIsPlayingChanged` (visible with the Phase 1
instrumentation markers), and `DataStore` writes and `fsync` on `DefaultDispatcher` or IO threads.

### 4. The Now Playing deck's own composition (LOW for the sleep)

A deal creates a new `DeckCard` keyed on the new song id, so there is a new `SubcomposeAsyncImage`
and a Coil request for a full-size cover (`NowPlayingGround.kt:68`). There are also three
`rememberCoverSwatch` callers (Now Playing, the mini player, the queue sheet), nine
`animateColorAsState`s, and the title block's slide. All of it is CPU work on Main or RenderThread,
not sleep. It can stretch individual frames, but it cannot make the main thread sleep.

**In the trace:** long `Choreographer#doFrame` slices containing `Compose:recompose` or
subcomposition work, and RenderThread texture uploads.

### 5. RenderThread, GPU or SurfaceFlinger backpressure from other processes (LOW-MEDIUM)

The launcher (Nova) redraws the widget. SystemUI redraws the media controls. Both happen on the
same transition. If our RenderThread blocks in `dequeueBuffer` or on a GPU fence, the next
`syncFrameState` on Main waits for it. The 36.8ms maximum for main-thread slices in #108 argues
against long waits of this kind, but the trace settles it.

**In the trace:** main-thread `S` inside `Choreographer#doFrame` → `draw` → `syncFrameState`, with
RenderThread as the waker. RenderThread itself is in `S` under `dequeueBuffer` or
`waiting for GPU completion`.

### 6. Idle: nothing asked for a frame (a way to classify a sleep, not a suspect)

The main thread may be in `S` inside `nativePollOnce` with no enclosing slice, and the next thing
to wake it is SurfaceFlinger's `app` vsync thread. That means no frame was requested. During a
running `withFrameMillis` loop that should not happen. If it does, the cause is in Compose (the
effect or the frame request), not in anything the thread waits on. #108's 90–290ms effect-dispatch
delay is better explained by the thread being **blocked** (suspects 1 and 2) than idle, and the
trace can tell the two apart.

---

## Approach

### Phase 1: measure (no fix code)

#### 1a. Instrumentation build (throwaway branch `perf/125-trace`)

Two additions, both temporary unless Q1 says otherwise:

1. `<profileable android:shell="true" />` in `app/src/main/AndroidManifest.xml`. This makes sure
   a release build emits app trace sections, and it is what allows Perfetto's `linux.perf`
   callstack sampling.
2. `androidx.tracing` `trace("SP#…") { }` sections (the artifact is already a transitive
   dependency; if it is not on the compile classpath, use `android.os.Trace` instead of adding a
   catalog entry) at these points:
   - `PlayerRepositoryImpl.skipToNext` and `skipToPrevious` (`SP#skip`). This is t0.
   - `playerListener.onMediaItemTransition` and `onIsPlayingChanged` (`SP#repo:transition`,
     `SP#repo:isPlaying`).
   - `PlaybackService.widgetListener`'s callbacks (`SP#svc:widgetListener`).
   - `NowPlayingWidgetUpdater.update`, around each of phase 1 and phase 2 and each `updateAll`
     (`SP#widget:phase1`, `SP#widget:phase2`, `SP#widget:updateAll`).
   - `WidgetArtCache.getOrDecode`: one section for the call, so the time spent waiting for the
     lock is the gap before its body's inner `SP#widgetArt:decode` section starts.
   - `NowPlayingDeckState.runMove` (`SP#deck:runMove`, as an async section covering the whole
     move).
   - `PlayCountTracker.listener.onMediaItemTransition` (`SP#count:transition`).

   Also call Glance's `Tracing.enabled.set(true)` in `SyncPlayerApplication.onCreate` on this
   branch only. That turns on its `GlanceAppWidget::update` async section
   (`AppWidgetUtils.kt:195`).

Build with `.\gradlew.bat assembleRelease`, which is R8 and release-signed or debug-signed per
`app/build.gradle.kts:42`. Install with `adb install -r`, then run
`adb shell cmd package compile -m speed-profile -f com.jpishimwe.syncplayer` to match the A9 run's
compilation state. **Judge nothing on a debug build.**

#### 1b. Device preparation

These steps apply to every capture:

- Use the same device as #108 (S22 Ultra, Android 16). Before starting, record `wm size`,
  `wm density` and the refresh rate (`dumpsys display | grep -i refresh`). For the baseline pass,
  **repeat #108's forced `1080x2400` / `420dpi`** so the numbers are comparable, and reset
  afterwards. The device's native density is 3.5px/dp, not 3.2 (auto memory).
- Use the same queue: the full library, about 1,330 tracks, via Shuffle all, with shuffle **on**
  (#108's condition).
- Before any capture, confirm that SyncPlayer owns the active media session:
  `adb shell dumpsys media_session`, where the top session must be `com.jpishimwe.syncplayer`.
- Put the widget on the Nova home screen for the "placed" cells and remove it for the "removed"
  cells. Confirm with `adb shell dumpsys appwidget | grep -A3 syncplayer`.
- If instrumented tests have run, reinstall and re-grant `READ_MEDIA_AUDIO`, because they
  uninstall the app (auto memory).
- adb from a worktree needs `dangerouslyDisableSandbox` and one command per call (auto memory).

#### 1c. Trace config

Save as `perf/125/track-change.pbtx`. It is a scratch file and is not committed unless Q1 says
otherwise.

```
buffers { size_kb: 131072 fill_policy: RING_BUFFER }
buffers { size_kb: 8192   fill_policy: RING_BUFFER }

data_sources {
  config {
    name: "linux.ftrace"
    target_buffer: 0
    ftrace_config {
      ftrace_events: "sched/sched_switch"
      ftrace_events: "sched/sched_waking"
      ftrace_events: "sched/sched_wakeup"
      ftrace_events: "sched/sched_wakeup_new"
      ftrace_events: "sched/sched_blocked_reason"
      ftrace_events: "sched/sched_process_exit"
      ftrace_events: "sched/sched_process_free"
      ftrace_events: "task/task_newtask"
      ftrace_events: "task/task_rename"
      ftrace_events: "power/cpu_frequency"
      ftrace_events: "power/cpu_idle"
      ftrace_events: "power/suspend_resume"
      ftrace_events: "binder/binder_transaction"
      ftrace_events: "binder/binder_transaction_received"
      ftrace_events: "binder/binder_transaction_alloc_buf"
      ftrace_events: "binder/binder_set_priority"
      ftrace_events: "binder/binder_lock"
      ftrace_events: "binder/binder_locked"
      ftrace_events: "binder/binder_unlock"
      ftrace_events: "ftrace/print"
      atrace_categories: "binder_driver"
      atrace_categories: "aidl"
      atrace_categories: "dalvik"
      atrace_categories: "gfx"
      atrace_categories: "view"
      atrace_categories: "input"
      atrace_categories: "am"
      atrace_categories: "wm"
      atrace_categories: "ss"
      atrace_categories: "res"
      atrace_categories: "sched"
      atrace_categories: "freq"
      atrace_apps: "com.jpishimwe.syncplayer"
      atrace_apps: "com.android.systemui"
      atrace_apps: "com.teslacoilsw.launcher"
      buffer_size_kb: 16384
      drain_period_ms: 250
      symbolize_ksyms: true
    }
  }
}
data_sources {
  config {
    name: "linux.process_stats"
    target_buffer: 1
    process_stats_config { scan_all_processes_on_start: true }
  }
}
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
data_sources {
  config {
    name: "linux.perf"
    perf_event_config {
      timebase { frequency: 1000 }
      callstack_sampling { scope { target_cmdline: "com.jpishimwe.syncplayer" } }
    }
  }
}
duration_ms: 20000
```

What each part is for:

- **`sched_waking`** gives every sleep a waker, and **`sched_blocked_reason`** gives `D`-state
  sleeps their kernel function.
- **`binder_driver`** plus the **`binder/*`** events give binder transaction and reply slices with
  flow arrows between processes. **`aidl`** adds the interface and method names.
- **`dalvik`** gives `Lock contention on …` slices, including the owner's tid.
- **`frametimeline`** gives expected and actual timelines per layer, which is how frames that were
  *never drawn* become visible: as gaps.
- **`linux.perf`** needs the `profileable` build. Drop it if the device refuses it; everything
  else still works.

Capture from Git Bash:

```bash
cat perf/125/track-change.pbtx | adb shell perfetto --txt -c - \
  -o /data/misc/perfetto-traces/tc-<cell>-<n>.perfetto-trace
adb pull /data/misc/perfetto-traces/tc-<cell>-<n>.perfetto-trace perf/125/
```

Start the capture, wait 2s, perform the gesture, then let it run out. Each 20s capture holds one
gesture (see below).

#### 1d. The repro gesture

This is **the original gesture: a finger tap on the on-screen "Skip next" button, with Now
Playing open.** It is not `KEYCODE_MEDIA_NEXT`.

For each capture:

1. Now Playing is open and settled (no animation running), and the current track has been playing
   (or has been paused) for **at least 60s**, so the Glance session from the previous change has
   expired. This is the **cold** condition, and it is the one that matches real listening.
2. Tap "Skip next" once, by finger.
3. Wait 3s. Tap "Skip next" again. This is the **warm** condition: the same session is still
   alive, so it matches the A9 script.
4. Let the capture end.

Each capture therefore holds one cold transition and one warm one. Run **10 captures per cell**,
which gives 10 cold and 10 warm transitions.

A scripted variant, for repeatability: find the button's bounds with
`adb shell uiautomator dump /sdcard/ui.xml`, looking for `content-desc="Skip next"`
(`strings.xml:293`), then use `adb shell input tap <x> <y>`. `input tap` goes through the input
pipeline like a finger does, so it keeps the click path. Use the finger for the baseline, and use
the script only after one finger capture and one scripted capture agree for the same cell.

The condition matrix. Each cell is a separate set of 10 captures.

| Cell | Screen | Playback | Widget |
|---|---|---|---|
| A | Now Playing | playing | placed |
| B | Now Playing | paused | placed |
| C | Now Playing | playing | **removed** |
| D | Now Playing | paused | **removed** |
| E | Home, mini player visible, tap the mini player's next control if it has one, otherwise use the Now Playing gesture then back out | playing | placed |
| F | **no Activity** (app swiped from recents); skip from the media notification | playing | placed |

Cell F is the service-only control. If the main thread still sleeps for about as long there, the
cause is on the service side (suspects 1 and 2) and the UI is exonerated.

#### 1e. Reading the trace

Open each trace in `ui.perfetto.dev`, or use `trace_processor_shell` for batch work. For each
transition, t0 is the `SP#skip` slice. Without the instrumentation build, use the `deliverInputEvent`
slice for `ACTION_UP` on the main thread instead.

**Step 1: find the droughts.** Frames the app did not draw only show up as gaps between frames it
did draw:

```sql
INCLUDE PERFETTO MODULE android.frames.timeline;
WITH app_frames AS (
  SELECT a.ts, a.dur
  FROM actual_frame_timeline_slice a
  JOIN process p USING (upid)
  WHERE p.name = 'com.jpishimwe.syncplayer'
)
SELECT ts AS frame_ts,
       LAG(ts + dur) OVER (ORDER BY ts) AS prev_end,
       (ts - LAG(ts) OVER (ORDER BY ts)) / 1e6 AS gap_ms
FROM app_frames
WHERE ts BETWEEN :t0 AND :t0 + 800e6
ORDER BY ts;
```

A **drought** is any `gap_ms` over 2 vsync periods (33ms at 60Hz, 16.7ms at 120Hz) that falls
inside the deck's running window: `SP#deck:runMove`, or t0 plus 400ms.

**Step 2: explain each drought from the main thread's state.**

```sql
SELECT ts.ts, ts.dur / 1e6 AS ms, ts.state, ts.io_wait, ts.blocked_function,
       wt.name AS waker_thread, wt.tid AS waker_tid, wp.name AS waker_process
FROM thread_state ts
JOIN thread t USING (utid)
JOIN process p USING (upid)
LEFT JOIN thread wt ON wt.utid = ts.waker_utid
LEFT JOIN process wp ON wp.upid = wt.upid
WHERE p.name = 'com.jpishimwe.syncplayer' AND t.is_main_thread = 1
  AND ts.state IN ('S', 'D') AND ts.dur > 4e6
  AND ts.ts BETWEEN :drought_start AND :drought_end
ORDER BY ts.ts;
```

For each sleep, find the deepest main-thread slice enclosing it:

```sql
SELECT s.name, s.depth, s.ts, s.dur / 1e6 AS ms
FROM slice s JOIN thread_track tt ON s.track_id = tt.id
WHERE tt.utid = :main_utid AND s.ts <= :sleep_ts AND s.ts + s.dur >= :sleep_ts + :sleep_dur
ORDER BY s.depth DESC;
```

Classify each sleep by its enclosing slice and its waker:

| Enclosing slice | Waker | Meaning | Suspect |
|---|---|---|---|
| `binder transaction` (with an AIDL name) | a `binder:` thread in `system_server` | synchronous IPC; read the AIDL name and the **server-side** duration | 1 if `IAppWidgetService`, 2 if `ISession` or `INotificationManager` |
| `binder transaction` | a `binder:` thread in `com.android.providers.media*` | a `ContentResolver` open on Main | 1 (a cold `AlbumArt` path) |
| `Lock contention on a monitor lock (owner tid: N)` | tid N in our process | a Java monitor; look up N's name and what it is running | 1 if N is in `WidgetArtCache` |
| `syncFrameState` / `DrawFrame` / `dequeueBuffer` | `RenderThread` | GPU or buffer backpressure | 5 |
| **none** (in `nativePollOnce`) | `surfaceflinger` `app` thread (vsync) | idle; no frame was requested | 6 |
| **none** | one of our `binder:` or `DefaultDispatcher` threads | idle, woken by a posted message; look at what runs next | depends on what runs next |

For every synchronous transaction the app makes during the window, run a binder summary:

```sql
INCLUDE PERFETTO MODULE android.binder;
SELECT aidl_name, server_process, client_ts, client_dur / 1e6 AS client_ms,
       server_dur / 1e6 AS server_ms
FROM android_binder_txns
WHERE client_process = 'com.jpishimwe.syncplayer' AND is_main_thread = 1
  AND client_ts BETWEEN :t0 AND :t0 + 800e6
ORDER BY client_dur DESC;
```

If a column name differs in the Perfetto build you use, run `.schema android_binder_txns` and
adjust.

**Step 3: record.** For each cell, write one table row per transition with these columns:

- cold or warm;
- the number of droughts;
- the longest gap;
- total undrawn ms (the sum over droughts of gap minus one period);
- the dominant class from the table above;
- the top three binder calls by `client_ms`.

Put the tables in [[status]] under #125. Record the baseline **before** any fix branch exists.

#### 1f. Pass/fail threshold

This applies to Phase 3 as well. One transition **passes** if, inside the deck's running window:

- **the longest gap between consecutive app frames is ≤ 33ms.** That is two periods at 60Hz, and
  it is exactly `DECK_MAX_FRAME_STEP_MS`, the point at which that clamp stops engaging; and
- **total undrawn time is ≤ 50ms.**

A **cell passes** if at least 19 of its 20 transitions (10 cold, 10 warm) pass, **and** no
transition has a gap over 66ms. #125 closes when cells A–D pass. E and F are diagnostic.

The baseline is expected to fail by a wide margin, with gaps of 130–290ms. If the baseline
unexpectedly passes all four cells, **stop**. #125 would then be fixed already by A9, A10, #133
or W12, and what is left is the Macrobenchmark (Phase 3) and the `DECK_MAX_FRAME_STEP_MS` decision
(Phase 4).

### Phase 2: fix what the trace attributes

Implement only the fixes for classes that actually showed up. Put each fix on its own branch,
re-run the same cells, and compare against the baseline table.

**Suspect 1, the widget.** Ordered from smallest to largest:

- **1a. Stop decoding under the lock.** `WidgetArtCache` should hold its monitor only for map
  reads and writes, and decode outside it. Two concurrent misses for the same key can both decode;
  that is acceptable, or they can share an in-flight `Deferred` the way `CoverSwatchCache` does.
  After this, composition never waits on IO. This is a small change and comes with a unit test.
- **1b. One `updateAll` per transition, not two.** When the snapshot is built, `nextTitle` is
  already known, and `player.getMediaItemAt(nextIndex).mediaMetadata.artworkUri` is available
  beside it. Pre-warm the **next** track's art (both sizes and the swatch) on IO after each update.
  By the time a skip arrives, phase 2's inputs are cache hits, and W12's split can collapse back
  into a single pass. The split stays as the fallback for a cold cache, for example a random jump
  from the queue sheet.
- **1c. Hold widget work until the transition has passed.** The consumer loop could `delay()` a
  settle period (about the deck's `DECK_DEAL_MS` plus margin, roughly 350ms) after a *transition*
  snapshot before calling `update`. The conflated channel already drops superseded snapshots. The
  widget would lag the app by about 0.35s, which nobody sees while the app is in the foreground,
  and the transition's frames would be free. The cost is that the widget's text lag, which W12
  worked to cut, comes back partly. See Q2.
- **1d. Take composition off Main.** Render the `RemoteViews` with Glance 1.1.1's public
  `GlanceAppWidget.compose(context, id, options, size, state)` (`AppWidgetComposer.kt:46`) on
  `Dispatchers.Default`, and call `AppWidgetManager.updateAppWidget` ourselves from IO. That skips
  the `SessionWorker`, and with it Main, entirely. The widget uses `ActionCallback` classes, not
  lambdas, so the limitation "lambdas only live while the flow runs" does not apply. It is still
  a real rewrite of the widget's update path, it is untested with `SizeMode.Responsive`, and it
  puts #133's ordering guarantee at risk. Do it only if 1a–1c leave a main-thread binder call
  over one frame.

**Suspect 2, the Media3 fan-out.** Ordered from smallest to largest:

- **2a. Bound the artwork bitmap.** Pass `MediaSession.Builder.setBitmapLoader` a
  `DataSourceBitmapLoader` limited to a maximum output dimension (for example 512px; confirm the
  1.11 API), wrapped in `CacheBitmapLoader`. This shrinks the parcels for platform metadata and
  the notification, and the work SystemUI does with them.
- **2b. Give the player and session a non-main application looper**
  (`ExoPlayer.Builder.setLooper(handlerThread.looper)`). Every service-side listener
  (`widgetListener`, `syncAfterPlaybackListener`, `PlayCountTracker`, which polls through
  `serviceScope`) would then have to move to that looper's dispatcher, and the notification path's
  threading would need checking. This is a large change in the most bug-sensitive part of the app.
  Treat it as an open question (Q3), not a default.

**Suspect 3, the repository residue.** This is small and should land whatever the trace shows,
because it is A10's unfinished half. In `onIsPlayingChanged`, `onShuffleModeEnabledChanged` and
`onRepeatModeChanged`, call `persistCurrentState(includeQueueIds = false)`. Every queue mutator
already persists the ids itself (`PlayerRepositoryImpl.kt:107-114`). Add a unit test that fails
if a play/pause writes `PREF_QUEUE_IDS`.

**Suspects 4 and 5.** No fix is planned. If the trace blames either, write it up as a new finding
with its own plan. These are CPU and GPU problems, not the sleep this issue is about.

### Phase 3: a regression guard that can see undrawn frames

`FrameTimingMetric` has the same blind spot as gfxinfo: it summarises frames that were produced.
The benchmark needs a gap metric.

- Add a `TrackChangeBenchmark` to `:baselineprofile`, next to `ScrollBenchmark`. It opens Now
  Playing and taps `By.desc("Skip next")` five times, 3s apart (warm), in each iteration. A cold
  variant would need a 60s wait per iteration, so it stays a manual Phase 1 cell.
- The metric is a custom `TraceMetric` (`@ExperimentalMetricApi`, benchmark 1.5.0). It runs the
  Step 1 SQL on the iteration's trace and reports `trackChangeMaxFrameGapMs` and
  `trackChangeUndrawnMs`. Alongside it, report `FrameTimingMetric` and a `TraceSectionMetric` on
  `SP#deck:runMove`, which needs the `SP#` markers kept (Q1).
- **Known blocker:** `ScrollBenchmark`'s KDoc records that the plugin-generated `benchmarkRelease`
  variant crashes with an R8 `VerifyError` in Media3 (found on AGP 9.0.1). Re-check this on
  AGP 9.3.2 first. If it still crashes, see Q4.

### Phase 4: `DECK_MAX_FRAME_STEP_MS`

The clamp only acts when two consecutive drawn frames are more than 33ms apart. Below that,
`runMove` is exactly the tween (`NowPlayingDeckState.kt:147-168`). If Phase 2 brings every
measured gap to 33ms or less, the clamp is **mathematically inert** on the measured paths.

Removing it saves one `coerceAtMost` call. The hand-stepped clock itself stays either way, because
it also exists so that a move can be **staged during composition**, which is the first reason in
the class KDoc and has nothing to do with #125. See Q5.

---

## Tasks

1. Branch `perf/125-trace` from `origin/main`. Add `profileable` and the `SP#` sections (1a). Run
   `assembleDebug` to confirm the change is small and compiles, then `assembleRelease`. Do not merge.
2. Write `perf/125/track-change.pbtx` (1c). Do one dry-run capture and check that the binder flows,
   AIDL names, `Lock contention` slices and frametimeline all appear. If the device rejects
   `linux.perf`, remove it and note that.
3. Baseline: cells A–F, 10 captures each (1b, 1d). Analyse them (1e) and record the tables in
   [[status]] under #125. **This is a checkpoint: stop and report before starting Phase 2.**
4. Suspect 3's fix, on its own branch, with a unit test, and the four gates.
5. For each class the baseline attributes: the fix branch from Phase 2, re-measured on the
   affected cells, with the four gates.
6. Re-run cells A–D on the merged result against the threshold (1f).
7. Phase 3: `TrackChangeBenchmark`. First re-check the `benchmarkRelease` crash on AGP 9.3.2.
8. Phase 4: decide on `DECK_MAX_FRAME_STEP_MS` (Q5) and update its KDoc and
   `NowPlayingDeckState`'s KDoc to match what was measured.
9. Docs: a design doc `track-change-jank-design.md`; the #125 entries in [[status]] and
   [[daily-driver-roadmap]] (A9's "did not reproduce" paragraph needs the gfxinfo blind-spot
   correction); and CLAUDE.md's Known defects item 2.

## Dependencies

No new libraries. `androidx.tracing` and `android.os.Trace` are already available. Benchmark
1.5.0 and UIAutomator 2.4.0 are in the catalog. On the host, you need Perfetto's UI or
`trace_processor_shell`. On the device, you need Android 16's `perfetto`, which is present.

---

## Open questions

**Q1. Does the instrumentation stay?** The options:

- (a) Everything is throwaway: `profileable` and every `SP#` section live only on
  `perf/125-trace`.
- (b) Keep `<profileable android:shell="true"/>` on `main`, and keep only the three or four `SP#`
  markers that the Macrobenchmark's `TraceSectionMetric` and the gap-window SQL need (`SP#skip`,
  `SP#deck:runMove`).
- (c) Keep everything.

**Recommendation: (b).** `profileable` has no effect on users (only the shell can profile, and
Google recommends it for release builds). Without it, every future release-build trace needs a
special build first, which is how #108 ended up with `atrace` alone. The markers are what make
Phase 3's metric windowed rather than guessed. The rest is noise to maintain.

**Decided 2026-09-28: (b).**

**Q2. If the widget is attributed, which fix shape?** The options:

- (a) 1a + 1b: decode outside the lock, and pre-warm the next track so there is one `updateAll`
  per transition.
- (b) Also 1c: a settle delay of about 350ms before widget updates that follow a transition.
- (c) 1d: take Glance composition off Main through `GlanceAppWidget.compose()`.

**Recommendation: (a) first, re-measure, and add (b) only if phase 1's own binder calls still land
in the deal window.** (a) costs nothing in widget freshness. (b) partly undoes W12's latency work,
although only while the app is in the foreground, where nobody is looking at the widget. (c) is a
rewrite of the widget's update path, and it risks #133's ordering fix. Keep it in reserve.

**Q3. If the Media3 fan-out is attributed beyond what 2a fixes, do we move the player off
Main?** The options:

- (a) No. Accept the rest and rely on 2a.
- (b) Give ExoPlayer and the `MediaSession` a dedicated application looper, and re-thread the
  service listeners.
- (c) Only (b)'s notification half, if Media3 1.11 allows the notification to update off the
  session's looper.

**Recommendation: decide after the trace.** If the `ISession` and `INotificationManager` calls sum
to under one frame after 2a, choose (a). Otherwise (b) needs its own plan, because it re-threads
`PlayCountTracker`, the one writer of the number this app exists to sync, and the #134
double-count history argues for doing that deliberately.

**Q4. If `benchmarkRelease` still crashes on AGP 9.3.2, how do we get the regression guard?** The
options:

- (a) Point the Macrobenchmark at the real `release` build, installed separately. Macrobenchmark
  measures by package name, and with Q1(b)'s `profileable` it gets full traces.
- (b) Park Phase 3 until the R8 bug is fixed.
- (c) Replace the guard with a scripted Perfetto run (the Phase 1 recipe as a script) that is
  documented and run by hand before each release.

**Recommendation: (a).** It measures what ships, which is the point of the #125 acceptance. (c)
is the fallback if the benchmark harness refuses a target that is not its own variant.

**Decided 2026-09-28: (a), with (c) as the fallback.**

**Q5. `DECK_MAX_FRAME_STEP_MS` after the fix.** The options:

- (a) Remove the clamp: `elapsed += frame - lastFrame`.
- (b) Keep it as a guard, and correct its KDoc and `runMove`'s to say #125 is fixed, that the
  clamp no longer engages on measured paths, and that it remains for stalls that are not ours
  (GC, a thermal throttle, another app).
- (c) Keep it and change nothing.

**Recommendation: (b).** Below 33ms it is the tween exactly, so keeping it has no visible cost. A
stall that is not ours would otherwise make the card teleport again, and that is the defect #108
was about. The KDoc currently explains the constant with a defect that would no longer exist, and
that is worth fixing.

**Decided 2026-09-28: (b).** Q2 and Q3 are deliberately left open until the Phase 1 trace
attributes the stalls.

---

## Verification

- Phase 1 produces a baseline table for cells A–F, recorded in [[status]], in which every drought
  is classified by its waker. #125's first acceptance box is met when every drought over 33ms in
  cells A–D has a named waker.
- Each Phase 2 branch comes with a before/after table on the cells it targets, and the four gates:
  `.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`.
- Closing #125 requires cells A–D to pass the threshold in 1f on a **release** build, by finger,
  both cold and warm.
- Phase 3's benchmark runs, and it reports a `trackChangeMaxFrameGapMs` consistent with the
  Phase 1 re-run.
- Device regressions to re-check after any widget change:
  - the widget follows 10 skips and 6 pause/play cycles (#133's protocol);
  - the widget shows the current track's art after a skip (A9's check);
  - the widget's title lags the app by no more than it did after W12.
