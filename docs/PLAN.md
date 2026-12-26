---
type: overview
tags:
  - type/overview
---

# SyncPlayer — Project Plan

A polished local music player for Android that syncs metadata (play counts, playlists, favorites) across devices.

SyncPlayer plays audio from on-device storage and syncs listening data — not the audio files — so playlists, play counts, and preferences carry over seamlessly between a user's devices.

## Tech Stack

| Layer        | Technology                                                   |
|--------------|--------------------------------------------------------------|
| Language     | Kotlin 2.4.10 (bundled by AGP 9)                             |
| UI           | Jetpack Compose + Material 3 (BOM 2026.12.00)                |
| Architecture | MVVM, single Activity                                        |
| Local DB     | Room 2.8.5                                                   |
| Playback     | Media3 1.11.0 (ExoPlayer + MediaLibraryService)              |
| DI           | Hilt 2.61                                                    |
| KSP          | 2.3.15                                                       |
| Images       | Coil 3.7.0                                                   |
| Navigation   | Navigation Compose 2.10.2                                    |
| Auth         | Firebase Auth (Google sign-in)                               |
| Sync         | Cloud Firestore (BOM 35.3.0), WorkManager 2.12.0             |
| Build        | AGP 9.3.2, Gradle 9.5.0, Kotlin DSL, version catalog         |
| Tests        | JUnit 6.1.3, Turbine 1.2.1, MockK 1.14.13, Compose UI Test   |

## Architecture

Single Activity, Jetpack Compose, MVVM pattern.

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/               # Screens, composables, ViewModels
│   ├── theme/        # Color, Theme, Type, Dimens, MotionTokens, Modifiers
│   ├── components/   # Reusable UI components (LibraryTile, LetterHeader, MiniPlayer…)
│   ├── shared/       # Shared ViewModels (Library, Metadata) and detail components
│   ├── home/         # Home scaffold and its library tabs (tabs/)
│   ├── player/       # Now Playing screen, player controls, queue sheet
│   ├── albumdetail/  # Album detail screen
│   ├── artistdetail/ # Artist detail screen
│   ├── playlists/    # Playlist management (list, detail, song picker)
│   ├── songdetails/  # Song details panel
│   ├── rating/       # Rating a selection of songs
│   ├── selection/    # Select-mode state
│   ├── permission/   # Media permission screen
│   ├── settings/     # Sign-in, sync status, manual trigger
│   ├── navigation/   # NavGraph, Screen routes, top tab row, player sheet panel
│   └── widget/       # Glance home screen widget
├── util/             # Non-UI utilities (DurationFormatter, LetterKey…)
├── data/             # Repositories, scanner, reconciler
│   ├── local/        # Room database, DAOs, entities
│   ├── m3u/          # M3U import/export
│   ├── remote/       # Remote data sources (artist images)
│   └── sync/         # Firebase Auth, Firestore, conflict resolution, orchestrator, worker
├── model/            # Data classes (Song, Album, Artist, Playlist, QueueItem)
├── service/          # PlaybackService, MediaBrowseTree
└── di/               # Hilt modules

