---
type: plan
feature: play-count-in-service
status: planned
tags:
  - type/plan
  - status/planned
  - feature/play-count-in-service
---

# #131 — count plays where playback happens, not where the UI is

Part of [[daily-driver-roadmap]]. Unblocks #94's box 1 ([[background-sync-plan]]). Follows G4/#134.

## Context

`incrementPlayCount` has exactly one call site: the 500ms position tick in
`PlayerRepositoryImpl.startPositionUpdates()` (`data/PlayerRepositoryImpl.kt:258-301`, the count at
`:284-300`). That tick reads a `MediaController`, which exists only after the activity-scoped
`PlayerViewModel` calls `initialize()`.

**What G4 changed.** #134 (fixed 2026-09-13) made `PlayerRepository` a `@Singleton`
(`di/AppModule.kt:44-50`) and gave it `release()` (`PlayerRepositoryImpl.kt:341-349`), which
`PlayerViewModel.onCleared()` calls (`ui/player/PlayerViewModel.kt:222-225`). #131's device
comment (2026-09-11) found that swiping the Activity away *did* still count. It counted only
because the repository leaked, and that leak was the G4 bug. With G4 fixed, the tick dies with the
ViewModel. So **case (b), Activity swiped away mid-play, is uncounted again, by construction**. It
has not been re-measured since G4. Every no-Activity path (Android Auto, a Bluetooth button, the
widget's cold-start resume through `WidgetPlaybackCommands` / `onPlaybackResumption` at
`service/PlaybackLibrarySessionCallback.kt:96`) has never counted.

G4 made a single owner possible: there is now exactly one repository tick, and it stops. This plan
moves the count to the one component that lives exactly as long as playback does: the service's
`ExoPlayer`.

Two more findings from reading the code:

- **The counting logic has no test.** `PlayerRepositoryImplReleaseTest.kt:152-154` says it is
  "already covered by PlayerRepositoryImplPositionPersistTest", but that file never mentions
  `incrementPlayCount`. The only assertion is the `exactly = 0` one at `:171`.
- **A restore can count a play twice today.** `restorePlayerState()` → `restoreSavedState()` seeks
  to the saved index and position (`PlayerRepositoryImpl.kt:613-667`), and that seek is a
  transition, so `hasCountedCurrentSong` resets (`:97`). If the saved position is past the
  threshold, the first tick after play counts the track again, even though the previous process
  already counted it. The service's cold-resume path has the same exposure.

## Scope

**Included:** a `PlayCountTracker` driven by the service's `ExoPlayer`. Remove counting from
`PlayerRepositoryImpl`. Move the threshold rule into one tested place. Unit tests. A device pass
for all of #131's acceptance criteria. The two-device run for #94 box 1.

