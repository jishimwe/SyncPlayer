---
type: guide
tags:
  - type/guide
---

# Architecture

SyncPlayer follows the MVVM (Model-View-ViewModel) architecture pattern with a single Activity and Jetpack Compose for UI.

## High-Level Overview

```mermaid
flowchart TD
    UI["**UI Layer** (Compose)\nScreens · Composables · ViewModels"]
    Domain["**Domain Layer** (optional)\nUse Cases · Entities"]
    Data["**Data Layer**\nRepositories · Data Sources"]
    DB["**Local Database**\nRoom · MediaStore Scanner"]

    UI -->|"StateFlow / Events"| Domain
    Domain --> Data
    Data --> DB
```

## Package Structure

Packages, with only the files worth knowing by name. The code is the full list.

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/                     # One package per feature
│   ├── home/               # HomeScreen and its pager; tabs/ holds one screen per library tab
│   ├── albumdetail/        # AlbumDetailScreen
│   ├── artistdetail/       # ArtistDetailScreen
│   ├── playlists/          # PlaylistDetailScreen, PlaylistViewModel, SongPickerSheet
│   ├── player/             # NowPlayingScreen, PlayerViewModel, PlayerSheetState, PlaybackState
│   ├── songdetails/        # SongDetailsSheet, opened from a song's menu
│   ├── rating/             # RateSongsSheet, for rating a selection
│   ├── selection/          # SelectionState: which rows select mode has ticked
│   ├── permission/         # PermissionScreen: READ_MEDIA_AUDIO permission flow
│   ├── settings/           # SettingsScreen: sign-in, sync status, manual sync
│   ├── widget/             # NowPlayingWidget (Glance) and its updater
│   ├── navigation/         # NavGraph, Screens (routes, LibraryTab), PlayerSheetPanel,
│   │                       #   LibraryStatusLine, TopBarComponents (CustomTabRow)
│   ├── shared/             # LibraryViewModel, MetadataViewModel, and what the detail screens
│   │                       #   share: DetailSeamScaffold, DetailGround, DetailBlocks
│   ├── components/         # Used across screens: ListRow, SongItem, LibraryTile, LibraryGrid,
│   │                       #   LibraryStrip, LetterHeader, MiniPlayer, QueueSheet, PlayerControls
│   └── theme/              # Color, Theme, Type, Dimens, MotionTokens, Modifiers
├── data/                   # Repositories (interface + Impl), MediaStoreScanner, LibraryReconciler
│   ├── local/              # Room: SyncPlayerDatabase, DAOs, migrations, some entities
│   ├── sync/               # Firebase: SyncOrchestrator, SyncRepository, ConflictResolver,
│   │                       #   SongFingerprint; SyncScheduler and SyncWorker run it (WorkManager)
│   ├── m3u/                # M3U import and export
│   └── remote/             # ArtistImageService (Deezer)
├── model/                  # Song, Album, Artist, Playlist, QueueItem; some are Room entities
├── service/                # PlaybackService, MediaBrowseTree (Android Auto), PlayCountTracker
├── util/                   # Non-UI utilities (DurationFormatter, LetterKey, Logger…)
├── di/                     # Hilt modules: AppModule, DatabaseModule, DataStoreModule, SyncModule
├── MainActivity.kt         # Single activity; onResume asks SyncScheduler for a sync
└── SyncPlayerApplication.kt
```

## Layer Responsibilities

### UI Layer

**Location**: `ui/`

**Responsibilities**:
- Display data to the user
- Handle user interactions
- Observe state from ViewModels
- Navigate between screens

**Components**:
- **Screens**: Top-level composables that obtain ViewModels via Hilt
- **ScreenContent**: Stateless composables that receive state/events for testing
- **ViewModels**: Hold UI state, handle events, call repositories
- **UI State**: Data classes representing screen state
- **Events**: Sealed interfaces for user actions

**Example** (simplified from `HomeScreen.kt` and `LibraryViewModel.kt`):
```kotlin
// Screen composable — obtains ViewModels, collects state, delegates to content
@Composable
fun HomeScreen(
    tabPagerState: PagerState,
    onNavigateToAlbumDetail: (AlbumKey) -> Unit,
    // ... other navigation callbacks
    libraryViewModel: LibraryViewModel = activityViewModel(),
    metadataViewModel: MetadataViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    PermissionScreen {
        val libraryUiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
        val metadataUiState by metadataViewModel.uiState.collectAsStateWithLifecycle()
        val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
        HomeScreenContent(
            pagerState = tabPagerState,
            uiState = HomeUiState(libraryUiState, metadataUiState, playerUiState, /* ... */),
            onEvent = { event -> handleHomeEvent(event, /* ... */) },
        )
    }
}

