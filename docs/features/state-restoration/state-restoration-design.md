---
type: design
feature: state-restoration
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/state-restoration
---

# State Restoration — Design

## Overview

> **Changed 2026-12-28.** `restoreQueue()`, `restorePlayerState()` and `restoreSavedState()`, named below, are now one
> private `restoreSavedSession()`. It loads the queue and its place in one command, by the rule in `resumableQueue`
> (`SavedPlaybackSession.kt`), which the widget and Android Auto share. Queue edits wait until it is finished.

Player and library tab state now survive all forms of process death — including user-initiated dismissal (swipe from Recents) — via DataStore Preferences (disk-backed). `PlayerRepositoryImpl` writes queue IDs, queue index, playback position, repeat mode, and shuffle on every meaningful playback event, then restores them in `initialize()` after loading the queue from Room. `LibraryViewModel` writes and reads the selected tab ordinal from DataStore. The live-service case is handled by a guard in `restoreQueue()` that skips clearing the MediaController when it already has items.

## What was built

- `gradle/libs.versions.toml` + `app/build.gradle.kts`: Added `datastore-preferences 1.1.2`.
- `app/.../di/DataStoreModule.kt` (new): Provides a singleton `DataStore<Preferences>` (file: `app_state`) via Hilt.
- `app/.../data/PlayerRepository.kt`: Added `restoreSavedState(queueIndex, positionMs, repeatMode, shuffleEnabled)` to interface.
- `app/.../data/PlayerRepositoryImpl.kt`: Injects `DataStore<Preferences>`. `persistCurrentState()` writes all five keys (queue IDs as comma-separated string, queue index, position, repeat mode, shuffle) — called from player listener callbacks and the 500 ms position update loop. `restorePlayerState()` (called after `restoreQueue()` in `initialize()`) reads DataStore, validates saved IDs against Room's sorted queue, then calls `restoreSavedState()` if they match. Guard in `restoreQueue()` skips if `mediaItemCount > 0` (service alive).
- `app/.../ui/player/PlayerViewModel.kt`: No `SavedStateHandle`; init just calls `playerRepository.initialize()`. Restore is fully in the repository.
- `app/.../ui/shared/LibraryViewModel.kt`: Removed local duplicate `LibraryTab` enum; imports `navigation.LibraryTab`. Injects `DataStore<Preferences>`. Init coroutine reads saved tab ordinal; `selectTab()` writes ordinal.
- `app/.../ui/navigation/NavGraph.kt`: `var selectedTab by rememberSaveable` → `val selectedTab by libraryViewModel.selectedTab.collectAsStateWithLifecycle()`. Both `onSelectedTabChanged` lambdas call `libraryViewModel.selectTab(it)`.
- `app/.../data/FakeDataStore.kt` (new test): In-memory `DataStore<Preferences>` for unit tests.
- `app/.../ui/player/PlayerViewModelSavedStateTest.kt`: Verifies ViewModel calls `initialize()` exactly once and does not call `restoreSavedState()` directly (that is now the repository's job).
- `app/.../ui/shared/LibraryViewModelSavedStateTest.kt`: 4 tests covering empty store default, valid ordinal restore, out-of-range fallback, and DataStore write on `selectTab()`.

## Design decisions

- **DataStore over SavedStateHandle**: `SavedStateHandle` only survives system-initiated process kills (low-memory, where `onSaveInstanceState` fires). User-initiated kills (swipe from Recents, Back-to-exit) skip `onSaveInstanceState`, so the Bundle is empty on next launch. DataStore writes to disk and survives all forms of dismissal.
- **Restore in repository, not ViewModel**: The original plan had `PlayerViewModel` orchestrate restore by reading `SavedStateHandle` after `initialize()`. This had a race: `playbackState.value.queue` is empty immediately after `initialize()` returns (queue sync happens via async Player listener callbacks). Moving restore inside `initialize()` itself — comparing saved IDs against Room directly — eliminates the race.
- **Queue IDs encoded as comma-separated string**: DataStore Preferences doesn't support `LongArray`. `StringPreferencesKey` with `"1,2,3"` format is compact and readable.
- **`navigation.LibraryTab` consolidated**: `LibraryViewModel.kt` previously defined a local `LibraryTab` enum with the same entries but different ordinal order. Removed the duplicate; `LibraryViewModel` now imports the single canonical definition from `navigation`.
- **Tab restore is async**: `LibraryViewModel` starts with `SONGS` then updates `_selectedTab` once the DataStore read completes. The DataStore file read is fast (~1 ms), so there is no visible flash in practice.
- **No auto-play**: `restoreSavedState()` calls `seekTo()` but never `play()`.

## Known gaps

None. Widget path was already implemented and required no changes.
