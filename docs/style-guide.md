---
type: guide
tags:
  - type/guide
---

# Style Guide

Coding conventions and standards for SyncPlayer.

## General Principles

1. **Compose-first UI** — No XML layouts, no Fragments
2. **State hoisting** — ViewModels own state, composables receive it
3. **Unidirectional data flow** — State flows down, events flow up
4. **Package by feature** — Group related files under `ui/<feature>/`
5. **Prefer `StateFlow`** over `LiveData` for reactive state
6. **Coroutines** for async work — No callbacks, no RxJava
7. **Keep it simple** — Favor readability over cleverness

## Naming Conventions

### Composables

**Format:** `PascalCase`

**Screens:** `<Feature>Screen`
```kotlin
@Composable
fun LibraryScreen()

@Composable
fun PlayerScreen()

@Composable
fun PlaylistDetailScreen()
```

**Content variants:** `<Feature>ScreenContent`
```kotlin
@Composable
fun LibraryScreenContent(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit
)
```

**Reusable components:** Descriptive noun phrases
```kotlin
@Composable
fun SongListItem()

@Composable
fun AlbumCard()

@Composable
fun NowPlayingControls()
```

### ViewModels

**Format:** `<Feature>ViewModel`

```kotlin
class LibraryViewModel
class PlayerViewModel
class PlaylistDetailViewModel
```

### Repositories

**Format:** `<Feature>Repository`

```kotlin
interface SongRepository
class SongRepositoryImpl

interface PlaylistRepository
class PlaylistRepositoryImpl
```

### State Classes

**Format:** `<Feature>UiState`

```kotlin
sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Success(val songs: List<Song>) : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}
```

### Event Classes

**Format:** `<Feature>Event`

```kotlin
sealed interface LibraryEvent {
    data class SongClicked(val song: Song) : LibraryEvent
    data object RefreshRequested : LibraryEvent
}
```

### Data Classes

**Format:** `PascalCase` nouns

```kotlin
data class Song(...)
data class Album(...)
data class Playlist(...)
```

### Database Entities

**Format:** `<Model>Entity`

```kotlin
@Entity(tableName = "songs")
data class SongEntity(...)

@Entity(tableName = "playlists")
data class PlaylistEntity(...)
```

### DAOs

**Format:** `<Model>Dao`

```kotlin
@Dao
interface SongDao

@Dao
interface PlaylistDao
```

### Test Files

**Format:** `<ClassName>Test`

```kotlin
class LibraryViewModelTest
class SongRepositoryTest
```

### Constants and Enums

**Constants:** `UPPER_SNAKE_CASE`
```kotlin
const val DEFAULT_PAGE_SIZE = 20
const val MAX_RETRY_ATTEMPTS = 3
```

**Enums:** `PascalCase` for type, `PascalCase` for values
```kotlin
enum class SortOrder {
    Alphabetical,
    DateAdded,
    PlayCount
}
```

## File Organization

### One Screen or Component Per File

**Good:**
```
LibraryScreen.kt  → LibraryScreen composable
SongListItem.kt   → SongListItem composable
AlbumCard.kt      → AlbumCard composable
```

**What may share a file:** a screen and its `Content` variant (`HomeScreen.kt`), the sections of one
screen or component (`QueueSheetSections.kt`), and small helpers used only there:
```kotlin
// SongListItem.kt
@Composable
fun SongListItem(...) {
    // Uses SongArtwork internally
}

@Composable
private fun SongArtwork(...) {
    // Small helper used only by SongListItem
}
```

### Package Structure

**By feature under `ui/`:**
```
ui/
├── theme/            # Color, Theme, Type, Dimens, MotionTokens, Modifiers
├── shared/           # Shared ViewModels and detail components
│   ├── LibraryViewModel.kt
│   ├── MetadataViewModel.kt
│   ├── DetailSeamScaffold.kt
│   └── ...
├── albumdetail/      # Album detail screen + sub-components
├── artistdetail/     # Artist detail screen + sub-components
├── home/             # Main screen + tab screens
├── player/           # Now Playing, PlayerViewModel, events
├── playlists/        # Playlist list + detail, SongPickerSheet
├── settings/         # Settings screen + ViewModel
├── songdetails/      # Song details panel
├── rating/           # Rating a selection of songs
├── selection/        # Select-mode state
├── permission/       # Media permission screen
├── widget/           # Glance home screen widget
├── navigation/       # NavGraph, Screen routes, top tab row
└── components/       # Shared across features
    ├── SongItem.kt
    ├── MiniPlayer.kt
    └── ...
```

