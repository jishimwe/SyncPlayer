---
type: guide
tags:
  - type/guide
---

# Coding Guidelines

Guidelines extracted from official Android, Jetpack Compose, and Kotlin sources, filtered for
what's actionable in this project. Complements [[style-guide]] (project conventions) and
[[architecture]] (structural decisions).

**Sources:**
- [Kotlin Coding Conventions](https://kotlinlang.org/docs/coding-conventions.html)
- [Android Kotlin Style Guide](https://developer.android.com/kotlin/style-guide)
- [Compose API Guidelines](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/docs/compose-api-guidelines.md)
- [Compose Component API Guidelines](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/docs/compose-component-api-guidelines.md)
- [Compose Performance Best Practices](https://developer.android.com/develop/ui/compose/performance/bestpractices)
- [Android Architecture Recommendations](https://developer.android.com/topic/architecture/recommendations)
- [Compose Side-Effects](https://developer.android.com/develop/ui/compose/side-effects)

---

## 1. Kotlin Language

### Formatting

| Rule | Value | Notes |
|------|-------|-------|
| Indentation | 4 spaces, no tabs | Already enforced by ktlint |
| Column limit | 100 characters | Official standard; exceptions for URLs, imports |
| Braces | K&R style (opening brace on same line) | |
| Semicolons | Never | |
| Wildcard imports | Never | Sort imports alphabetically (ASCII) |
| Trailing commas | Always in multi-line declarations | Cleaner diffs, easier reordering |

### Immutability

Prefer immutable data everywhere:

```kotlin
// Prefer val
val songs: List<Song> = emptyList()

// Prefer immutable collection interfaces in function signatures
fun validateSongs(songs: List<Song>) { ... }   // not MutableList
fun lookupArtists(names: Set<String>) { ... }   // not HashSet
```

### Default Parameters Over Overloads

```kotlin
// Prefer
fun playSongs(songs: List<Song>, startIndex: Int = 0) { ... }

// Over
fun playSongs(songs: List<Song>) = playSongs(songs, 0)
fun playSongs(songs: List<Song>, startIndex: Int) { ... }
```

### Named Arguments

Use for functions with multiple same-type parameters or boolean flags:

```kotlin
// Ambiguous without names
playerRepository.reorderQueue("queue-7", 3)

// Clear with names
playerRepository.reorderQueue(queueItemId = "queue-7", newPosition = 3)
```

### Expression Bodies

Use for single-expression functions; omit braces:

```kotlin
fun getSongsByAlbum(albumId: Long): Flow<List<Song>> = songRepository.getSongsByAlbum(albumId)

fun isPlaying(): Boolean = playbackState == PlaybackState.PLAYING
```

### Scope Functions

| Function | Use when |
|----------|----------|
| `let` | Transform nullable or chain result |
| `apply` | Configure an object at creation |
| `also` | Side-effect without changing object (logging) |
| `run` / `with` | Group operations on an object |

Avoid nesting scope functions — flatten with local `val` instead.

### Modifier Order

Follow the official ordering for declaration modifiers:

```
public/protected/private/internal
expect/actual
final/open/abstract/sealed/const
external
override
lateinit
tailrec
vararg
suspend
inner
enum/annotation/fun
companion
inline/value
infix
operator
data
```

Place annotations before all modifiers:

```kotlin
@Named("Foo")
private val foo: Foo
```

### Acronym Casing

Treat acronyms as words — capitalize only the first letter (except two-letter acronyms):

| Prose | Correct | Incorrect |
|-------|---------|-----------|
| XML HTTP request | `XmlHttpRequest` | `XMLHTTPRequest` |
| new customer ID | `newCustomerId` | `newCustomerID` |
| supports IPv6 on iOS | `supportsIpv6OnIos` | `supportsIPv6OnIOS` |
| IO stream | `IOStream` | `IoStream` |

---

## 2. Compose API

### Composable Naming

| Kind | Convention | Example |
|------|-----------|---------|
| Emits UI (returns `Unit`) | `PascalCase` noun | `SongListItem`, `MiniPlayer` |
| Returns a value | `camelCase` verb | `rememberLazyListState()` |
| Returns remembered mutable object | Prefix with `remember` | `rememberPlayerSheetState()` |

### Parameter Ordering

Follow this strict sequence in every composable:

```kotlin
@Composable
fun SongItem(
    // 1. Required parameters (no defaults)
    song: Song,
    onClick: () -> Unit,
    // 2. modifier — always first optional parameter
    modifier: Modifier = Modifier,
    // 3. Optional parameters (with defaults)
    isPlaying: Boolean = false,
    showRating: Boolean = false,
    // 4. Trailing @Composable lambda (last)
    content: @Composable () -> Unit = {},
)
```

### Modifier Rules

- Exactly **one** `modifier` parameter per composable, named `modifier`
- Default to `Modifier` (the empty companion)
- Apply to the **root** layout element
- Never prepend to the user-provided modifier — only append:

```kotlin
@Composable
fun SongListItem(
    modifier: Modifier = Modifier,
) {
    // Append internal modifiers after the caller's modifier
    Row(modifier = modifier.fillMaxWidth().height(72.dp)) { ... }
}
```

### Emit XOR Return

A composable must either emit UI nodes **or** return a value — never both:

```kotlin
// Correct: emits UI, returns Unit
@Composable
fun SongListItem(song: Song) { ... }

// Correct: returns value, does not emit
@Composable
fun rememberPlayerSheetState(): PlayerSheetState { ... }

// Wrong: emits UI AND returns a value
@Composable
fun SongListItem(song: Song): Size { ... }
```

### Slot APIs

Prefer `@Composable` lambda parameters ("slots") over typed parameters when the caller
needs flexibility:

```kotlin
// Prefer: caller chooses what to render
@Composable
fun DetailScreen(
    heroContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
)

// Avoid: locks caller into a String
@Composable
fun DetailScreen(
    title: String,
    subtitle: String,
)
```

Use scope types to communicate layout expectations:

```kotlin
content: @Composable ColumnScope.() -> Unit
```

### Stability

For types that Compose uses as state, annotate for better recomposition skipping:

- `@Immutable` — all public properties are `val` and never change
- `@Stable` — mutable but changes are observable via Compose's snapshot system

Our model classes (`Song`, `Album`, `Artist`, `Playlist`) are `data class` with only `val`
properties, so the Compose compiler already treats them as stable.

### Constants in Compose

Compose convention uses `PascalCase` for deeply immutable constants (not `UPPER_SNAKE_CASE`):

```kotlin
// Compose convention
object MotionTokens {
    val DurationShort4 = 200
    val DurationMedium2 = 400
}

// Standard Kotlin convention (non-Compose)
const val MAX_RETRY_ATTEMPTS = 3
```

Both are acceptable; use `PascalCase` in theme/design token objects and `UPPER_SNAKE_CASE`
for constants elsewhere.

---

## 3. Compose Performance

### Cache Expensive Calculations

Computations in composable bodies run every recomposition. Use `remember` with keys:

```kotlin
// Runs sort every recomposition
LazyColumn {
    items(songs.sortedBy { it.title }) { ... }
}

// Sorts once, re-sorts only when songs change
val sortedSongs = remember(songs) { songs.sortedBy { it.title } }
LazyColumn {
    items(sortedSongs) { ... }
}
```

Even better: move the sort into the ViewModel (already done in `LibraryViewModel`).

### Always Provide Lazy Layout Keys

Without keys, moving one item recomposes the entire list:

```kotlin
// Wrong: all items recompose when list changes
LazyColumn {
    items(songs) { song -> SongItem(song) }
}

// Correct: only changed items recompose
LazyColumn {
    items(songs, key = { it.id }) { song -> SongItem(song) }
}
```

### Use `derivedStateOf` for Threshold-Based UI

When input state changes more often than the UI needs to react:

```kotlin
val listState = rememberLazyListState()
// Recomposes only when crossing the threshold, not on every scroll pixel
val showScrollToTop by remember {
    derivedStateOf { listState.firstVisibleItemIndex > 0 }
}
```

Do **not** use `derivedStateOf` for simple state combinations — it adds overhead for no benefit:

```kotlin
// Wrong: both inputs change at the same rate
val fullName by remember { derivedStateOf { "$firstName $lastName" } }

// Correct: just compute directly
val fullName = "$firstName $lastName"
```

### Defer State Reads

Read state as late as possible to narrow the recomposition scope:

```kotlin
// Recomposes entire parent on every scroll tick
Title(scroll = scrollState.value)

// Only recomposes Title internals
Title(scrollProvider = { scrollState.value })
```

For animations and scroll offsets, use **lambda-based modifiers** to skip composition entirely:

```kotlin
// Recomposes on every frame
Modifier.offset(y = offset.dp)

// Only re-draws (skips composition and layout)
Modifier.offset { IntOffset(0, offset) }

// Only re-draws
Modifier.drawBehind { drawRect(animatedColor) }
```

### Never Write State During Composition

Writing state after reading it causes infinite recomposition loops:

```kotlin
// Causes infinite loop
@Composable
fun Bad() {
    var count by remember { mutableIntStateOf(0) }
    Text("$count")
    count++ // backwards write
}

// Correct: write only in event handlers
@Composable
fun Good() {
    var count by remember { mutableIntStateOf(0) }
    Button(onClick = { count++ }) { Text("$count") }
}
```

---

## 4. Side Effects

### Quick Reference

| Effect | Use Case | Cleanup |
|--------|----------|---------|
| `LaunchedEffect(key)` | Suspend functions tied to composable lifecycle | Auto-cancel on leave/key change |
| `rememberCoroutineScope()` | Launch coroutines from event handlers | Auto-cancel on leave |
| `DisposableEffect(key)` | Register/unregister listeners, observers | `onDispose { ... }` required |
| `SideEffect` | Publish compose state to non-compose code | None (runs every recomposition) |
| `derivedStateOf` | Reduce recomposition frequency | None |
| `snapshotFlow { }` | Convert compose `State` to `Flow` | None |
| `produceState(initial, key)` | Convert external sources to compose `State` | Auto-cancel |
| `rememberUpdatedState(value)` | Capture changing value without restarting effect | None |

### Key Rules

**LaunchedEffect keys** — pass all values the effect depends on:

```kotlin
// Restarts when songId changes
LaunchedEffect(songId) {
    analytics.trackSongView(songId)
}
```

**rememberCoroutineScope** for event handlers (not tied to composition):

```kotlin
val scope = rememberCoroutineScope()
Button(onClick = {
    scope.launch { sheetState.expand() }
})
```

**rememberUpdatedState** when a callback changes but the effect shouldn't restart:

```kotlin
@Composable
fun Timeout(onTimeout: () -> Unit) {
    val currentOnTimeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(Unit) {
        delay(5000)
        currentOnTimeout()
    }
}
```

**DisposableEffect** must always end with `onDispose`:

```kotlin
DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { ... }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
        lifecycleOwner.lifecycle.removeObserver(observer)
    }
}
```

---

## 5. Architecture

### ViewModel Rules (Official)

| Rule | Level | Status in SyncPlayer |
|------|-------|---------------------|
| Keep ViewModels free of Android lifecycle types | Strongly recommended | Followed |
| Don't pass `Activity`, `Context`, or `Resources` to ViewModel | Strongly recommended | Followed |
| Use `viewModelScope` for coroutines | Strongly recommended | Followed |
| Expose UI state as `StateFlow` | Strongly recommended | Followed |
| Use `WhileSubscribed(5_000)` for `stateIn` | Recommended | Followed |
| Use `collectAsStateWithLifecycle()` in composables | Strongly recommended | Followed |
| Don't use `AndroidViewModel` | Recommended | Followed |
| Use ViewModels at screen level only, not in reusable components | Strongly recommended | Followed |
| Don't send events from ViewModel to UI — update state instead | Strongly recommended | Followed |

### Data Layer Rules

- **Every data source gets a repository**, even if there's only one source
- UI layer must **never** access DAOs, MediaStore, Firebase, or DataStore directly
- Use `Flow` for reactive data, `suspend` for one-shot operations
- Repositories map entities to domain models at the boundary

### Testing Recommendations

| Practice | Level | Status |
|----------|-------|--------|
| Prefer fakes over mocks | Strongly recommended | Followed (`FakePlayerRepository`, etc.) |
| Unit test all ViewModels | Strongly recommended | Mostly covered |
| Unit test repositories | Strongly recommended | Partially covered |
| Test `StateFlow` via `.value` where possible | Strongly recommended | Mixed (Turbine used) |
| UI navigation regression tests in CI | Strongly recommended | Not yet |

### Naming Conventions (Official)

| Element | Convention | Example |
|---------|-----------|---------|
| Stream-returning methods | `get{Model}Stream()` or return `Flow<T>` | `getAllSongs(): Flow<List<Song>>` |
| Interface implementations | Descriptive name or `Default` prefix | `SongRepositoryImpl`, `OfflineFirstSongRepository` |
| Fake test doubles | `Fake` prefix | `FakeSongRepository` |
| UiState classes | `{Screen}UiState` | `LibraryUiState`, `PlayerUiState` |
| Event classes | `{Feature}Event` | `PlayerEvent`, `SettingsEvent` |

---

## 6. Compose Component Patterns

### State Hoisting

Avoid `MutableState<T>` or `State<T>` as composable parameters. Use plain types or lambdas:

```kotlin
// Prefer: plain value + callback
@Composable
fun SeekBar(
    position: Float,
    onPositionChange: (Float) -> Unit,
)

// Or lambda for deferred reads (better for draw-phase optimization)
@Composable
fun SeekBar(
    positionProvider: () -> Float,
    onPositionChange: (Float) -> Unit,
)

// Avoid: MutableState parameter (split ownership)
@Composable
fun SeekBar(position: MutableState<Float>)
```

### Component Defaults

Namespace default values in a companion or top-level object:

```kotlin
object MiniPlayerDefaults {
    val Height = 64.dp
    val BottomMargin = 8.dp
    val CornerRadius = 16.dp
}
```

### Lifecycle Stability

Slot composables must maintain consistent lifecycle with their parent. Avoid disposing
and recomposing children on internal structural changes. Use `movableContentOf()` if children
must survive layout changes.

### Previews

Every screen should have `@Preview` composables using the `ScreenContent` variant:

```kotlin
@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    SyncPlayerTheme {
        SettingsScreenContent(
            uiState = SettingsUiState(/* sample data */),
            onEvent = {},
        )
    }
}
```

Display initial state without `LaunchedEffect` delays. Use `LocalInspectionMode.current`
sparingly for preview-specific logic.

---

## 7. Gaps to Address

Things the official guidelines recommend that we partially or don't follow yet:

1. **Lazy layout keys** — verify all `LazyColumn`/`LazyRow` calls provide `key`
2. **`derivedStateOf`** — candidates: scroll-based "show button" logic, search debounce thresholds
3. **Lambda-based modifiers** — candidates: animated alpha/offset in `NavGraph` sheet, `MiniPlayer` alpha
4. **Side effect key hygiene** — audit `LaunchedEffect` calls for correct keys
5. **Column limit** — official standard is 100 chars (we use ktlint which defaults to this)
6. **Navigation tests** — officially "strongly recommended" for CI; not yet implemented