baselineprofile/      # :baselineprofile — Macrobenchmark: profile generator + StartupBenchmark
```

- **UI layer**: Compose screens observe ViewModel state via `StateFlow`
- **ViewModel**: Holds UI state, calls into repositories
- **Repository**: Single source of truth, coordinates local DB and sync
- **Local DB**: Room for songs, playlists, play counts, metadata
- **Sync layer**: `SyncOrchestrator` pushes/pulls via `SyncRepository` (Firestore); conflict resolution in `ConflictResolver`

## Navigation

Current routes:

| Route                                         | Screen               | Description                                                      |
|-----------------------------------------------|----------------------|------------------------------------------------------------------|
| `library`                                     | LibraryScreen        | Songs/Albums/Artists/Faves/Top Plays/Recent tabs with MiniPlayer |
| `now_playing`                                 | NowPlayingScreen     | Full-screen player with controls and queue sheet                 |
| `album_detail/{albumId}/{albumName}`          | AlbumDetailScreen    | Songs in an album                                                |
| `artist_detail/{artistName}`                  | ArtistDetailScreen   | Songs by an artist                                               |
| `playlists`                                   | PlaylistsScreen      | Playlist list with create/rename/delete                          |
| `playlist_detail/{playlistId}/{playlistName}` | PlaylistDetailScreen | Songs in a playlist with reorder/add/remove                      |

Bottom navigation bar switches between Library, Playlists, and Settings tabs. A persistent MiniPlayer sits above the bottom nav on top-level screens. Navigation uses `saveState`/`restoreState` for tab state preservation.

## Build Phases

Phases are ordered from simple to complex. Each phase builds on the previous one.

---

### Phase 1: Library ✅

Scan the device for audio files and display them in a browsable list.

- ✅ Query `MediaStore` for audio files on device
- ✅ Display songs in a scrollable list (title, artist, duration)
- ✅ Browse by songs, albums, artists (tabbed with `PrimaryTabRow`)
- ✅ Room database to cache the scanned library
- ✅ Handle runtime permissions (`READ_MEDIA_AUDIO`) with three-state handling
- ✅ Automatic rescan on app resume (24-hour threshold)
- ✅ Stale data over error screen when DB has cached songs

**Plan doc**: [[library-browsing-plan]]
**Design doc**: [[library-browsing-design]]

---

### Phase 2: Playback ✅

Play audio using Media3 with full media session support.

- ✅ Media3 `ExoPlayer` setup with `MediaSession`
- ✅ Now-playing screen (album art, track info, seek bar, controls)
- ✅ Play/pause, next, previous, seek
- ✅ Notification controls with `MediaSessionService`
- ✅ Lock screen controls
- ✅ Background playback
- ✅ Custom audio focus handling with smooth volume fades (500ms)
- ✅ Headphone disconnect pauses playback
- ✅ Queue management with drag-and-drop reordering (play next, add to end, remove, reorder)
- ✅ Shuffle and repeat modes (off / all / one)
- ✅ MiniPlayer on library screen
- ✅ Queue persistence via Room (restore on app restart)
- ✅ Navigation: Library ↔ NowPlaying

**Plan doc**: [[playback-plan]]
**Design doc**: [[playback-design]]

---

### Phase 3: Library → Playback Navigation ✅

Connect the library browsing UI to the playback system.

- ✅ Tap song in Songs tab → queue all songs, start at tapped index, navigate to NowPlaying
- ✅ Tap album → Album detail screen (song list by track number) → tap song to play
- ✅ Tap artist → Artist detail screen (song list by album + track) → tap song to play
- ✅ Fix `PlayerEvent.PlaySongs` to include `startIndex`
- ✅ Add `AlbumDetail` and `ArtistDetail` navigation routes

**Plan doc**: [[library-playback-nav-plan]]
**Design doc**: [[library-playback-nav-design]]

---

### Phase 3.1: Post-Phase 2 Bug Fixes ✅

Fixed bugs discovered during manual testing after Phases 2 and 3.

- ✅ Shuffle/repeat buttons: added `onShuffleModeEnabledChanged` and `onRepeatModeChanged` listener callbacks
- ✅ Seek bar frozen: wired position polling from `onIsPlayingChanged`, fixed duration tracking
- ✅ Artist click not working: wired `Modifier.clickable`, added `onNavigateToArtistDetail` callback, registered `ArtistDetail` route in NavGraph
- ✅ Queue sheet not opening: wired `QueueSheet` with show/hide state, populated queue in `PlayerUiState` via `syncQueueState()` helper
- ✅ Queue reorder/delete/play-from-queue: fixed `QueueItem.id` from random UUID to stable song ID, fixed key mismatches in `QueueSheet`
- ✅ ShuffleButton icons swapped, RepeatOne icon missing
- ✅ MiniPlayer hidden on NowPlaying screen
- ✅ Dead `positionUpdateFlow` removed from PlayerViewModel
- ✅ Tests updated: `startIndex` passthrough, `SeekToQueueItem` routing, shuffle/repeat/skip button events

**Plan doc**: [[bugfixes-phase2-plan]]
**Design doc**: [[bugfixes-phase2-design]]

---

### Phase 4: Playlists ✅

Create, edit, and manage playlists stored locally.

- ✅ Room entities for playlists (`PlaylistEntity`) and playlist-song associations (`PlaylistSongCrossRef`)
- ✅ Create / rename / delete playlists (with dialogs)
- ✅ Add / remove / reorder songs in a playlist (drag-to-reorder, song picker with diff-based sync)
- ✅ Playlist detail screen (tap song to play playlist from that index)
- ✅ Bottom navigation bar (Library | Playlists) with state preservation
- ✅ MiniPlayer stacked below bottom nav on top-level screens

**Plan doc**: [[playlists-plan]]
**Design doc**: [[playlists-design]]

---

### Phase 5: Metadata Tracking ✅

Track listening data locally in Room.

- ✅ Play count per song — increments once per play when position passes `min(150s, 70% of duration)`
- ✅ 5-star rating system (`Rating` enum: NONE, POOR, FAIR, GOOD, GREAT, FAVORITE) replacing `isFavorite: Boolean`
- ✅ Favorite button on NowPlaying — shortcut to `Rating.FAVORITE`; tap again clears to `Rating.NONE`
- ✅ Star rating bar on NowPlaying — tap a star to set rating; tap active star to clear back to `Rating.NONE`
- ✅ Listening history log (`ListeningHistoryEntity` with timestamp, append-only)
- ✅ `lastPlayed` timestamp on Song entity
- ✅ Three new Library tabs: Faves (4+ stars), Top Plays, Recent (deduplicated by `GROUP BY songs.id`)
- ✅ `currentSongRating` StateFlow on `PlayerViewModel` — reacts to song changes via `flatMapLatest`

**Plan doc**: [[metadata-tracking-plan]]
**Design doc**: [[metadata-tracking-design]]

---

### Phase 6: Sync ✅

Sync metadata across devices using Firebase.

- ✅ Firebase Auth with Google Sign-In (Android Credential Manager API)
- ✅ Firestore data model for playlists, play counts, ratings, listening history
- ✅ Song fingerprinting (`title + artist + album + duration` → SHA-256) for cross-device song matching
- ✅ Room migration 4→5: `lastModified` on Song + PlaylistEntity; `remoteId` on PlaylistEntity
- ✅ `SyncOrchestrator`: push local changes since last sync, pull remote changes, per-entity conflict resolution
- ✅ Conflict resolution: `playCount` = max-wins; `rating` = last-write-wins by `lastModified`; playlists = LWW; history = append-only union merge
- ✅ Offline support via Firestore's built-in offline persistence
- ✅ Settings screen with sign-in/out, sync status, manual sync trigger, last sync time
- ✅ Settings tab added to bottom navigation (Library | Playlists | Settings)
- ✅ Sync triggered on every app foreground (`MainActivity.onResume`)

**Plan doc**: [[sync-plan]]
**Design doc**: [[sync-design]]

---

### Phase 7: Polish ✅

Four sub-goals, each shipped independently. See [[phase7-design]] for full design notes.

**Plan doc**: [[phase7-plan]]
**Design doc**: [[phase7-design]]

#### 7.1 — Sync gap closure ✅

- ✅ `ConflictResolver.mergeHistoryEvent` — replaced `map { !! }` with `mapNotNull`; unknown fingerprints silently dropped
- ✅ Sign-in error snackbar — separate `snackbarMessage: StateFlow<String?>` on `SettingsViewModel`; `SignInError` and `ClearSnackbar` events; `SnackbarHost` in `SettingsScreenContent`
- ✅ Sync retry button — "Retry" `TextButton` rendered in the sync-status card when `SyncStatus.Error`; fires existing `SyncNow` event
- ✅ Playlist soft-delete sync — Room migration 5→6 adds `deletedAt INTEGER NOT NULL DEFAULT 0`; `deletePlaylist()` writes `deletedAt = now()`; orchestrator push/pull respect it; UI queries filter `WHERE deletedAt = 0`

#### 7.2 — Bug fixes ✅

- ✅ Bug 1 (songCount always 0): `getAllPlaylistsWithCount()` DAO query joins `playlist_songs` and `COUNT`s; `PlaylistRepositoryImpl` delegates to it
- ✅ Bug 2 (raw timestamp): confirmed pre-fixed — `PlaylistListItem` already used `DateTimeFormatter`
- ✅ Bug 3 (Loading shows error icon): replaced `Icons.Default.Error` with `CircularProgressIndicator` in `PlaylistsScreenContent`
- ✅ Bug 4 (no trim): confirmed pre-fixed — dialogs already called `.trim()`; hardened `PlaylistViewModel` to also trim and reject blanks
- ✅ Bug 5 (empty copy): "No playlists found" → "No playlists yet"
- ✅ Bug 6 (rating downgrade): confirmed pre-fixed — `StarRating` already used `if (rating == star) NONE else star`
- ✅ Bug 7 (`NowPlayingScreenTest` package): moved from `ui.library` to `ui.player`
- ✅ Bug 8 (missing playlist event tests): 4 tests added; `FakePlaylistRepository` extended with `lastRemovedSongId`, `lastReorderedIds`, `reorderCallCount`

#### 7.3 — Library UX ✅

- ✅ Full-text search — `searchSongs` / `searchAlbums` / `searchArtists` DAO queries with `LIKE` predicates; `LibraryViewModel` switches via `flatMapLatest` on `_searchQuery`; `DockedSearchBar` in `LibraryScreen`
- ✅ Sort — `SortOrder` enum (`BY_TITLE`, `BY_ARTIST`, `BY_ALBUM`, `BY_DURATION`, `BY_DATE_ADDED`, `BY_PLAY_COUNT`); combined `flatMapLatest` on `_searchQuery + _sortOrder`; in-memory sort applied in `map`; `FilterChip` + `DropdownMenu` in Songs and Albums tabs
- ✅ Play count badge — `SongListItem` shows `"${playCount}×"` in muted color when `playCount > 0`

#### 7.4 — Architecture refactor ✅

- ✅ `clearQueue()` — exposed on `PlayerRepository` interface; `PlayerEvent.ClearQueue` added; "Clear" button in `QueueSheet`
- ✅ `LibraryViewModel` split — `MetadataViewModel` owns favorites/mostPlayed/recentlyPlayed and `MetadataUiState`; `LibraryUiState.Loaded` now carries only `songs`, `albums`, `artists`; `LibraryScreen` collects both ViewModels

#### 7.5 — Playback polish (deferred) ⏭️

Explicitly out of scope for Phase 7. Carries to Phase 8 backlog:
- Custom notification layout (`PlaybackNotificationManager` is still a stub)
- Slide/drag gesture for star rating
- Listening history detail screen

#### Known gaps from Phase 7

- ~~**Dead code**: `songsFlowOld` and `albumsFlowOld` in `LibraryViewModel`~~ — cleaned up (no longer in codebase)
- **Sort broken end-to-end**: three independent sort states (`SortFilterBar` internal state, `SongsTabScreen` local `remember`, `LibraryViewModel._sortOrder`) are never connected — user changes sort in UI but the list doesn't re-sort. Tracked in [[songs-tab-refactor-plan]]
- **Sort for Artists tab**: not implemented — sort dropdown shown only on Songs and Albums tabs
- **Search test fidelity**: `FakeSongRepository.searchSongs` returns `songsFlow` unfiltered; search filtering is a DAO concern and requires an in-memory Room database to test at that level
- **`SortFilterBar` ignores `sortLabel` param**: internal `selectedSortOrder` state on line 88 overrides the caller-provided label; the component is uncontrollable
- ~~**`SongsTabScreen` missing testable composable pattern**~~ — resolved; `SongsTabScreenContent` exists
- **Duplicate sorting in `LibraryViewModel`**: songs sorted in `songsFlow` (all 6 cases) and again in `uiState` combine (only 3 cases) — inconsistent and wasteful

---

### Phase 7.5: UI Redesign ✅

Comprehensive visual overhaul to a Zune-inspired, content-forward aesthetic. Replaced bottom navigation with horizontal scrollable top tab row, frosted glass overlays, bold typography, and strict accent color system.

**Source of truth**: `[[visual-design-spec]]`

- ✅ Phase 0 — Theme & design tokens: accent color (`#FF1D58`), near-black background (`#111113`), frosted glass modifier, typography weight variants
- ✅ Phase 1 — Navigation restructure: bottom nav → horizontal scrollable top tab row with `HorizontalPager`
- ✅ Phase 2 — New reusable components: `SongItem`, `AlbumItem`, `ArtistItem`, `FrostedGlassPill`, `MiniPlayer` redesign, `BlurredBackground`
- ✅ Phase 3 — Tab screens: Songs, Albums, Artists with grid layouts and playback state indicators
- ✅ Phase 4 — Tab screens: History (with Most Played section), Favorites, Playlists
- ✅ Phase 5 — Detail screens: `AlbumDetailScreen` and `ArtistDetailScreen` with layered glass UI, parallax hero images, sticky sub-tab headers
- ✅ Phase 6 — Now Playing & Queue: full redesign with `AnimatedVisibility` overlay (not navigation), `ScreenshotHolder` capture via `PixelCopy`
- ✅ Phase 7 — Artist image fetching (Deezer API), shared element transitions (album art + artist portrait grid → detail), parallax scroll polish

