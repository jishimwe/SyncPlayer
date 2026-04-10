---
type: plan
feature: letter-scrollbar
status: planned
tags:
  - type/plan
  - status/planned
  - feature/letter-scrollbar
---

# Letter Scrollbar Analysis

Analysis of the `AlphabeticalIndexSidebar` component and its usage across all three library tabs.

---

## Files involved

| File | Role |
|------|------|
| `ui/components/AlphabeticalIndexSidebar.kt` | The sidebar component itself |
| `ui/home/tabs/SongsTabScreen.kt` | Uses sidebar with data-driven `letterIndexMap` |
| `ui/home/tabs/AlbumsTabScreen.kt` | Uses sidebar with data-driven letters |
| `ui/home/tabs/ArtistsTabScreen.kt` | Uses sidebar with hardcoded A–Z |

---

## Issue 1 — Special characters appear in the sidebar

### Root cause

`SongsTabScreen` builds `letterIndexMap` by calling `.first().uppercaseChar()` directly on the song title/artist/album string, with no normalization:

```kotlin
// SongsTabScreen.kt:101
SortOrder.BY_TITLE -> { song -> song.title.first().uppercaseChar() }
```

Any song whose title starts with a digit (`1999`, `2Pac`) or a symbol (`(I Can't Get No) Satisfaction`, `!Boom`) will insert that character into the map and thus into the sidebar. The sidebar renders whatever characters it receives — it applies no filtering itself.

`AlbumsTabScreen` has the identical problem:

```kotlin
// AlbumsTabScreen.kt:71
albums.map { it.name.first().uppercaseChar() }.distinct().sorted()
```

`ArtistsTabScreen` sidesteps the issue entirely by hardcoding A–Z:

```kotlin
// ArtistsTabScreen.kt:80
('a'..'z').map { it.uppercaseChar() }   // commented-out data-driven line above this
```

This means:
- Songs and Albums tabs: sidebar can show `(`, `!`, `0`–`9`, accented chars, etc.
- Artists tab: always shows exactly A–Z, even for letters with no matching artists (tapping them does nothing).

### Proposed fix

Normalize the first character at the call site — before it goes into the map:

```kotlin
fun Char.toSidebarKey(): Char = if (isLetter()) uppercaseChar() else '#'
```

- Letters → uppercase as-is  
- Digits, symbols, accented chars that aren't in A–Z → group under `#`  
- `#` should sort to the front of the list (before `A`)

Apply this normalization in all three tabs so the sidebar always shows `# A B C … Z` (with `#` omitted if no non-alpha entries exist).

The sidebar component itself should remain generic — it just renders whatever `List<Char>` it receives.

---

## Issue 2 — Sidebar does not sit in the right place

### How the layout works

Every tab wraps everything in a `Box(fillMaxSize())`. Within it:
- `LazyColumn` / `LazyVerticalGrid` occupies the full box
- `SortFilterBar` is overlaid at `Alignment.TopStart`
- `AlphabeticalIndexSidebar` is overlaid somewhere on the right

The **content area** that the user sees is bounded by:
- **Top**: `sortBarHeight` (measured dynamically)
- **Bottom**: `MiniPlayerPeek` (a fixed constant)

The sidebar should visually fill exactly that content area, with letters evenly spaced across it.

### Current behaviour per tab

**SongsTabScreen** — `Modifier.align(Alignment.CenterEnd)`

The sidebar is centered in the *full-screen* Box (ignoring sort bar and mini player). Because the sort bar takes up space at the top, the actual content area is shorter and starts lower than the screen midpoint. Result: the sidebar is offset upward relative to the scrollable content it controls.

**AlbumsTabScreen** — `Modifier.align(Alignment.CenterEnd)`

Identical problem to Songs tab. The albums grid's last column can also be obscured by the sidebar because the grid `end` padding does not account for sidebar width (Songs tab has the same gap, but it is a list so clipping is only in the last 20 dp).

**ArtistsTabScreen** — `Modifier.align(Alignment.TopEnd).padding(top = barHeightDp + 8.dp, bottom = MiniPlayerPeek + 16.dp)`

This is the closest to correct: it aligns to the top of the box and then pushes the sidebar down by the sort bar height, and up from the bottom by the mini player height. It also measures the sidebar width and uses it as the grid's `end` padding to prevent content from going under the sidebar.

However it still has a subtle flaw: the sidebar's outer `Box` uses `wrapContentHeight()`, so the bottom padding on the modifier does not actually constrain the sidebar's height — it only shifts it upward from whatever natural height it has. The sidebar does not grow to fill the available area.

### The internal layout conflict

Inside `AlphabeticalIndexSidebar`:

```kotlin
Box(
    modifier = modifier
        .width(20.dp)
        .wrapContentHeight()   // outer box wraps its content
        ...
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()   // wants to fill parent height
            ...
        verticalArrangement = Arrangement.SpaceEvenly,
    ) { /* letters */ }
}
```

