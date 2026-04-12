---
type: plan
feature: state-restoration
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/state-restoration
---

# State Restoration — Plan

## Context

After process death and relaunch the app loses player state (queue index, playback position, repeat mode, shuffle) and the selected library tab. This plan uses `SavedStateHandle` in `PlayerViewModel` and `LibraryViewModel` to survive process death and restore exactly where the user left off, paused at the saved position.

The Glance widget is already implemented: `NowPlayingWidget` reads from `PreferencesGlanceStateDefinition` (DataStore), and `PlaybackService.widgetListener` drives writes via `NowPlayingWidgetUpdater`. That path satisfies the spec with no changes needed.

## Scope

**Included:**
- `PlayerViewModel`: persist queue IDs (`LongArray`), current queue index (`Int`), playback position (`Long`), repeat mode (`Int` ordinal), shuffle (`Boolean`) via `SavedStateHandle`; write on every `playbackState` emission
- `LibraryViewModel`: persist selected tab ordinal (`Int`) via `SavedStateHandle`; initialize from saved ordinal; write in `selectTab()`
- `PlayerRepository` interface: new `suspend fun restoreSavedState(queueIndex, positionMs, repeatMode, shuffleEnabled)` that seeks without playing
- `PlayerRepositoryImpl`: implement `restoreSavedState()` — `seekTo(queueIndex, positionMs)`, apply repeat/shuffle, no `play()`; guard `restoreQueue()` so it skips when the service is already alive with media items
- `NavGraph`: replace `var selectedTab by rememberSaveable { mutableStateOf(LibraryTab.SONGS) }` with `libraryViewModel.selectedTab.collectAsStateWithLifecycle()`; route tab-change events to `libraryViewModel.selectTab()`
- Unit tests for both ViewModels covering save + restore paths

**Excluded:**
- Widget code changes — already implemented
- Auto-play on restore — spec forbids it
- Playlist ID restoration — ephemeral, not part of playback state
- Search query restoration — not requested
- Seek history or listening-history restoration

## Approach

### Why the current `rememberSaveable` doesn't survive process death

`LibraryTab` is an enum. `rememberSaveable` without a custom `Saver` uses the default `Bundle` codec, which only handles primitives, Strings, and `Parcelable`. A raw enum is none of these, so the saved state is silently dropped on process death. Moving ownership to `SavedStateHandle` (storing `tab.ordinal` as `Int`) fixes this.

### Why not store full Songs in SavedStateHandle

Bundle size is limited (~500 KB). Full `Song` objects include file paths, artwork URIs, and metadata. The queue can be hundreds of items. The queue is already persisted in Room (`QueueDao`), which survives both system kills and force-kills via its database file. `SavedStateHandle` stores only the song IDs (`LongArray`) for queue-integrity validation and the playback cursor (index + position + modes) for position restoration.

### Guard against clobbering a live service

`PlaybackService` is a foreground `MediaLibraryService`. When the system kills the app process for memory but the service survives (it has a notification), the new app process reconnects to the **running** service via `MediaController`. The service's `ExoPlayer` already holds the correct queue, position, repeat mode, and shuffle.

Currently `restoreQueue()` unconditionally calls `clearMediaItems()` + `addMediaItems()` + `seekToDefaultPosition(0)`, which would **stop live playback** and reset the position. To fix this, `restoreQueue()` will check `mediaController?.mediaItemCount` first and skip restoration if the controller already has items (meaning the service is alive). Similarly, `restoreSavedState()` in `PlayerViewModel` will be skipped when the service was already running, because the `SavedStateHandle` position is stale relative to a service that kept playing after `onSaveInstanceState`.

### Restore sequence (cold start — service also killed)