#### Post-redesign fixes

- ✅ Top bar pills (`renderInSharedTransitionScopeOverlay`): pills rendered in shared transition overlay so they don't jump in after the 300ms shared element transition
- ✅ Layer 2/Layer 3 scroll overlap: added `padding(top = TopBarHeight)` to LazyColumn so sticky headers and content stop below the top bar pills instead of scrolling behind them
- ✅ Glass panel lip persistence: converted top panel lip from `item` to `stickyHeader` so it stays visible when scrolling; added bottom panel lip with rounded bottom corners
- ✅ QueueSheet refactor: replaced `QueueItemRow` with shared `SongItem(variant = Reorderable)`, removed `formatTime` parameter from QueueSheet API, added `isDragging` param to `SongItem`, changed `reorderableScope` type to `ReorderableCollectionItemScope`
- ⚠️ NowPlaying swipe gestures: 4-directional swipe on album art via `pointerInput` + `detectDragGestures` — left/right for skip next/prev, up for queue, down for dismiss. Gestures functional, but animation feedback (3D tilt approach) needs a full rethink — see `improvements/plan.md` #3.5.

**Plan doc**: [[ui-redesign-plan]]

---

### `ui/library` Package Cleanup ✅

Full audit and cleanup of the `ui/library` package. Resolved 9 bugs, 7 feature gaps, and 7 improvements.