// Testable content composable — pure, receives all state
@Composable
fun HomeScreenContent(
    uiState: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    pagerState: PagerState,
    // ...
) {
    HorizontalPager(state = pagerState) { page ->  // in HomeScreenPager.kt
        when (tab[page]) {
            LibraryTab.SONGS -> SongsTabScreenContent(...)
            LibraryTab.ALBUMS -> AlbumsTabScreenContent(...)
            // ...
        }
    }
}

// ViewModel — combines reactive flows into a single UiState
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val songRepository: SongRepository,
    private val artistImageRepository: ArtistImageRepository,
    // ...
) : ViewModel() {
    val uiState: StateFlow<LibraryUiState> =
        combine(songsFlow, albumsFlow, artistsFlow, refreshError) { songs, albums, artists, error ->
            // ...
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)
}
```

**Note**: ViewModels are scoped to the Activity (`activityViewModel()`, in `ui/shared/`) so they survive navigation between screens and are shared across HomeScreen, detail screens, and NavGraph.

### Domain Layer (Future)

**Location**: `domain/` (not yet implemented)

**Responsibilities**:
- Business logic
- Use cases / interactors
- Domain models

**Note**: Currently, business logic lives in ViewModels and Repositories. As the app grows, we may extract complex logic into use cases.

### Data Layer

**Location**: `data/`

**Responsibilities**:
- Single source of truth for data
- Coordinate between local database and MediaStore
- Expose data via repositories
- Data transformation (entities ↔ models)

**Components**:
- **Repositories**: Interface + Impl pairs for testability (e.g., `SongRepository` / `SongRepositoryImpl`)
- **DAOs**: Database access objects (Room)
- **Entities**: Room database tables
- **Data sources**: MediaStore scanner, Deezer API (artist images), Firebase (sync)

**Repositories**:

| Repository | Purpose |
|------------|---------|
| `SongRepository` | Song, album, artist CRUD; search; metadata (ratings, play counts) |
| `PlayerRepository` | Media3 playback control (play, pause, skip, queue, shuffle, repeat) |
| `PlaylistRepository` | Playlist CRUD, song associations, reorder |
| `ArtistImageRepository` | Deezer artist image fetch + local cache |
| `AuthRepository` | Firebase Auth sign-in/out |
| `SyncRepository` | Firestore push/pull for metadata sync |

**Example**:
```kotlin
// Repository interface (for testability — fakes in tests)
interface SongRepository {
    fun getAllSongs(): Flow<List<Song>>
    fun searchSongs(query: String): Flow<List<Song>>
    suspend fun refreshLibrary()
    suspend fun setRating(songId: Long, rating: Rating)
    // ...
}

// Implementation
class SongRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val mediaStoreScanner: MediaStoreScanner,
) : SongRepository {
    override fun getAllSongs(): Flow<List<Song>> = songDao.getAllSongs()
    override suspend fun refreshLibrary() {
        val songs = mediaStoreScanner.scan()
        songDao.upsertSongs(songs)
    }
}
```

### Model Layer

**Location**: `model/`

**Responsibilities**:
- Domain data classes
- Shared across layers
- Pure data, no logic

**Example**:
```kotlin
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val filePath: String,
    val albumArtUri: String?
)
```

## Data Flow

### Unidirectional Data Flow

```
User Interaction → Event → ViewModel → Repository → Database
                                ↓
                            StateFlow
                                ↓
                          UI Update
```

1. User interacts with UI (e.g., clicks a song)
2. UI emits an event to ViewModel
3. ViewModel processes event, calls repository if needed
4. Repository updates database
5. Database change flows back through repository
6. ViewModel updates StateFlow
7. UI recomposes with new state

### Example Flow: Playing a Song

```
1. User taps a song on the Songs tab
2. HomeScreen passes it on: playerViewModel.onEvent(PlayerEvent.PlaySongs(songs, index))
3. PlayerRepository starts playback through the MediaController
4. PlaybackService plays it. PlayCountTracker counts the play once enough of it was heard:
   songRepository.incrementPlayCount(songId)
