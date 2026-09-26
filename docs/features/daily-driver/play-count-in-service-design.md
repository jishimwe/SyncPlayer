---
type: design
feature: play-count-in-service
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/play-count-in-service
---

# #131 — count plays where playback happens, not where the UI is — Design

## Overview

Play counting moved from `PlayerRepositoryImpl`'s 500ms position tick (which only exists while an
Activity holds the singleton initialized) to a new `service/PlayCountTracker.kt`, attached directly
to the `ExoPlayer` in `PlaybackService.onCreate()`. `PlayerRepositoryImpl` no longer counts
anything -- there is exactly one writer, for exactly as long as playback actually runs, with or
without an Activity. The threshold rule (`min(150s, 70% of duration)`) is unchanged; it now lives
in a pure, tested `PlayCountPolicy` object instead of being inlined in the tick.

## What was built

- `service/PlayCountTracker.kt`:
  - `PlayCountPolicy` (pure): `threshold(durationMs): Long?` (`null` = never counts),
    `onTransition(position, durationMs): State` (the armed/counted seed on landing on an item --
    an ordinary start, a repeat-one loop, or a restore at an arbitrary position), and
    `step(state, position, durationMs): Pair<State, Boolean>` (one 500ms tick: arms below the
    threshold, counts once when armed and crossing).
  - `PlayCountTracker`: a `Player.Listener` plus a 500ms poll while `isPlaying`. `attach(player,
    tickScope)` / `detach()`, both idempotent. Polling reads `Player.currentPosition` /
    `Player.duration` on `tickScope` (the service's `serviceScope`, the player's own looper); the
    actual count (`incrementPlayCount` + `recordListeningEvent`, still paired, still in that
    order) is launched on `@ApplicationScope` (`writeScope`), so a count taken right as the service
    tears down isn't cut off mid-write.
- `service/PlaybackService.kt`: `@Inject lateinit var playCountTracker: PlayCountTracker`,
  `attach(player, serviceScope)` right after the existing listeners in `onCreate()`, `detach()`
  first in `onDestroy()`. +6 lines.
- `data/PlayerRepositoryImpl.kt`: removed `hasCountedCurrentSong`, `currentSongStartPosition`, and
  the count block inside `startPositionUpdates()` -- all in the same commit as the service wiring,
  so no build ever has zero or two writers. The `release()` comment that used to describe "the
  500ms position tick (and the play-count increment inside it)" is retargeted; the tick still
  exists (for UI position and the ~5s position persist, #90), it just no longer counts anything.
  -20 lines.
- Tests: `PlayCountPolicyTest` (9, pure) and `PlayCountTrackerTest` (7, MockK `Player` with its
  listener captured via a `slot` so callbacks can be driven directly, a relaxed `SongRepository`).
  `PlayerRepositoryImplReleaseTest`'s stale "already covered by ..." comment (it wasn't -- that
  file never mentioned `incrementPlayCount`) is retargeted to what the test now actually asserts:
  the repository never counts a play, tick running or not, even past the threshold.

## Design decisions

- **`State` is stateless per attach, not persisted.** Matches the plan's resolution of open
  question 3: the `armed` rule alone (not a persisted "counted" marker) fixes the common restore
  case -- a resume that lands past the threshold was never observed below it, so it's never armed,
  so it doesn't recount. The one rare residual (count, seek back, process dies, resume, cross
  again -- double count) is accepted, per the plan.
- **The reset keys on the transition *event*, not on whether the media id changed.** `onTransition`
  runs on every `onMediaItemTransition` callback regardless of reason, so `REPEAT_MODE_ONE` counts
  every loop and a duplicate queue row (same song id, different queue slot) counts on its own turn
  -- both would silently under-count if the reset compared media ids instead.
  `PlayCountTrackerTest`'s REPEAT case pins this.
- **`threshold()` returns `Long?`, not a sentinel `Long`.** `null` for "an unknown/non-positive
  duration never counts" reads directly at each call site instead of a magic number, and the
  non-null branch of `step()`/`onTransition()` never has to reason about what "unreachable"
  numerically means.
- **Restart/skip-back does not re-arm a second count** (open question 1, resolved (a) in the
  plan): a seek within the same item fires no `onMediaItemTransition`, so `PlayCountTracker` never
  calls `onTransition` for it, and `state.counted` survives untouched. This matches today's
  behaviour exactly; changing it is explicitly out of scope.
- **Position-crossing, not listened-time** (open question 2, resolved (a)): unchanged from today.
  A forward seek past the threshold still counts, matching `PlayerRepositoryImpl`'s prior
  behaviour.

## Known gaps

- The device acceptance pass in the plan's Verification section (swipe-away recount, no-Activity
  Bluetooth/Auto start, resume-past-threshold, repeat-one, skip-back, History) has not run --
  needs a physical device.
- The two-device round-trip for #94 box 1 (and S1/#127's own outstanding two-device requirement)
  has not run -- also needs two physical devices on release builds, per the plan.
- The rare double-count residual from open question 3(a) is accepted, not fixed, per the plan.