- ✅ Fixed `formatDuration` for songs > 1 hour, double refresh on first launch, `fetchMissingArtistImages` crash on network error, unused `_favoriteSortOrder`, redundant context variable
- ✅ Deleted dead code: `LibraryScreen.kt`, `LibraryScreenTest.kt`, `AlbumGridItem.kt`, `ArtistListItem.kt`
- ✅ Wired `AddToPlaylist` flow through detail screens with `PlaylistPickerSheet` at NavGraph level
- ✅ Added `MetadataUiState.Error` state with error UI in HomeScreen
- ✅ Added pull-to-refresh (`PullToRefreshBox`) in HomeScreen
- ✅ Replaced overflow menu TODO stubs with working `DropdownMenu` in detail top bars
- ✅ Extracted shared `DetailTopBar` component (deduplicates `AlbumDetailTopBar`/`ArtistDetailTopBar`)
- ✅ Shared `PreviewData.kt` for preview constants
- ✅ Direct DAO query for `getArtistByName` (was fetching all artists + filtering client-side)
- ✅ Structured concurrency for artist image fetch (stored `Job` for cancellation)
- ✅ Theme-aware gradient in `DetailHeroImage` (`MaterialTheme.colorScheme.surface` instead of hardcoded `Color.Black`)

**Analysis**: [[ui-library-analysis]]
**Design doc**: [[open-bugs-design]]