1. `initialize()` connects `MediaController`, calls `restoreQueue()`. Since `mediaItemCount == 0`, `restoreQueue()` loads the queue from Room, adds items, calls `prepare()`, and seeks to the `startIndex` argument (defaults to 0).
2. After `initialize()` returns, `PlayerViewModel` checks `SavedStateHandle` for `KEY_QUEUE_INDEX`. If present and ≥ 0, it validates the saved queue IDs against the IDs loaded from Room. If they match, it calls `playerRepository.restoreSavedState(index, positionMs, repeatMode, shuffleEnabled)`, which seeks to the saved position and applies modes. If they don't match (queue changed while app was dead), it skips position restoration and stays at index 0.
3. No `play()` is called at any point — the player stays paused.

### Queue ID validation

The `LongArray` of queue song IDs stored in `SavedStateHandle` serves as a checksum. On restore, it is compared against the IDs from Room's `QueueDao`. If they match (same IDs in the same order), the saved index and position are safe to apply. If they differ — e.g. sync added songs from another device, or a database migration reset the queue — position restoration is skipped to avoid seeking into the wrong song.

### SavedStateHandle write frequency

`SavedStateHandle` is written on every `playerRepository.playbackState` emission (~500ms while playing due to the position poll). This is safe: `SavedStateHandle` is an in-memory `Map`; serialization to `Bundle` only happens when the system calls `onSaveInstanceState` (activity backgrounded, system-initiated kill). The 500ms writes ensure the saved position is as current as possible when the system does snapshot state.

### Widget (no change)

| | Current | Spec requirement |
|---|---|---|
| Widget reads from | `PreferencesGlanceStateDefinition` (DataStore) | DataStore |
| Update trigger | `PlaybackService.widgetListener` on `onIsPlayingChanged`, `onMediaItemTransition`, `onPlaybackStateChanged` | Whenever player state changes |
| ViewModel sharing | None — updated from service layer | "Does not share ViewModel" |

No code changes needed for the widget.

## Tasks

### Layer 1 — No dependency changes
`SavedStateHandle` is part of `lifecycle-viewmodel`, which is already in the version catalog as `lifecycle`. Nothing to add.

### Layer 2 — PlayerRepository interface + impl
**Files:**
- `app/src/main/java/com/jpishimwe/syncplayer/data/PlayerRepository.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/data/PlayerRepositoryImpl.kt`

Add to interface:
```kotlin
suspend fun restoreSavedState(
    queueIndex: Int,
    positionMs: Long,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
)
```

Implement in `PlayerRepositoryImpl`:
```kotlin
override suspend fun restoreSavedState(
    queueIndex: Int,
    positionMs: Long,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
) {
    val controller = mediaController ?: return
    controller.repeatMode = when (repeatMode) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    }
    controller.shuffleModeEnabled = shuffleEnabled
    if (queueIndex in 0 until controller.mediaItemCount) {
        controller.seekTo(queueIndex, positionMs)
    }
}
```

Guard `restoreQueue()` to skip when the service is already alive:
```kotlin
private suspend fun restoreQueue() {
    if ((mediaController?.mediaItemCount ?: 0) > 0) return   // service alive — don't clobber
    // ... existing Room-based restore logic ...
}
```

Build check: `assembleDebug`

### Layer 3 — PlayerViewModel
**File:** `app/src/main/java/com/jpishimwe/syncplayer/ui/player/PlayerViewModel.kt`

Add `savedStateHandle: SavedStateHandle` constructor param.

Constants:
```kotlin
private companion object {
    const val KEY_QUEUE_IDS   = "player_queue_ids"
    const val KEY_QUEUE_INDEX = "player_queue_index"
    const val KEY_POSITION    = "player_position"
    const val KEY_REPEAT_MODE = "player_repeat_mode"
    const val KEY_SHUFFLE     = "player_shuffle"
}
```