### ViewModel in Same Package as Screen

**Good:**
```
ui/player/
├── NowPlayingScreen.kt
├── PlayerViewModel.kt
```

**Bad:**
```
ui/player/NowPlayingScreen.kt
viewmodel/PlayerViewModel.kt  # Don't separate
```

### Max 300 Lines Per File

If a file exceeds 300 lines, split it:

**Before:**
```kotlin
// LibraryScreen.kt (500 lines)
```

**After:**
```kotlin
// LibraryScreen.kt (200 lines)
// SongList.kt (150 lines)
// LibraryTopBar.kt (100 lines)
```

Split along a real seam, as `QueueSheet` / `QueueSheetSections` / `QueueSheetHelpers` does.

**Exceptions**, decided file by file under #37 (DEBT-3). `CLAUDE.md` and `scripts/facts.sh` list the same
files, so change all three together.

- `data/PlayerRepositoryImpl.kt`: one cohesive state machine wrapping a single `MediaController`
  (listener callbacks, position ticking, queue mutation, state restore). It has no natural split seam
  the way a UI screen has; splitting it would add collaborator classes to the most bug-sensitive path
  in the app for line count alone.
- `ui/components/PlayerControls.kt`: one composable drawing one transport row. Its four private
  helpers (`ToggleControl`, `FlatControl`, `ControlIcon`, `PlayPauseBlock`) each draw a piece of that
  row and are called from nowhere else, so there is no second component to split toward.
- `ui/navigation/NavGraph.kt`: what is left after the destinations, the player sheet panel, the status
  line, the tab row and the Now Playing intent effect were carved out. It wires them together through
  shared local state (tab pager, sheet and its drag channel, overlay inset, select mode, playlist
  picker); splitting the wiring means passing that state across files.
- `ui/components/MiniPlayerSections.kt`: already the sections half of the mini player's composable /
  sections / helpers split, with one composable per part of the bar (cover, now band, seam, next band).
  The only cut left is a file per part.

## Code Style

### Follow Kotlin Conventions