---

### Package Restructuring ✅

Split the monolithic `ui/library/` package (15 files) into focused, single-responsibility packages. Separated visual effects from theme definitions and extracted non-UI utilities.

- ✅ Split `ui/library/` → `ui/albumdetail/` (4 files), `ui/artistdetail/` (4 files), `ui/shared/` (5 files)
- ✅ Extracted `ui/theme/{BlurredBackground,GlassEffect,Modifiers}` → `ui/effect/` (visual effects ≠ theme definitions)
- ✅ Extracted `ui/library/{DurationFormatter,PermissionHandler}` → `util/` (non-UI utilities)
- ✅ Deleted empty `ui/library/` directory
- ✅ Updated all imports across 25+ source files and 5 test files
- ✅ `assembleDebug` and `test` pass cleanly

---

### Home Screen Widget ✅ ⚠️

Glance-based home screen widget showing the currently playing song with playback controls.

- ✅ `NowPlayingWidget`: responsive 4×1 (compact) and 4×2 (expanded) layouts via `SizeMode.Responsive`
- ✅ `NowPlayingWidgetUpdater`: writes playback state to Glance `Preferences` and calls `updateAll()` — driven by `PlaybackService.Player.Listener`
- ✅ `WidgetActionCallbacks`: play/pause, skip next, skip previous via direct intents to `PlaybackService.onStartCommand`
- ✅ Dark theme matching app's MiniPlayer; album art, accent-colored title, rounded backgrounds
- ✅ Widget tap → `FLAG_ACTIVITY_SINGLE_TOP` to bring existing activity to front

⚠️ **Testing gap**: No automated tests for the widget — Glance does not support Compose `@Preview` or instrumented tests in the standard way. Correctness verified manually only.

**Plan doc**: [[widget-plan]]
**Design doc**: [[widget-design]]

---

### Android Auto ✅ ⚠️

Android Auto media browser integration via Media3's `MediaLibraryService`.

- ✅ `MediaBrowseTree`: 6 root categories (Songs, Albums, Artists, Playlists, Favorites, Queue), 100-item cap, coroutine→ListenableFuture bridge via `kotlinx-coroutines-guava`
- ✅ `PlaybackService` converted from `MediaSessionService` to `MediaLibraryService` with full browse and search callbacks
- ✅ `automotive_app_desc.xml` + manifest `<meta-data>` for car discovery
- ✅ 12 unit tests in `MediaBrowseTreeTest`

⚠️ **Testing gap**: Manual testing on a real Android Auto head unit or DHU not yet performed. Album art `content://` URI resolution on all head units unverified.

**Plan doc**: [[android-auto-plan]]
**Design doc**: [[android-auto-design]]

---

### State Restoration ✅ ⚠️

Player and library tab state survives process death and restores automatically on relaunch.

- ✅ `PlayerViewModel`: persists queue IDs, index, position, repeat mode, shuffle via `SavedStateHandle`; restores on cold start after validating queue IDs against Room
- ✅ `LibraryViewModel`: persists selected tab ordinal via `SavedStateHandle`; removed local duplicate `LibraryTab` enum, now imports canonical `navigation.LibraryTab`
- ✅ `PlayerRepositoryImpl`: `restoreSavedState()` seeks without playing; `restoreQueue()` guarded to skip when service is alive (`mediaItemCount > 0`)
- ✅ `NavGraph`: tab selection wired through `LibraryViewModel.selectTab()` instead of `rememberSaveable`
- ✅ Unit tests: `PlayerViewModelSavedStateTest` (5 tests), `LibraryViewModelSavedStateTest` (4 tests)

⚠️ **Testing gap**: Manual process-death and live-service testing not yet performed. See verification steps in the plan doc.

**Plan doc**: [[state-restoration-plan]]
**Design doc**: [[state-restoration-design]]

---

### Phase 8: External Integrations (Planned)

**Prerequisite:** Phase 7 complete and stable. ✅ Requires designing a `SyncProvider` plugin interface before any implementation starts.

Before implementing integrations, the following Phase 7 deferred items and backlog should be reviewed:

**Backlog (prioritized for pre-Phase 8 cleanup):**

| Item                                        | Priority | Effort  | Source                                                         |
|---------------------------------------------|----------|---------|----------------------------------------------------------------|
| **Songs tab sort refactor (broken)**        | **High** | Medium  | [[songs-tab-refactor-plan]] |
| Audio focus edge case testing (manual)      | Medium   | Medium  | `improvements/plan.md` #7                                      |
| Listening history detail screen             | Low      | Medium  | `improvements/plan.md` #2                                      |
| Slide/drag gesture for star rating          | Low      | Medium  | `improvements/plan.md` #3                                      |
| NowPlaying swipe gesture animations        | Medium   | Medium  | ⚠️ Needs rethink — `improvements/plan.md` #3.5               |
| Consolidate favorite/star rating            | Low      | Small   | `improvements/plan.md` #4 — defer to dogfooding                |
| Custom notification layout                  | Low      | Medium  | `improvements/plan.md` #9                                      |
| Sort for Artists tab                        | Low      | Small   | Phase 7 design doc                                             |
| Seek bar and star rating Compose UI tests   | Low      | Small   | Testing design doc — deferred pending `semantics` tags         |
| ~~`LibraryScreenContent` search/sort UI tests~~ | ~~Low~~ | ~~Small~~ | ~~Removed — `LibraryScreen.kt` deleted (dead code)~~ |