In `init`:
1. Launch coroutine: `initialize()` → check `KEY_QUEUE_INDEX`. If non-null and ≥ 0, compare `KEY_QUEUE_IDS` against current queue from `playerRepository.playbackState.value.queue`. If IDs match, call `restoreSavedState()`. If they don't match, skip.
2. Launch second coroutine: collect `playerRepository.playbackState` and write all five keys to `savedStateHandle` on every emission. Queue IDs are derived as `state.queue.map { it.song.id }.toLongArray()`.

Build check: `assembleDebug`

### Layer 4 — LibraryViewModel
**File:** `app/src/main/java/com/jpishimwe/syncplayer/ui/shared/LibraryViewModel.kt`

Add `savedStateHandle: SavedStateHandle` constructor param.

Constant:
```kotlin
private companion object {
    const val KEY_SELECTED_TAB = "library_selected_tab"
}
```

Change initialization of `_selectedTab`:
```kotlin
private val _selectedTab = MutableStateFlow(
    LibraryTab.entries.getOrElse(
        savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: 0
    ) { LibraryTab.SONGS }
)
```

In `selectTab()`, add:
```kotlin
savedStateHandle[KEY_SELECTED_TAB] = tab.ordinal
```

Build check: `assembleDebug`

### Layer 5 — NavGraph
**File:** `app/src/main/java/com/jpishimwe/syncplayer/ui/navigation/NavGraph.kt`

Replace:
```kotlin
var selectedTab by rememberSaveable { mutableStateOf(LibraryTab.SONGS) }
```
With:
```kotlin
val selectedTab by libraryViewModel.selectedTab.collectAsStateWithLifecycle()
```

Two assignment sites must change (both are `selectedTab = it` in `onSelectedTabChanged` lambdas):
1. **Line 151** — passed to `HomeScreen`: change to `libraryViewModel.selectTab(it)`
2. **Line 262** — passed to `CustomTabRow`: change to `libraryViewModel.selectTab(it)`

Build check: `assembleDebug`

### Layer 6 — Tests
**Files (new):**
- `app/src/test/java/com/jpishimwe/syncplayer/ui/player/PlayerViewModelSavedStateTest.kt`
- `app/src/test/java/com/jpishimwe/syncplayer/ui/shared/LibraryViewModelSavedStateTest.kt`

PlayerViewModel tests:
- Empty SavedStateHandle → `restoreSavedState` NOT called
- Saved index ≥ 0 with matching queue IDs → `restoreSavedState` called with correct values
- Saved index ≥ 0 with mismatched queue IDs → `restoreSavedState` NOT called (queue changed)
- Saved index = -1 → `restoreSavedState` NOT called
- State changes write correct keys to SavedStateHandle

LibraryViewModel tests:
- Empty SavedStateHandle → defaults to `LibraryTab.SONGS`
- Saved ordinal → restores correct tab
- Out-of-range ordinal → falls back to `LibraryTab.SONGS`
- `selectTab()` writes ordinal to SavedStateHandle

Run: `gradlew.bat test`

### Layer 7 — Design doc
Create `docs/features/state-restoration/state-restoration-design.md` after implementation passes.

## Dependencies

No new dependencies. `SavedStateHandle` ships with `androidx.lifecycle:lifecycle-viewmodel-ktx`, already in the catalog under `lifecycle`.

## Verification
- `assembleDebug` succeeds after every layer
- `test` passes all tests
- Manual process-death test:
  1. Play a song, switch to a non-default tab, enable shuffle, set repeat to ALL
  2. Press Home (triggers `onSaveInstanceState` — Bundle is written)
  3. `adb shell am kill com.jpishimwe.syncplayer` (simulates low-memory kill after state is saved; **do not** use `am force-stop` — that skips `onSaveInstanceState`)
  4. Reopen from Recents
  5. Confirm: last-selected tab is restored, last song shown paused at the saved position, repeat = ALL, shuffle = on
- Manual live-service test:
  1. Play music, press Home (music continues via foreground service)
  2. `adb shell am kill com.jpishimwe.syncplayer`
  3. Reopen — confirm music is still playing at its current position (service was not clobbered)
