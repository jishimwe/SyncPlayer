---
type: design
feature: screen-refinement
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/screen-refinement
---

# Library grids — grid system + `LibraryTile` card

What shipped for GRID-3 (issue #29): the **Artists** and **Albums** library tabs on one
unified square-cover card, a fluid two-column grid, and shared sticky letter headers. This
supersedes [[library-grids-plan]] (Direction G, "name as ground"), which was spiked and
dropped at device COMPARE — see [[#History]].

Source of record:

- `app/src/main/java/com/jpishimwe/syncplayer/ui/components/LibraryTile.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/ui/components/LibraryGrid.kt` — the shared grid
  scaffold, empty state and tile-subtitle builders (GRID-6, issue #42)
- `app/src/main/java/com/jpishimwe/syncplayer/ui/components/OverlayIconButton.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/ui/components/LetterHeader.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/ui/home/tabs/ArtistsTabScreen.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/ui/home/tabs/AlbumsTabScreen.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/util/LetterKey.kt`
- `app/src/androidTest/java/com/jpishimwe/syncplayer/ui/components/LibraryTileTest.kt`

---

## 1. The grid system

`ArtistsTabScreen` and `AlbumsTabScreen` are the same layout with different data. Each is a
`Column` holding a `LibraryStrip` (search + sort, always mounted) above either a
`LibraryEmptyState` or a `LibraryGrid` — both from `LibraryGrid.kt`.

Since **GRID-6 (issue #42)** the grid scaffold lives in one place: `LibraryGrid(items, itemKey,
letterRuns) { item, tileModifier -> … }` owns the fixed columns, the gutters, the bottom pad,
the sticky-header runs with their empty-to-flat fallback, and the per-column spine inset; each
tab supplies only its `tile` body (playback-state mapping, subtitle, menu, shared-element key)
and its `rememberXLetterRuns` mapping. The geometry constants (`GRID_COLUMNS = 2`, the 16dp
spine, the 12dp gutter, the `"letter_header"` content type) are defined once there. Before
GRID-6 this was ~60 near-identical lines copy-pasted into each tab screen.

Since **issue #72** the **History** tab's Albums and Artists facets share `LibraryGrid` too
(replacing a hand-rolled `chunked(2)` row list — the two literal `2`s that bypassed
`GRID_COLUMNS`). History passes `letterRuns = emptyList()` (no A–Z grouping) and, unlike the two
library tabs, a hoisted `state` and a real `isPlayerVisible`:

- **`state: LazyGridState = rememberLazyGridState()`** — History hands one per facet so its
  travelling seam's `canScrollForward` gate and per-facet scroll-position retention keep
  working. The library tabs let it default.
- **`isPlayerVisible: Boolean = true`** — feeds the bottom `rememberMiniPlayerInset`. History
  passes `currentSongId != null`; the library tabs still pass the `true` default (`TODO(#46)` —
  they cannot see `playerUiState.currentSong` from where they sit).

Tile subtitles are built by `artistTileSubtitle(songCount, albumCount)` /
`albumTileSubtitle(artist, songCount)` in the same file — one owner for the plural lookups and
the ` · ` join, shared with the History tab's facets.

### Grid geometry

```kotlin
LazyVerticalGrid(
    columns = GridCells.Fixed(GRID_COLUMNS),          // GRID_COLUMNS = 2
    modifier = modifier.fillMaxWidth(),               // caller passes Modifier.weight(1f)
    state = state,                                    // defaulted by the tabs, hoisted by History
    contentPadding = PaddingValues(bottom = rememberMiniPlayerInset(isPlayerVisible)),
    verticalArrangement = Arrangement.spacedBy(Spacing.md),   // 12dp
    horizontalArrangement = Arrangement.spacedBy(Spacing.md), // 12dp
)
```

- **`GridCells.Fixed(2)`** — column width is derived from the viewport, never hard-coded.
- **12dp inter-tile gutters** on both axes (`horizontalArrangement` / `verticalArrangement`).
  History's old hand-rolled grid used an 8dp row gap; it adopted the canonical 12dp on the #72
  migration (horizontal geometry was already identical — the tile width works out to
  `viewport/2 − 22dp` both ways).
- **Bottom content padding = `rememberMiniPlayerInset(isPlayerVisible)`**
  (`MiniPlayerHeight 80.dp + navigation-bar inset` when the player is up, else just the nav-bar
  inset — from `MiniPlayer.kt`, issue #46), so the last row clears the mini player and the
  gesture bar.

### Per-column 16dp outer margin

The 16dp screen margin is applied to each tile by its column, not as grid `contentPadding`.
`LibraryGrid` computes it (`columnSpineInset`) and hands it to the `tile` lambda as
`tileModifier`:

```kotlin
when (column) {
    0                -> Modifier.padding(start = Spacing.lg /* 16dp */)
    GRID_COLUMNS - 1 -> Modifier.padding(end = Spacing.lg)
    else             -> Modifier   // interior columns, unreachable at GRID_COLUMNS = 2
}
```

`column` is `index % GRID_COLUMNS` for a flat grid, or `offset % GRID_COLUMNS` (the item's
offset within its letter run) when headers are present — a full-span header resets the grid
flow, so a run's first tile is always in column 0.

This is the fix for the **right-spine drift** defect (plan defect 4). The retired `ArtistItem`
hard-coded `width = 152.dp` inside a fluid `GridCells.Fixed(2)`: the left column carried the
16dp spine, the right column stopped wherever 152dp landed — measured 16dp left / ~49dp right,
widening with the screen, and the artist tile came out 152dp against the album tile's ~184dp.
Removing the fixed width and insetting per-column makes both columns symmetric at every width.
Grid `contentPadding` was not used for the horizontal margin because it would also inset the
full-span letter headers (that was GRID-1, issue #27) — the header owns its own spine instead
(see below).

### Sticky letter headers

Full-span sticky headers come from the shared `LetterHeader` composable (DEBT-2, issue #36):
`headlineSmall` at `FontWeight.ExtraLight`, `onSurface` at `Opacity.inactivePivot` (0.50f), an
opaque `surface` fill (so rows do not show through while pinned), and
`padding(horizontal = Spacing.lg /* 16dp */, vertical = Spacing.sm /* 8dp */)`.
**`LetterHeader` owns the 16dp spine** — every host renders it edge-to-edge and lets the header
place the margin. It was three private copies before DEBT-2, two of which double-inset inside the
grid's old `contentPadding`.

Runs come from `util/LetterKey.kt`:

- `String.toLetterKey(): Char` — NFD-decomposes, strips diacritics, uppercases the base letter;
  anything without a Latin A–Z base (CJK, Arabic, digits, symbols) buckets under
  `NON_LETTER_KEY` (`'#'`, which sorts before `'A'`).
- `List<T>.letterRuns(letterKey)` — a single forward **scan** (deliberately not `groupBy`,
  which would stitch non-contiguous stretches together and desync the rendered order from the
  list). Emits `LetterRun(letter, startIndex, size)`; the runs tile the list exactly.

Each run renders `stickyHeader(key = "letter_$startIndex", contentType = "letter_header")` then
`items(count = run.size, key = { <stable id> })`.

**Header suppression.** On the Artists tab, sorting `BY_PLAY_COUNT` returns
`emptyList()` from `rememberArtistLetterRuns` — with no runs the tab falls back to a plain
`items(count = artists.size)` and draws no headers (an A–Z index over a play-count order would
be meaningless). The Albums tab's two sort options (`BY_ALBUM`, `BY_ARTIST`) are both
letter-keyed (`album.name` or `album.artist`), so Albums always shows headers.

### Empty and filtered-empty states

When the list is empty the grid is replaced by a centered `LibraryEmptyState` (`titleLarge`,
`onBackground` at 0.8 alpha) inside a `weight(1f)` box; `LibraryStrip` stays mounted above it.
The caller resolves the wording; the shared composable is the box.
`isFiltered = query.isNotEmpty()` picks the copy:

| Tab     | Empty                 | Filtered-empty                  |
|---------|-----------------------|---------------------------------|
| Artists | `R.string.empty_artists` "No artists found" | `R.string.empty_artists_filtered` "No artists match that filter" |
| Albums  | `R.string.empty_albums` "No albums found"   | `R.string.empty_albums_filtered` "No albums match that filter"   |

A just-scanned library with no artwork is a legible grid of flat `surfaceContainer` tiles (see
§2), not a wall of fallback glyphs.

---

## 2. The card — `LibraryTile`

```kotlin
@Composable
fun LibraryTile(
    name: String,
    subtitle: String,
    coverUri: String?,
    playbackState: LibraryPlaybackState,
    onPlayPause: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menuContent: @Composable (ColumnScope.(onDismiss: () -> Unit) -> Unit)? = null,
)
```

`LibraryTile` is **Artist/Album-agnostic** — the caller supplies `name`, `subtitle`,
`coverUri`, the playback state, the two callbacks, and the dropdown body. It is a `Column`
(`fillMaxWidth().clickable(onClick)`), default bounded ripple.

### Anatomy

- **Square cover** — a `Box` (`fillMaxWidth().aspectRatio(1f)`) always filled with
  `surfaceContainer`. If `coverUri != null`, an `AsyncImage` (`ContentScale.Fit`,
  `contentDescription = null`) is drawn over it — **uncropped**; non-square art letterboxes
  onto the `surfaceContainer` square (GRID-5, issue #41). **Coverless = the flat `surfaceContainer`
  square, nothing else** — no monogram, no watermark. This is deliberate: a monogram of the
  same string is a redundant second node for TalkBack (the same call the album-detail empty
  state made). See [[library-grids-plan]].
- **Caption**, below the cover on the list background:
  - **Name** — `titleSmall`, `maxLines = 1`, `TextOverflow.Ellipsis`. In its own `Row`,
    `padding(top = Spacing.sm /* 8dp */)`.
  - **Subtitle** — `labelSmall` with `FontFamily.Monospace`, `onSurfaceVariant`,
    `maxLines = 1`, ellipsis, `padding(top = 1.dp)`.
    Artists: `"42 songs · 5 albums"` (`song_count_label` + `song_separator` +
    `album_count_label` plurals). Albums: `"Red Velvet · 6 songs"` (`album.artist` +
    `song_separator` + `song_count_label`).

### `LibraryPlaybackState`

`enum { None, Playing, Paused }`. Two flags derive from it: `isActive = state != None`,
`isPlaying = state == Playing`.

| State   | Name color / weight                    | Equaliser glyph before the name |
|---------|----------------------------------------|---------------------------------|
| None    | `onSurface`, `FontWeight.Normal`       | —                               |
| Paused  | `accent`, `FontWeight.SemiBold`        | —                               |
| Playing | `accent`, `FontWeight.SemiBold`        | `Icons.Default.GraphicEq`, `accent`, 14dp, `contentDescription = "PLAYING"` (`R.string.np_state_playing`) |

The **only** Playing-vs-Paused difference in the tile is the equaliser glyph; the accent name
and `SemiBold` weight are shared by both active states (`isActive`). `accent` is
`LocalExtendedColorScheme.current.accentColor.color`.

Playback state is computed by the caller:

- Artist: `name == currentArtistName && isCurrentlyPlaying` → `Playing`;
  `name == currentArtistName` → `Paused`; else `None`.
- Album: `id != currentAlbumId` → `None`; `isCurrentlyPlaying` → `Playing`; else `Paused`.

### Reuse in the History tab

`HistoryTabScreen.kt` renders `LibraryTile` directly for its Albums and Artists facets —
`recentAlbums.chunked(2)` / `recentArtists.chunked(2)` laid out as plain `Row`s
(`Modifier.weight(1f)` per tile, `Arrangement.spacedBy(Spacing.md)`,
`padding(horizontal = Spacing.lg, vertical = Spacing.xs)`) inside a `LazyColumn` — no
`LazyVerticalGrid`, no `LetterHeader`. Same tile, same menu bodies, none of the grid chrome.

---

## 3. Operable items on the card

### Whole-tile click

The `Column` is `clickable(onClick = onClick)` with the default bounded ripple. Navigates to
album detail (`onAlbumClick(album.id, album.name)`) or artist detail
(`onArtistClick(artist.name)`).

### Play / pause button — `OverlayIconButton`

- Aligned **bottom-end** of the cover, `padding(Spacing.sm /* 8dp */)`.
- **48dp hit target** (outer `Box`, `size(48.dp)`, `clip(RectangleShape)` before its own
  `clickable` so the ripple is bounded and square), wrapping a **32dp** `OverlayScrim` square
  (`IconSize.lg`; `Color.Black` at alpha **0.55**, `RectangleShape`), around a **20dp** glyph
  (`IconSize.sm`).
- Glyph is **`Color.White`**, not a theme ink — an overlay control sits on unpredictable
  artwork and cannot borrow a color that only has contrast against a theme surface. Tint is not
  a parameter. `Icons.Default.PlayArrow` / `Icons.Default.Pause` by `isPlaying`.
- `contentDescription` on the outer box (via `semantics`): `"Play {name}"` /
  `"Pause {name}"` (`R.string.cd_play_item` / `R.string.cd_pause_item`, `%1$s` = `name`). The
  inner `Icon`'s own `contentDescription` is `null`.
- Fires `onPlayPause` — `onArtistPlayPause(artist.name)` / `onAlbumPlayPause(album.id)`.

### Overflow menu button — `OverlayIconButton`

- Aligned **top-end**, `padding(Spacing.sm)`. Same `OverlayIconButton` stack as play
  (`Icons.Default.MoreVert`).
- `contentDescription = "Options for {name}"` (`R.string.cd_item_options`).
- Click sets `menuExpanded = true`, opening a `DropdownMenu` whose body is the caller's
  `menuContent { onDismiss }` lambda. Each item calls `onDismiss()` then its action.

| Tab     | Menu items (in order)                                                                 |
|---------|--------------------------------------------------------------------------------------|
| Artist  | Play all · Shuffle · Add to playlist · Go to artist (`artist_menu_*`)                |
| Album   | "Add all to queue" · "Add all to playlist" (`album_menu_add_to_queue` / `_add_to_playlist`) |

`menuContent` is nullable; when `null` the button still renders but opens nothing.

### `OverlayIconButton` history (DRIFT-4)

The 48dp hit target wraps a smaller drawn glyph. `AlbumGridItem` and `ArtistItem` each built
this scrim/icon stack twice and not identically — the 20dp vs 16dp icon sizes were never a
considered choice, just the smaller of two uncompared values (task 24h). It was extracted with
the 48dp box, 32dp scrim and 20dp icon all fixed, and rectangle-clipped before its ripple
(tasks 29a/29b), so every grid overlay control now reads as one control. The 48dp minimum
touch target was reconciled across the app in DRIFT-4 (issue #32).

---

## 4. Accessibility and known issues

**Provided today:**

- Play/pause and overflow carry name-qualified `contentDescription`s
  (`"Play {name}"`, `"Options for {name}"`), asserted in `LibraryTileTest`.
- The playing tile's equaliser glyph carries `contentDescription = "PLAYING"` — the only
  restyle-state coding a screen reader can currently see (icons otherwise never reach the
  semantics tree; an inverted play/pause glyph once shipped undetected — see
  [[library-restyle-design]]).
- 48dp hit targets on both overlay controls.

**Open items:**

- **Near-white "person" placeholder on photo-less artists** — plan **defect 2**
  ([[library-grids-plan]]), *cause not explained from source*. This is **not** a `LibraryTile`
  fallback: the tile has no error/fallback painter. It is `AsyncImage` rendering whatever
  `artist.artUri` actually resolves to for an artist with no real photo — the URI is non-null
  and points at something that renders as a bright disc with a hairline glyph (ground and ink
  swapped). Same failure class as the inverted glyph above; unfixed.
- **Grid → detail shared-element transition regression** — `ArtistsTabScreen` /
  `AlbumsTabScreen` still declare `sharedTransitionScope` / `animatedVisibilityScope`
  parameters, but neither the screen bodies nor `LibraryTile` consume them, so the cover no
  longer morphs into the detail screen's hero (the retired `ArtistItem` / `AlbumGridItem` did;
  `MotionTokens.SharedElementBoundsSpec`'s KDoc still names them). **Being addressed**
  separately.

---

## 5. History

The card was first built as [[library-grids-plan]] **Direction G, "name as ground"** — the
display name set large *over* the cover, behind a per-cover, contrast-computed black scrim
(`scrimAlphaForContrast`), with no cover art meaning one layer fewer on the same
`surfaceContainer` tile. It was spiked in its own worktree and device-COMPAREd against real
covers: type over artwork was unreadable on busy and bright images (one sampled swatch
under-darkens a whole cover), and the artboard's control layout disagreed with the plan prose.
It was dropped at the DECIDE/COMPARE gate on 2026-09-01 and replaced with the shipped
"square cover + caption below" tile — text never sits over artwork. The plan doc is retained at
`status: superseded`; the fluid grid geometry, the per-column 16dp margin, the squared
`OverlayIconButton` and the single unified `LibraryTile` for both tabs all carried over from it
unchanged.