**Recommended order before starting integrations:**
1. **Songs tab sort refactor** — functional bug, sorting is completely broken end-to-end; also cleans up dead code and adds testable composable pattern
2. Audio focus manual verification (#7) — find real bugs before complexity grows
3. Listening history screen (#2) — visible gap users will notice
4. Notification layout (#9) — polish users see every session
5. Rating gesture (#3) — quality-of-life, after dogfooding decides #4

**Plan doc**: [[sync-providers-plan]]

#### MusicBee (Desktop)

Sync metadata with [MusicBee](https://getmusicbee.com/), a popular desktop music player for Windows.

- Import/export play counts, ratings, playlists, and favorites
- MusicBee stores its library in an XML database — read and write to this format
- Sync via shared Firestore backend or direct file-based sync (local network, shared cloud folder)
- Match songs between SyncPlayer and MusicBee by fingerprint or metadata (title + artist + album + duration)
- Handle mismatches gracefully (songs on one device but not the other)

#### YouTube Music (Online)

Sync metadata with YouTube Music so listening activity stays consistent across platforms.

- Pull liked songs, playlists, and play history from YouTube Music
- Push SyncPlayer favorites and playlists to YouTube Music
- Use YouTube Music APIs or unofficial libraries for data access
- Match songs between local library and YouTube Music catalog
- Periodic or on-demand sync with conflict resolution

#### Plugin Architecture

The integration layer should follow a provider pattern so additional players can be added without modifying core sync logic.

- Define a common `SyncProvider` interface (connect, pull metadata, push metadata, match songs)
- Each integration (MusicBee, YouTube Music, future players) implements this interface
- Users enable/disable providers in Settings
- Potential future providers: Spotify, Last.fm, Jellyfin, Navidrome, Plex, foobar2000, Winamp

---

## Testing Strategy

Testing is not a phase — it ships with every phase. Code should be structured for testability from day one: inject dependencies, use interfaces for repositories, keep business logic out of composables.

### Test types

| Type                  | Runs on         | Speed  | What to test                                      |
|-----------------------|-----------------|--------|---------------------------------------------------|
| **Unit tests**        | JVM (local)     | Fast   | ViewModels, Repositories, mappers, business logic |
| **Room tests**        | Emulator/device | Fast   | DAOs with in-memory database                      |
| **Compose UI tests**  | Emulator/device | Medium | Critical user flows, screen states                |
| **Integration tests** | Emulator/device | Slow   | Sync logic, provider implementations              |

### Principles

- Test behavior, not implementation — assert on outcomes, not internal calls
- Use fakes over mocks where possible (e.g., `FakeSongRepository` implements `SongRepository`)
- Hilt test modules swap real dependencies for fakes in tests
- Don't chase coverage numbers — test logic that can break, skip trivial code
- UI tests cover happy paths and key interactions, not every screen permutation

### Testability patterns

- Every Repository has an interface — ViewModels depend on the interface, tests provide a fake
- ViewModels expose `StateFlow` — tests collect and assert on state transitions
- Composables receive state as parameters — testable in isolation without ViewModels (`ScreenContent` pattern)
- Suspend functions and Flows use `kotlinx-coroutines-test` for deterministic execution

### Tests per phase

**Phase 1: Library** ✅
- Unit: `LibraryViewModel` state transitions (loading → loaded, empty state, error)
- Room: Song DAO queries (insert, query by album/artist)
- UI: Song list renders correctly, tab switching works

**Phase 2: Playback** ✅
- Unit: `PlayerViewModel` event routing (play/pause toggle, skip, seek, shuffle, repeat, playSongs)
- Unit: `formatTime` utility
- UI: NowPlayingScreenContent displays correct track info, controls respond

**Phase 3: Library → Playback Navigation** ✅
- Unit: `PlayerViewModel` passes `startIndex` to repository
- Unit: `SeekToQueueItem` routes to repository
- UI: Song click triggers playback + navigation callback
- UI: Album/Artist detail screens display songs and handle clicks

**Phase 3.1: Bug Fixes** ✅
- Unit: Shuffle/repeat/skip button events fire correct `PlayerEvent`
- UI: NowPlayingScreenContent shuffle, repeat, skip previous buttons

**Phase 4: Playlists** ✅
- Unit: `PlaylistViewModel` state transitions, CRUD events, blank-name guards
- Fake: `FakePlaylistRepository` with call counters and argument recording

**Phase 5: Metadata Tracking** ✅
- Unit: `PlayerViewModel` SetRating event — routes to `SongRepository.setRating` with correct song ID and rating; no-ops when no song is playing
- Unit: `LibraryViewModel` — favorites, mostPlayed, recentlyPlayed flow through to `LibraryUiState.Loaded` (now covered by `MetadataViewModelTest` after Phase 7 split)
- UI: `NowPlayingScreenContent` favorite button — emits `SetRating(FAVORITE)` when unrated; emits `SetRating(NONE)` when already favorited
- Fake: `FakeSongRepository` updated with stubs for all metadata methods

**Phase 6: Sync** ✅
- Unit: `SongFingerprintTest` — 11 tests (determinism, 16-char hex, normalisation, duration bucketing, uniqueness)
- Unit: `ConflictResolverTest` — 17 tests across `ResolveSongMetadata`, `RemotePlaylistWins`, `MergeHistoryEvent` (all resolution rules and edge cases)
- Unit: `SettingsViewModelTest` — 10 tests (all `SettingsEvent` types, all `SyncStatus` transitions, `lastSyncTime` derivation)
- Fake: `FakeAuthRepository` implements `AuthRepository` interface with observable call counts

**Phase 7: Polish** ✅
- Unit: `ConflictResolverTest` — 1 new test: `unknown fingerprint in remote is silently dropped`
- Unit: `SettingsViewModelTest` — 2 new tests: `SignInError event sets snackbarMessage`, `ClearSnackbar clears snackbarMessage`
- Unit: `PlaylistViewModelTest` — 4 new tests: `AddSongsToPlaylist`, `RemoveSongFromPlaylist`, `RemoveSongsFromPlaylist`, `ReorderSongs`; `FakePlaylistRepository` extended with `lastRemovedSongId`, `lastReorderedIds`, `reorderCallCount`
- Unit: `PlayerViewModelTest` — 1 new test: `ClearQueue event calls playerRepository.clearQueue`; `FakePlayerRepository` extended with `clearQueueCallCount`
- Unit: `LibraryViewModelTest` — 4 new tests: search-active state, search-cleared state, sort by play count descending, sort by date added descending
- Unit: `MetadataViewModelTest` (new, replaces `LibraryViewModelMetadataTest`) — 3 tests covering favorites, mostPlayed, recentlyPlayed flows in `MetadataViewModel`

**Testing pass — Post-Phase 7** ✅ (see [[testing-design]])

A dedicated audit and implementation pass closed all coverage gaps identified after Phase 7. Work was delivered in five tiers:

- **Tier 1 (infrastructure)**: Deleted empty `PlayerRepositoryTest.kt`; relocated `PlayerViewModelTest.kt` to correct `ui.player` package; sharpened blank-name test; restored commented-out error assertion via Turbine.
- **Tier 2 (unit test gaps)**: Added `getAllSongsCallCount`/`searchSongsCallCount` to `FakeSongRepository`; 4 new `PlayerViewModel` event tests (`AddToQueue`, `PlayNext`, `RemoveFromQueue`, `ReorderQueue`) + 3 `currentSongRating` tests; 3 search-routing tests and 6 sort-order tests in `LibraryViewModelTest`; 2 `onAppResumed` tests.
- **Tier 3 (Room DAO)**: `SongDaoTest` — 27 tests (all queries, search `LIKE` predicates, `upsertSongs` conflict behaviour, `getFavoriteSongs`, `getMostPlayedSongs`, `applySyncDelta`). `PlaylistDaoTest` — 19 tests (soft-delete filter, `getAllPlaylistsWithCount` JOIN, position ordering, clear/replace). Fixed `LibraryScreenTest` broken by Phase 7 signature changes.
- **Tier 4 (Compose UI)**: `NowPlayingScreenContentTest` expanded to 7 tests (play/pause, skip, back navigation, rating display); new `PlaylistsScreenContentTest` (4), `SettingsScreenContentTest` (8), `AlbumDetailScreenContentTest` (4), `ArtistDetailScreenContentTest` (4).
- **Tier 5 (integration)**: `FakeSyncRepository` created; `SyncOrchestratorTest` — 14 tests covering the signed-out guard, push delta detection, pull conflict application, remote playlist creation/skip-if-deleted, history merge, error status, and status transitions.

**Final test counts**: 110 JVM unit tests (`./gradlew test`); 78 instrumented tests (`./gradlew connectedAndroidTest`); 188 total. Instrumented tests compile cleanly and assertions have been audited against production source; execution requires a connected device or emulator.

### Test libraries

| Library                       | Purpose                                                                                  | Scope                                              |
|-------------------------------|------------------------------------------------------------------------------------------|----------------------------------------------------|
| JUnit 5                       | Test runner and assertions                                                               | `testImplementation`                               |
| Turbine                       | Testing Kotlin Flows (`StateFlow` assertions)                                            | `testImplementation`                               |
| kotlinx-coroutines-test       | Deterministic coroutine execution                                                        | `testImplementation` + `androidTestImplementation` |
| MockK 1.14.9                  | Mocking concrete classes with Android dependencies (e.g. `SyncOrchestrator` + `Context`) | `testImplementation`                               |
| Compose UI Test (junit4)      | `createAndroidComposeRule` for screen-level UI assertions                                | `androidTestImplementation`                        |
| Room Testing                  | `Room.inMemoryDatabaseBuilder` for DAO tests                                             | `androidTestImplementation`                        |
| AndroidX Test (JUnit4 runner) | `@RunWith(AndroidJUnit4::class)` for instrumented tests                                  | `androidTestImplementation`                        |

---

## CI/CD

GitHub Actions pipeline for automated builds, tests, and releases. **Implemented** — see `.github/workflows/` and `docs/features/ci-cd/ci-cd-plan.md`.

### Workflows

| Workflow | File | Trigger | What it does |
|----------|------|---------|--------------|
| CI Shared | `ci-shared.yml` | `workflow_call` | Build, unit tests, lint, artifact uploads |
| CI | `ci.yml` | Push / PR (all branches) | Calls CI Shared |
| CI Main | `ci-main.yml` | Push to `master` | CI Shared + instrumented tests + release APK artifact |
| Release | `release.yml` | `v*` tag push | Signed APK/AAB + GitHub Release |

### Getting APK to device

1. **Per-commit**: Download `release-apk` artifact from Actions tab via GitHub mobile app
2. **Tagged release**: `git tag v0.1.0 && git push origin v0.1.0` → download APK from GitHub Release page

### Required GitHub Secrets

| Secret | Description |
|--------|-------------|
| `GOOGLE_SERVICES_JSON` | Base64-encoded `app/google-services.json` |
| `RELEASE_KEYSTORE` | Base64-encoded release `.jks` file |
| `RELEASE_KEYSTORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_ALIAS` | Key alias |
| `RELEASE_KEY_PASSWORD` | Key password |

Encode a file: `base64 -w 0 < file > file.b64` (Linux) or `certutil -encode file file.b64` (Windows).

---

## Key Libraries by Phase

| Phase                     | Libraries                                                                     |
|---------------------------|-------------------------------------------------------------------------------|
| 1 — Library               | Room, Coil (album art), Hilt, Activity Result API (permissions)               |
| 2 — Playback              | Media3 (ExoPlayer, Session, UI), kotlinx-coroutines-guava, reorderable        |
| 3 — Navigation            | (no new libraries)                                                            |
| 4 — Playlists             | (Room — already added)                                                        |
| 5 — Metadata              | (Room — already added)                                                        |
| 6 — Sync                  | Firebase Auth, Cloud Firestore, Google Play Services Auth, MockK (tests)      |
| 7 — Polish                | (no new libraries)                                                            |
| 8 — External Integrations | XML parsing (kotlinx.serialization or built-in), Retrofit (YouTube Music API) |
| Testing (all phases)      | JUnit 5, Turbine, kotlinx-coroutines-test, Compose UI Test, Hilt Testing      |

---

## Future Improvements

Features to consider after the core phases and external integrations are complete, ordered by priority.

1. **Gapless playback / crossfade** — Seamless transitions between tracks. Media3 supports gapless natively; crossfade requires mixing two player instances or using audio effects.
2. **Sleep timer** — Stop playback after a user-defined duration or at end of current track/album. Simple countdown timer that pauses the player.
3. **Equalizer** — Built-in audio equalizer and presets. Media3 supports Android's `AudioEffect` APIs (EQ, bass boost, virtualizer).
4. **Lyrics display** — Show lyrics on the now-playing screen. Read embedded lyrics from audio file tags first, with optional fetch from an external lyrics API.
5. **Last.fm scrobbling** — Track listening history on Last.fm. Fits naturally into the plugin architecture as another `SyncProvider` implementation.