5. Room emits the changed song
6. The ViewModels emit new state
7. UI shows the song playing, and later its new play count
```

## State Management

### StateFlow Pattern

All screen state is managed via `StateFlow<UiState>`:

```kotlin
private val _state = MutableStateFlow<LibraryUiState>(LibraryUiState.Loading)
val state: StateFlow<LibraryUiState> = _state.asStateFlow()
```

### State Variants

Use sealed interfaces for different states:

```kotlin
sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Loaded(
        val songs: List<Song>,
        val albums: List<Album>,
        val artists: List<Artist>,
    ) : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}
```

### Event Handling

Use sealed interfaces for user actions:

```kotlin
sealed interface LibraryEvent {
    data class SongClicked(val song: Song) : LibraryEvent
    data class FilterChanged(val filter: ArtistFilter) : LibraryEvent
    data object RefreshRequested : LibraryEvent
}

// In ViewModel
fun onEvent(event: LibraryEvent) {
    when (event) {
        is LibraryEvent.SongClicked -> handleSongClick(event.song)
        is LibraryEvent.FilterChanged -> applyFilter(event.filter)
        LibraryEvent.RefreshRequested -> refreshSongs()
    }
}
```

## Dependency Injection

Uses Hilt for dependency injection.

### Module Structure

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): SyncPlayerDatabase {
        return Room.databaseBuilder(
            context,
            SyncPlayerDatabase::class.java,
            "syncplayer.db"
        ).build()
    }
    
    @Provides
    fun provideSongDao(database: SyncPlayerDatabase): SongDao {
        return database.songDao()
    }
}
```

### ViewModel Injection

```kotlin
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: SongRepository
) : ViewModel()
```

## Navigation

Uses Jetpack Navigation Compose. The top-level navigation is a horizontal scrollable tab row over a `HorizontalPager` (it replaced the original bottom nav bar in the UI redesign). Now Playing is not a route: it is a draggable sheet over the whole graph.

### Current Routes

Defined in `ui/navigation/Screens.kt`:

| Route | Screen | Description |
|-------|--------|-------------|
| `home` | HomeScreen | HorizontalPager with 6 tabs: History, Favorites, Songs, Albums, Artists, Playlists |
| `album_detail?album={album}&artist={artist}` | AlbumDetailScreen | Songs in an album, identified by its `AlbumKey` |
| `artist_detail/{artistName}` | ArtistDetailScreen | Songs by an artist |
| `playlist_detail/{playlistId}/{playlistName}` | PlaylistDetailScreen | Songs in a playlist with reorder/add/remove |
| `settings` | SettingsScreen | Sign-in, sync status, manual sync trigger |

`NavGraph` keeps two pieces of persistent chrome over the current route:

- **On Home only**, unless the sheet is open or select mode is on: a `LibraryStatusLine` showing sync state, above a `CustomTabRow` that provides scrollable tab switching. Search is an inline filter field in `LibraryStrip`, above each list.
- **On every screen, while there is a current song**: the `PlayerSheetPanel`. Collapsed, it is the `MiniPlayer`; dragged or tapped open, it is `NowPlayingScreen`. `PlayerSheetState` holds how far open it is. In select mode the action bar takes the mini player's place.

### Basic Setup

Simplified from `NavGraph.kt`; the destinations themselves are in `NavGraphDestinations.kt`:

```kotlin
@Composable
fun NavGraph() {
    val navController = rememberNavController()
    Box {
        NavHost(navController = navController, startDestination = Screen.Home.route) {
            composable(Screen.Home.route) {
                HomeScreen(
                    tabPagerState = tabPagerState,
                    onNavigateToAlbumDetail = { key -> navController.navigate(...) },
                    onNavigateToArtistDetail = { name -> navController.navigate(...) },
                    // ...
                )
            }
            composable(Screen.AlbumDetail.route) { /* ... */ }
            composable(Screen.ArtistDetail.route) { /* ... */ }
            // ...
        }
        // Mini player and Now Playing: a sheet over the graph, not a route
        PlayerSheetPanel(sheetState = sheetState, /* ... */)
    }
}
```

## Testable Composables Pattern

Every screen follows this pattern for testability:

```kotlin
// 1. Screen composable (obtains ViewModel, collects state)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    SettingsScreenContent(
        uiState = uiState,
        snackbarMessage = snackbarMessage,
        onEvent = viewModel::onEvent,
    )
}

// 2. Content composable (pure, testable — all state is parameters)
@Composable
fun SettingsScreenContent(
    uiState: SettingsUiState,
    snackbarMessage: String?,
    onEvent: (SettingsEvent) -> Unit,
) {
    // UI implementation — no ViewModel references
}

// 3. Preview
@Preview
@Composable
private fun SettingsScreenPreview() {
    SyncPlayerTheme {
        SettingsScreenContent(
            uiState = SettingsUiState(/* sample data */),
            snackbarMessage = null,
            onEvent = {},
        )
    }
}
```

**Benefits**:
- Screen can be tested without DI
- Previews work with sample data
- Clear separation of concerns
- ViewModels can be unit tested independently

## Error Handling

### Repository Level

```kotlin
suspend fun getSongById(id: String): Result<Song> {
    return try {
        val song = songDao.getSongById(id)
        if (song != null) {
            Result.success(song.toModel())
        } else {
            Result.failure(NotFoundException("Song not found"))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}
```

### ViewModel Level

```kotlin
fun loadSongs() {
    viewModelScope.launch {
        _state.value = LibraryUiState.Loading
        repository.getSongs()
            .catch { error ->
                _state.value = LibraryUiState.Error(
                    message = error.message ?: "Unknown error"
                )
            }
            .collect { songs ->
                _state.value = LibraryUiState.Loaded(songs)
            }
    }
}
```

### UI Level

```kotlin
when (state) {
    LibraryUiState.Loading -> LoadingIndicator()
    is LibraryUiState.Loaded -> SongList(state.songs)
    is LibraryUiState.Error -> ErrorMessage(
        message = state.message,
        onRetry = { onEvent(LibraryEvent.RefreshRequested) }
    )
}
```

## Coroutines and Threading

### Repository

Use `Flow` for reactive data:
```kotlin
fun getSongs(): Flow<List<Song>> = songDao.getAllSongs()
    .map { entities -> entities.map { it.toModel() } }
```

Use `suspend` for one-time operations:
```kotlin
suspend fun addSong(song: Song) {
    songDao.insert(song.toEntity())
}
```

### ViewModel

Use `viewModelScope` for coroutines:
```kotlin
fun refreshSongs() {
    viewModelScope.launch {
        repository.scanMedia()
    }
}
```

### DAO

Room handles threading automatically for `suspend` and `Flow`:
```kotlin
@Query("SELECT * FROM songs")
fun getAllSongs(): Flow<List<SongEntity>>  // Observed on background thread

@Insert
suspend fun insert(song: SongEntity)  // Runs on background thread
```

## Future Architectural Considerations

### Domain Layer

As complexity grows, consider extracting use cases:
```kotlin
class GetFilteredSongsUseCase @Inject constructor(
    private val repository: SongRepository
) {
    operator fun invoke(filter: ArtistFilter): Flow<List<Song>> {
        return repository.getSongs()
            .map { songs -> songs.filter { it.matchesFilter(filter) } }
    }
}
```

### Offline-First with Sync

Implemented in Phase 6. Room is always the source of truth for reads. The `SyncOrchestrator` pushes local changes to Firestore and pulls remote changes on every app foreground.

```mermaid
flowchart LR
    Repo["Repository"]
    DB["Local DB\n(Room)"]
    UI["UI\n(StateFlow)"]
    Orch["SyncOrchestrator"]
    Cloud["Cloud Firestore\n(offline persistence)"]

    Repo --> DB
    DB --> UI
    DB <-->|"applySyncDelta"| Orch
    Orch <-->|"push / pull"| Cloud
```

**Conflict resolution per data type:**

| Field | Strategy |
|-------|----------|
| `playCount` | max-wins (can only grow) |
| `rating` | last-write-wins by `lastModified` |
| `lastPlayed` | max-wins |
| Playlist (name + songs) | last-write-wins per playlist |
| Listening history | append-only union merge |

**Song matching across devices:** Songs are identified by a SHA-256 fingerprint of `title + artist + album + duration-bucket`. MediaStore IDs are device-specific and are never synced.

### Multi-Module

If the app grows significantly, consider modularization:
```
:app                  # Application module
:feature:library      # Library feature module
:feature:player       # Player feature module
:core:database        # Shared database
:core:model           # Shared models
:core:ui              # Shared UI components
```