**Excluded:**
- Changing *what* counts as a play (see Open questions 1–2; the default is today's rule, unchanged).
- The `restorePlayerState()` seek that runs even when the service is already playing (noted below;
  file it separately if it reproduces).
- `ConflictResolver`'s max-wins on `playCount` (`data/sync/ConflictResolver.kt:29`). It loses a play
  when two devices both play the same song between syncs. That is a known sync-model limit, not a
  capture bug.
- `PlaybackService.kt` is 333 lines: over the cap, with no recorded exception. This plan adds about
  8 lines to it and puts the logic in a new file. It does not split the service.

## Approach

### Where it lives, and why

A new `service/PlayCountTracker.kt`, a `Player.Listener` attached to the `ExoPlayer` in
`PlaybackService.onCreate()` next to `widgetListener` and `syncAfterPlaybackListener`
(`service/PlaybackService.kt:91-92`), and detached in `onDestroy()` (`:323`).

- The `ExoPlayer` is the one object that exists whenever audio plays: with or without an Activity,
  from Auto, Bluetooth, the widget or the app. The session and the notification already hang off it.
- The service already follows this pattern for the same reason: `persistPlaybackPosition()`
  (`:193-254`) moved there because "PlayerRepositoryImpl … only exists while the app's UI does".
- A separate class, not more code in the service: the service is already over the cap, and a class
  whose inputs are a `Player` and a `SongRepository` can be unit-tested with MockK. The service
  cannot.
- Hilt: `PlayCountTracker @Inject constructor(songRepository: SongRepository,
  @ApplicationScope writeScope: CoroutineScope)`, injected into the service as a field. `SongRepository`
  is already `@Singleton` (`AppModule.kt:40-42`). `@ApplicationScope` exists (`di/SyncModule.kt:29,
  51-52`).

**Rejected alternative: ExoPlayer `PlayerMessage` at the threshold position.** It needs no poll, but
its delivery rules on seeks past the position and on repeat are subtle, and it needs the duration
before it can be scheduled. A tick keeps today's semantics exactly, and it can be tested with a
virtual clock.

### The threshold rule, preserved

`PlayCountPolicy` is a small pure object in the same file. It holds the rule that
`PlayerRepositoryImpl.kt:285-287` states today:

```
threshold(durationMs) = min(150_000, durationMs * 70 / 100)   // <= 0 (unknown duration) → never counts
```

The tracker polls `player.currentPosition` / `player.duration` every 500ms **only while
`isPlaying`**. It starts and stops the poll from `onIsPlayingChanged`, the same cadence and the same
reads as today. Polling runs on `serviceScope` (Main, which is the player's application looper, so
reads are on the right thread). **Writes go to `writeScope`**, so a count taken just before
`onDestroy` cancels `serviceScope` is not cut off mid-write.

### Exactly once, per play

The tracker keeps state for one item: `counted: Boolean` and `armed: Boolean`.

| Event | Effect |
|---|---|
| `onMediaItemTransition` (any reason, **including `REPEAT`**) | `counted = false`. `armed = (currentPosition < threshold)`, or `true` if the duration is still unknown and the position is 0 |
| Tick with `position < threshold` | `armed = true` |
| Tick with `armed && !counted && position >= threshold` | `counted = true`, then write, in that order and synchronously on Main, before launching the write |
| Seek within the same item (`onPositionDiscontinuity`, restart, skip-back past 3s) | no reset. `counted` stays as it is |

What that gives:

- **Service vs repository:** the repository stops counting in the same commit (Tasks 2), so there is
  one writer. That is the G4 lesson: never two owners, not even for a single release.
- **Service restart / a second tracker:** there is one `PlaybackService` per process and one tracker
  per service. The state dies with the service, which the `armed` rule makes safe.
- **Queue restore on process restart** (the double count above): the restore lands at a saved
  position ≥ threshold, so `armed = false` and nothing is counted. A resume from below the threshold
  arms, then counts on crossing. Residual: a track counted, then sought back below the threshold,
  then the process dies, then it is resumed and crosses again, counts twice. Open question 3 covers it.
- **Repeat-one:** Media3 fires `onMediaItemTransition(REPEAT)` on every loop, so each loop counts.
  This matches today, since the reset at `PlayerRepositoryImpl.kt:97` is the same trigger. The reset
  must key on the *event*, not on a mediaId change, or repeat-one and duplicate queue rows would
  under-count.
- **Seek forward past the threshold:** the item is armed (it was observed below), so it counts on the
  next tick. This matches today.
- **Skip-back / restart** (`PlayerViewModel.kt:35-37`, a seek to 0 on the same item): no transition,
  so no second count. This matches today. See Open question 1.
- **Song id:** `currentMediaItem.mediaId.toLongOrNull()`. App-built items (`model/Song.kt:143`) and
  Auto items (`service/MediaBrowseTree.kt:217`) both carry the song id. Browsable nodes are never
  playable. A non-numeric id is skipped with a `logW`, never a crash.

### `recordListeningEvent` and History

These stay paired with the increment, in one `writeScope.launch`, in today's order
(`incrementPlayCount` then `recordListeningEvent`, `PlayerRepositoryImpl.kt:294-295`). History
(`getRecentlyPlayed*`, `data/SongRepositoryImpl.kt:74,114-118`) and Now Playing's live `playCount`
(the `getSongById` collector, `PlayerRepositoryImpl.kt:111-127`) both read Room flows, so they
update whichever process component wrote the row. No UI change is needed. The two writes are still
not in one transaction. That is as today; a `recordPlay()` with `withTransaction` is a possible
follow-up, not part of this plan.

### Interaction with WorkManager sync (#94)

No change to `SyncScheduler`. `incrementPlayCount` stamps `lastModified` (`data/local/SongDao.kt:189-202`),
and `recordListeningEvent` inserts a history row. Both are what `hasPendingChanges()` looks for
(`data/sync/SyncOrchestrator.kt:134-139`). The service's `syncAfterPlaybackListener` enqueues
`syncAfterPlayback()` on pause/`ENDED` (`PlaybackService.kt:260-269`). The count happens at 70%,
long before either event, and the worker runs later under a network constraint, so the write has
landed before the worker checks for pending changes. The periodic sync is the backstop. This closes
the *capture* half of box 1. #94 already shipped the *transport* half.

### What `PlayerRepositoryImpl` keeps

The tick stays for UI position and for the ~5s position persist (#90). **It loses:** the count block
(`:284-300`), `hasCountedCurrentSong` and its reset (`:71`, `:97`), and `currentSongStartPosition`
(`:70`, `:98`, `:289`). That field is written but never read. The `songRepository` dependency
stays, for `getSongById` and `getSongsByIds`. This removes about 20 lines from the file under the
CLAUDE.md 300-line exception, and does not change the reasoning behind the exception. Update the
`PlayerRepository.release()` KDoc (`data/PlayerRepository.kt:13-23`), which describes the tick as
carrying the play count.

## Tasks

1. **`service/PlayCountTracker.kt`** — `PlayCountPolicy` (pure: `threshold()`, and a
   `step(state, position, duration) → (state, shouldCount)`), plus the `PlayCountTracker` listener.
   It exposes `attach(player, tickScope)` and `detach()`. `detach` cancels the poll and removes the
   listener. It is idempotent. `assembleDebug`.
2. **Remove counting from `PlayerRepositoryImpl`** — the lines listed above, in the **same commit**
   as Task 3, so that no build ever has zero or two owners.
3. **Wire into `PlaybackService`** — `@Inject lateinit var playCountTracker`, `attach(player,
   serviceScope)` after `:92`, and `detach()` first in `onDestroy()`. `assembleDebug`.
4. **Tests** (below). Retarget `PlayerRepositoryImplReleaseTest.kt:140-172`: the stale "covered by"
   comment goes. Keep the `exactly = 0` assertion, now as "the repository never counts, even past
   the threshold".
5. **Docs** — `docs/features/daily-driver/play-count-in-service-design.md` after implementation.
   Update the #131 and #94 box 1 status in [[daily-driver-roadmap]] and [[status]].

## Verification

### Unit tests (JUnit 5, MockK, `runTest` + `StandardTestDispatcher`; the whole suite, since `--tests` does not filter)

`PlayCountPolicyTest` (pure):
- threshold: 3-min song → 126s. 10-min song → 150s cap. Duration ≤ 0 → never.
- crossing from below counts once. Further ticks past the threshold do not count again.
- starting at or past the threshold (a restore) does not count. Starting below, then crossing, does.
- seeking forward from below to past the threshold counts. Seeking back below after a count does
  not re-arm a second count.

`PlayCountTrackerTest` (MockK `Player`, listener captured with a `slot`, a relaxed `SongRepository`):
- plays past the threshold → `incrementPlayCount(id)` and `recordListeningEvent(id)` exactly once each.
- `onMediaItemTransition(REPEAT)` on the same mediaId, then crossing again → exactly twice.
- a transition to a new item resets the state. Two items, each crossed → one count per id.
- paused (`isPlaying=false`) → no tick. Virtual time advances and there are no reads and no writes.
- `detach()` → no further counts. Calling `detach()` twice is safe.
- a non-numeric mediaId → no write, no throw.
- `writeScope` is independent: cancelling the tick scope after the count still lets the write finish.

`PlayerRepositoryImpl*` suites: still green, plus the retargeted "never counts" guard.
Expect roughly +14 unit tests on 510.

### The four gates

`.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`

### Device acceptance (S22 Ultra; use a **release build** for the sync steps, per S1)

Read the count with `adb shell run-as com.jpishimwe.syncplayer sqlite3 databases/<db> "select
playCount from songs where id=N"`, or read it off the Song Info sheet.

1. **App open** — play a track to the threshold → `playCount +1` exactly. Wait past the end, and
   check again → still +1 (#131 box 3 / G4 box 1).
2. **Activity swiped away** mid-play before the threshold → the track crosses the threshold with no
   Activity → +1. Also confirm this case gives **+0 on today's `main`** first, to record G4's
   regression.
3. **No Activity ever** — force-stop, then start playback with a Bluetooth headset's play button (or
   Android Auto / DHU) → +1 (#131 box 2). The widget's play button is the fallback: it cold-starts
   through `onPlaybackResumption`.
4. **Resume past the threshold** — play to 80% (counted), kill the process (`am kill` after
   stopping the service, or reboot), resume from the widget → still +1 total, not +2.
5. **Repeat-one** — two loops → +2. **Skip-back restart** after the threshold → no extra count.
6. **History** — each counted play shows once in the History tab.

### #94 box 1 — two devices (release builds, same account, song present on both)

1. On both devices, sync, then note song X's `playCount` (they should match after sync).
2. Device A: force-stop the app. Play X with **no Activity** (step 3 above) past the threshold,
   then pause. This enqueues `syncAfterPlayback`. Check that it ran:
   `adb shell dumpsys jobscheduler | grep -i syncplayer`, or the `SyncWorker` log.
3. Do not open the app on A. On device B, open the app (a resume sync), or wait for the periodic job.
4. B's `playCount` for X is +1, and the History tab shows the event. Play X **only on A** during this
   test: max-wins would hide a concurrent play on B.
5. Tick #94 box 1 and #131's boxes. Record this in [[status]]. This run also serves as S1's (#127)
   two-device round-trip.

## Open questions

1. **Does restarting the current track count as a new play?** Today, skip-back past 3s, or a seek
   to 0, does not count again until the item changes.
   (a) Keep that. (b) Re-arm when the position goes back below some floor (e.g. <10% of the
   threshold) after a count, so a deliberate replay counts.
   *Recommend (a)*: it is today's behaviour, and changing play-count semantics belongs in its own
   issue.
   **Resolved 2026-09-26: (a)** — a restart does not count again until the item changes.
2. **Position-crossing or listened-time?** Today a seek past 70% counts, so skimming a track counts
   it.
   (a) Keep position crossing. (b) Accumulate the milliseconds actually played and count at the
   threshold, so seeks never manufacture a play.
   *Recommend (a)* for this change. (b) is a behavioural change that affects parity with MusicBee's
   counts once Phase 8 syncs with it, and deserves its own decision.
   **Resolved 2026-09-26: (a)** — position crossing stays; listened-time is out of scope here.
3. **How far to go on restore double counts?**
   (a) The stateless `armed` rule: it fixes the common case (resume past the threshold), and leaves
   one rare residual (counted, sought back, process died, resumed and crossed again).
   (b) Also persist a "counted" marker (queue-item id) through `SavedPlaybackSessionWriter`, which
   closes the residual, at the cost of another DataStore key and one more restore path to keep in
   step.
   *Recommend (a)*.
   **Resolved 2026-09-26: (a)** — the stateless `armed` rule only; the rare residual is accepted.