`wrapContentHeight()` makes the Box pass *unbounded* height constraints to its children. `fillMaxHeight()` inside an unbounded context collapses to 0 (or the content's intrinsic height). Compose resolves this by measuring the column at its intrinsic size (sum of letter heights), making `SpaceEvenly` produce zero extra spacing. The letters are packed rather than evenly distributed.

For letters to actually be evenly distributed the outer Box needs a *bounded* height. This means changing `wrapContentHeight()` → `fillMaxHeight()` on the sidebar's outer Box, and controlling the sidebar's extent via padding on the call site.

### Proposed fix

At the call site in each tab, use the Artists-tab pattern — but correctly:

```kotlin
AlphabeticalIndexSidebar(
    letters = letters,
    onLetterSelected = { ... },
    modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(top = sortBarHeightDp, bottom = MiniPlayerPeek),
)
```

Inside `AlphabeticalIndexSidebar`, change the outer `Box` modifier from:

```kotlin
.wrapContentHeight()
```

to:

```kotlin
.fillMaxHeight()
```

With a bounded height, `fillMaxHeight()` on the Column and `SpaceEvenly` will distribute letters evenly across the actual content area.

Each tab should also measure the sidebar width (via `onSizeChanged`) and add it as `end` padding to the list/grid, so items are never hidden behind the sidebar.

---

## Issue 3 — Inconsistency across tabs

The three tabs implement the sidebar three different ways. Summary of divergences:

| | Songs | Albums | Artists |
|---|---|---|---|
| Letter source | data-driven (actual first chars) | data-driven (actual first chars) | hardcoded A–Z |
| Char normalization | none | none | n/a (hardcoded) |
| Alignment | `CenterEnd` | `CenterEnd` | `TopEnd` + padding |
| Accounts for sort bar | no | no | yes |
| Accounts for mini player | no | no | yes |
| Adjusts content padding for sidebar width | no | no | yes |

The Artists tab has the best positioning logic (despite the hardcoded letters). Songs and Albums tabs should be brought up to the same standard, and then all three should use the same normalization approach for letters.

---

## Summary of required changes

### `AlphabeticalIndexSidebar.kt`
- Change outer `Box` from `wrapContentHeight()` → `fillMaxHeight()`
- No other changes needed — the component stays generic

### `SongsTabScreen.kt`
- Normalize first char in `letterIndexMap` building: letters → uppercase, non-letters → `#`
- Ensure `#` sorts before `A` in the `letters` list
- Change sidebar modifier to `align(Alignment.TopEnd).padding(top = sortBarHeightDp, bottom = MiniPlayerPeek)`
- Measure sidebar width via `onSizeChanged` and add to `LazyColumn` end padding

### `AlbumsTabScreen.kt`
- Same char normalization as Songs tab
- Same positioning fix (TopEnd + padding)
- Measure sidebar width and add to grid end padding

### `ArtistsTabScreen.kt`
- Replace hardcoded `('a'..'z').map { it.uppercaseChar() }` with data-driven (normalized) letter extraction
- Keep the existing TopEnd + padding alignment (it's already correct in structure)
- Keep the sidebar width measurement (it's already doing this)

---

## Feature addition — Letter hint overlay

While scrolling the sidebar, a large letter should appear in the centre of the screen showing which letter the finger is currently on. This is the standard pattern used by iOS Music, Android Contacts, and most music players.

### Behaviour

- Appears **only while the finger is pressed/dragging** on the sidebar. Disappears on release.
- No animation delay on show (instant). Fades out after release (short fade, ~200 ms).
- Displays the current letter in a large, high-contrast pill/circle anchored to the centre of the screen (not relative to the sidebar).
- Should **not** follow the finger vertically — it stays centred. The sidebar letter labels already provide the positional feedback; the hint is purely a "you are at X" confirmation.

### Implementation

**`AlphabeticalIndexSidebar`** needs to expose the active letter:

```kotlin
@Composable
fun AlphabeticalIndexSidebar(
    letters: List<Char>,
    onLetterSelected: (Char) -> Unit,
    modifier: Modifier = Modifier,
    // new:
    onScrollStateChanged: (activeLetter: Char?) -> Unit = {},
)
```

Fire `onScrollStateChanged(letter)` on Press/Move, `onScrollStateChanged(null)` on Release/Cancel.

Alternatively, the sidebar can own the hint entirely if it is given access to a `BoxScope` — but that couples it to the parent layout. Exposing a callback is cleaner and keeps the sidebar generic.

**At the call site** (each tab screen), hold state:

```kotlin
var hintLetter by remember { mutableStateOf<Char?>(null) }
```

Pass to the sidebar and render the hint as a separate overlay inside the same root `Box`:

```kotlin
// hint overlay — centred, shown only while dragging
hintLetter?.let { letter ->
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .size(72.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter.toString(),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}
```

The fade-out on release can be handled with `AnimatedVisibility` or `animateFloatAsState` on the alpha.

### Touch event changes inside the sidebar

The `pointerInput` block needs to detect Release/Cancel to fire the null callback:

```kotlin
PointerEventType.Press, PointerEventType.Move -> {
    // existing: compute index and call onLetterSelected
    onScrollStateChanged(letters[index])
}
PointerEventType.Release, PointerEventType.Cancel -> {
    onScrollStateChanged(null)
}
```

### Accessibility

The hint is purely visual — screen readers already have `contentDescription` on each letter item. No additional semantics needed for the hint overlay.

---

## Open question

For the `#` bucket: when the user taps `#`, should the list scroll to the first non-alpha item, or to index 0? Both are reasonable — but scrolling to the first non-alpha item is more consistent with how A–Z works.