Use [Kotlin Coding Conventions](https://kotlinlang.org/docs/coding-conventions.html):

- 4 spaces for indentation
- Max 120 characters per line
- Use trailing commas in multi-line declarations
- Prefer expression functions for single expressions

### Expression Functions

**Good:**
```kotlin
fun getSongTitle(song: Song): String = song.title

fun isPlaying(): Boolean = playbackState == PlaybackState.PLAYING
```

**Avoid:**
```kotlin
fun getSongTitle(song: Song): String {
    return song.title  // Unnecessary braces
}
```

### Trailing Commas

Use trailing commas in multi-line structures:

```kotlin
data class Song(
    val id: String,
    val title: String,
    val artist: String,  // ← Trailing comma
)

@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,  // ← Trailing comma
) {
    // ...
}
```

### Data Classes for State

Use data classes for state and models:

```kotlin
data class LibraryUiState(
    val songs: List<Song> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)
```

### Sealed Interfaces for State Variants

Prefer sealed interfaces over sealed classes:

```kotlin
// ✅ Good
sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Success(val songs: List<Song>) : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}

// ❌ Avoid
sealed class LibraryUiState {
    object Loading : LibraryUiState()
    data class Success(val songs: List<Song>) : LibraryUiState()
}
```

### Extension Functions

Use when natural and improves readability:

```kotlin
// ✅ Good
fun SongEntity.toModel(): Song = Song(
    id = id,
    title = title,
    // ...
)

fun Song.toEntity(): SongEntity = SongEntity(
    id = id,
    title = title,
    // ...
)

// ❌ Avoid forcing it
fun String.toSong(): Song {  // Weird extension
    // ...
}
```

## Comments

### When to Comment

**Do comment:**
- Non-obvious logic or algorithms
- Workarounds for bugs
- Complex business rules
- Why something is done a certain way (if not obvious)

**Don't comment:**
- Self-explanatory code
- Obvious function names
- What the code does (code should show that)

### Examples

**Good:**
```kotlin
// Use exponential backoff to avoid overwhelming the server
// after multiple failed sync attempts
private fun calculateRetryDelay(attempt: Int): Long {
    return (2.0.pow(attempt) * 1000).toLong()
}

// MediaStore requires READ_EXTERNAL_STORAGE on API < 33,
// READ_MEDIA_AUDIO on API >= 33
private fun getRequiredPermission(): String {
    return if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
}
```

**Bad:**
```kotlin
// Get song by ID
fun getSongById(id: String): Song {  // Function name already says this
    // ...
}

// Increment play count
playCount++  // Obviously incrementing
```

### TODOs

Format: `// TODO: Description`

```kotlin
// TODO: Add pagination when song library exceeds 1000 items
fun loadSongs() {
    // ...
}
```

## Compose Patterns

### Callback Parameter Types

Child composables should use the **simplest callback signature that fits**:

```kotlin
// Use () -> Unit when the child just signals an event — the parent has all context
@Composable
fun PlaylistListItem(
    playlist: Playlist,
    onRename: () -> Unit,    // parent captured `playlist` in scope
    onDelete: () -> Unit,
)

// Use (T) -> Unit when the child generates new data the parent doesn't have
@Composable
fun RenamePlaylistDialog(
    playlist: Playlist,
    onRename: (newName: String) -> Unit,   // child produced the new name
    onDismiss: () -> Unit,
)
```

### Dialog Placement

Always place dialogs **outside** `Scaffold` content blocks. Inside `when` or conditional expressions, early returns can prevent the dialog composable from ever being reached:

```kotlin
// ✅ Good — dialogs outside Scaffold
Scaffold { ... }
if (showRenameDialog) RenameDialog(...)
if (showDeleteDialog) DeleteDialog(...)

// ❌ Bad — dialog inside Scaffold content (can be skipped by early return in `when`)
Scaffold { padding ->
    when (state) {
        is Loaded -> { ... }
    }
    if (showDialog) Dialog(...)  // may never compose if `when` returns early
}
```

### ModalBottomSheet Layout

When a `ModalBottomSheet` contains both a scrollable list and a button, use `weight(1f)` on the `LazyColumn` so the button stays pinned at the bottom:

```kotlin
Column {
    LazyColumn(modifier = Modifier.weight(1f)) { ... }
    Button(onClick = onConfirm) { Text("Confirm") }   // always visible
}
```

### State Hoisting

Composables should be stateless and receive state via parameters:

```kotlin
// ✅ Good - stateless
@Composable
fun SongListItem(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // ...
}

// ❌ Bad - stateful
@Composable
fun SongListItem(song: Song) {
    var isPlaying by remember { mutableStateOf(false) }  // Don't manage state here
    // ...
}
```

### Testable Composables

Every screen has two composables:

```kotlin
// 1. Screen (uses ViewModel)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LibraryScreenContent(
        state = state,
        onEvent = viewModel::onEvent
    )
}

// 2. Content (pure, testable, previewable)
@Composable
fun LibraryScreenContent(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit
) {
    // UI implementation
}
```

### Modifier Parameter

Always include `modifier: Modifier = Modifier` as last parameter:

```kotlin
@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier  // ← Last parameter, default value
) {
    Row(modifier = modifier) {  // ← Use it on root element
        // ...
    }
}
```

### Remember Keys

Use keys when remembering based on dynamic values:

```kotlin
// ✅ Good
val scrollState = rememberLazyListState(
    initialFirstVisibleItemIndex = remember(songs) { 
        songs.indexOfFirst { it.id == currentSongId }
    }
)

// ❌ Bad - will only calculate once
val scrollState = rememberLazyListState(
    initialFirstVisibleItemIndex = songs.indexOfFirst { it.id == currentSongId }
)
```

## ViewModel Patterns

### StateFlow for UI State

```kotlin
class LibraryViewModel @Inject constructor(
    private val repository: SongRepository
) : ViewModel() {
    
    private val _state = MutableStateFlow<LibraryUiState>(LibraryUiState.Loading)
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()
    
    fun onEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.SongClicked -> handleSongClick(event.song)
            // ...
        }
    }
}
```

### Single Event Handler

Use a single `onEvent` function instead of multiple callbacks:

```kotlin
// ✅ Good
sealed interface LibraryEvent {
    data class SongClicked(val song: Song) : LibraryEvent
    data class FilterChanged(val filter: String) : LibraryEvent
}

fun onEvent(event: LibraryEvent) {
    when (event) {
        is LibraryEvent.SongClicked -> handleSongClick(event.song)
        is LibraryEvent.FilterChanged -> applyFilter(event.filter)
    }
}

// ❌ Bad - multiple callbacks
class LibraryViewModel {
    fun onSongClicked(song: Song) { }
    fun onFilterChanged(filter: String) { }
    fun onRefreshRequested() { }
    // Harder to track and test
}
```

### Loading Data

```kotlin
init {
    loadSongs()
}

private fun loadSongs() {
    viewModelScope.launch {
        _state.value = LibraryUiState.Loading
        repository.getSongs()
            .catch { error ->
                _state.value = LibraryUiState.Error(
                    message = error.message ?: "Unknown error"
                )
            }
            .collect { songs ->
                _state.value = LibraryUiState.Success(songs)
            }
    }
}
```

## Repository Patterns

### Flow for Reactive Data

```kotlin
interface SongRepository {
    fun getSongs(): Flow<List<Song>>
    fun getSongById(id: String): Flow<Song?>
}
```

### Suspend for One-Time Operations

```kotlin
interface SongRepository {
    suspend fun addSong(song: Song)
    suspend fun deleteSong(id: String)
    suspend fun incrementPlayCount(id: String)
}
```

### Mapping Entities to Models

```kotlin
class SongRepositoryImpl @Inject constructor(
    private val songDao: SongDao
) : SongRepository {
    
    override fun getSongs(): Flow<List<Song>> {
        return songDao.getAllSongs()
            .map { entities -> entities.map { it.toModel() } }
    }
}

private fun SongEntity.toModel(): Song = Song(
    id = id,
    title = title,
    artist = artist,
    // ...
)
```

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
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
```

### Caught exceptions and logging

1. In a `suspend` context, `catch (e: CancellationException) { throw e }` comes first.
2. Every other catch logs, or carries a comment saying why silence is right.
3. Log once, where the failure is handled. Do not log and rethrow.
4. Repeating failures log on change, not per item.
5. Do not use `runCatching` around suspending calls: it swallows cancellation.

| Call | Use it for | Release |
|---|---|---|
| `logD` | Developer trace. The only call that may name songs, artists, playlists or paths | stripped |
| `logI(LogTag.X, …)` | One line per milestone | kept |
| `logW(LogTag.X, …)` | Something was wrong and the app carried on degraded | kept |
| `logE(LogTag.X, …, e)` | An operation the user or a schedule asked for failed | kept |

Never log an ID token, an email address, a display name or a full uid, in any build. The messages of exceptions
we throw ourselves follow the same rule, because `logE` prints them.

### ViewModel Level

```kotlin
private fun loadSongs() {
    viewModelScope.launch {
        _state.value = LibraryUiState.Loading
        repository.getSongs()
            .catch { error ->
                _state.value = LibraryUiState.Error(
                    message = error.message ?: "Unknown error"
                )
            }
            .collect { songs ->
                _state.value = LibraryUiState.Success(songs)
            }
    }
}
```

### UI Level

```kotlin
when (state) {
    LibraryUiState.Loading -> {
        LoadingIndicator()
    }
    is LibraryUiState.Success -> {
        SongList(songs = state.songs)
    }
    is LibraryUiState.Error -> {
        ErrorMessage(
            message = state.message,
            onRetry = { onEvent(LibraryEvent.RefreshRequested) }
        )
    }
}
```

## Resources

### String Resources

Never hardcode user-facing strings:

```kotlin
// ❌ Bad
Text("No songs found")

// ✅ Good
Text(stringResource(R.string.library_empty_state))
```

### Color and Dimension Resources

Use Material Theme values:

```kotlin
// ✅ Good
Text(
    text = song.title,
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurface
)

// ❌ Bad
Text(
    text = song.title,
    fontSize = 16.sp,  // Use typography
    color = Color.Black  // Use colorScheme
)
```

## Testing

### ViewModel Tests

```kotlin
class LibraryViewModelTest {
    
    @Test
    fun `initial state is loading`() = runTest {
        val viewModel = LibraryViewModel(fakeRepository)
        
        assertEquals(LibraryUiState.Loading, viewModel.state.value)
    }
    
    @Test
    fun `loads songs successfully`() = runTest {
        val songs = listOf(testSong1, testSong2)
        val repository = FakeSongRepository(songs)
        val viewModel = LibraryViewModel(repository)
        
        viewModel.state.test {
            assertEquals(LibraryUiState.Loading, awaitItem())
            assertEquals(LibraryUiState.Success(songs), awaitItem())
        }
    }
}
```

### Use Turbine for Flow Testing

```kotlin
@Test
fun `emits songs when loaded`() = runTest {
    repository.getSongs().test {
        assertEquals(emptyList(), awaitItem())
        repository.addSong(testSong)
        assertEquals(listOf(testSong), awaitItem())
    }
}
```

## Anti-Patterns to Avoid

### ❌ Don't Use XML Layouts

Compose only. No `activity_main.xml`, no `fragment_library.xml`.

### ❌ Don't Use LiveData

Use `StateFlow` for consistency:

```kotlin
// ❌ Bad
private val _songs = MutableLiveData<List<Song>>()
val songs: LiveData<List<Song>> = _songs

// ✅ Good
private val _songs = MutableStateFlow<List<Song>>(emptyList())
val songs: StateFlow<List<Song>> = _songs.asStateFlow()
```

### ❌ Don't Use Fragments

Navigation Compose only. No `Fragment`, no `FragmentManager`.

### ❌ Don't Hardcode Strings

Use string resources.

### ❌ Don't Create God Classes

Keep files under 300 lines. Extract components/functions when needed.

### ❌ Don't Make Drive-By Refactors

Stay focused on the requested change. No "while I'm here" changes.

### ❌ Don't Use Deprecated APIs

- No `AsyncTask`
- No `Handler` (use coroutines)
- No `TabRow` (use `PrimaryTabRow`)
- No `GoogleSignInClient` (use Android Credential Manager — `minSdk 34` makes it available unconditionally)

### ❌ Don't Pass Context to ViewModels

ViewModels should be context-free. When an operation requires a `Context` (e.g., CredentialManager, ActivityResultLauncher), keep it in the composable and pass the result to the ViewModel as an event:

```kotlin
// ✅ Good — composable owns Context, ViewModel owns logic
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SettingsScreenContent(
        onSignIn = {
            scope.launch {
                val result = credentialManager.getCredential(context, request)
                viewModel.onEvent(SettingsEvent.SignInWithToken(result.idToken))
            }
        }
    )
}

// ❌ Bad — ViewModel takes Context
class SettingsViewModel(...) : ViewModel() {
    fun signIn(context: Context) { ... }  // Don't do this
}
```

### ❌ Don't Hardcode Dependency Versions

Use `gradle/libs.versions.toml`.

## Code Review Checklist

Before considering code complete:

- ✅ Follows naming conventions
- ✅ Testable composable pattern used (Screen + ScreenContent)
- ✅ No hardcoded strings
- ✅ Error states handled in UI
- ✅ Files under 300 lines
- ✅ No drive-by refactors
- ✅ `assembleDebug` succeeds
- ✅ `test` passes
- ✅ No new warnings
