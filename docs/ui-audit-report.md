---
type: reference
tags:
  - type/reference
  - ui/audit
---

# SyncPlayer UI & Design System Audit Report

**Date:** September 12, 2026  
**Target Package:** `com.jpishimwe.syncplayer.ui`  
**Toolchain:** Jetpack Compose, Material 3, SDK 34-37, Kotlin 2.4.10  

---

## Executive Summary & Scorecard

An extensive, multi-agent audit was conducted across all composables, themes, and navigation structures in `app/src/main/java/com/jpishimwe/syncplayer/ui/`. 

While the project features a solid foundation of design tokens (`Dimens.kt`, `Type.kt`, `Theme.kt`, and `MotionTokens.kt`), several critical accessibility violations, light-mode contrast failures, state handling traps, and layout occlusions were uncovered.

| Domain | Status | Key Risk / Failure Mode |
| :--- | :---: | :--- |
| **1. Accessibility & Touch Targets** | 🔴 **Critical** | Clickable targets < 48dp in seam headers, next band, and queue rows. |
| **2. Theming & Contrast** | 🔴 **Critical** | Near-black text on near-black ground (1.01:1) and invisible pause icon in Light Mode. `@HardCasePreviews` was masked. |
| **3. Insets & Occlusion** | 🟡 **High** | Floating `MiniPlayer` occludes Settings content; keyboard (IME) occludes search results. |
| **4. Screen State Completeness** | 🟡 **High** | Detail screens flash empty states before Room emits; History facet switching renders blank viewports; error recovery traps users. |
| **5. Dynamic Font Scaling** | 🟡 **High** | 10 components with fixed `.height(...)` containers clip text under 1.5x–2.0x font scaling. |
| **6. Token Hygiene & Fallbacks** | 🟢 **Moderate** | 6 fragmented fallback artwork styles; duplicated 12sp typography recipes; dead color tokens. |

---

## 1. Critical Accessibility & Touch Target Violations (< 48.dp)

Per Material Design 3 and WCAG 2.5.5 / 2.5.8 guidelines, interactive targets must be at least 48.dp (`TouchTarget`) or use `Modifier.minimumInteractiveComponentSize()`. Several clickable elements violate this requirement:

### 1.1 Undersized Seam Header Facet Switches
* **`HistorySeamHeader.kt:142-148`**:
  ```kotlin
  Text(
      text = label.uppercase(Locale.getDefault()),
      style = MetaLabelLarge, // 13.sp uppercase (~16-18dp tall)
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.noRippleClickable { onFacetChanged(facet) },
  )
  ```
  The hit target is bounded strictly to 13.sp text with 0 padding and no minimum interactive size modifier. Effective hit target is only ~16dp tall.
* **`ArtistSeamHeader.kt:202-208`**:
  Sub-tab labels (`FacetLabelStyle`, 19.sp) have no vertical padding or minimum interactive size. Effective hit target is ~24dp tall.

### 1.2 Unprotected `noRippleClickable` Utility
* **`Modifiers.kt:18-23`**:
  `Modifier.noRippleClickable` delegates directly to `.clickable(indication = null, ...)` without prepending `this.minimumInteractiveComponentSize()`. Any clickable component using this modifier risks failing accessibility guidelines unless manually guarded.

### 1.3 Sub-48dp Component Rows
* **`MiniPlayer.kt:253-256` & `MiniPlayerSections.kt:281`**:
  `NextBandHeight` is hardcoded to `29.dp`. The clickable row that opens the queue is strictly 29dp tall.
* **`QueueSheetSections.kt:80-86, 160-163`**:
  Toggle row has only ~40dp total height. `QueueHistoryRow` is explicitly `.height(46.dp).clickable(onClick = onClick)`.
* **`LibraryStatusLine.kt:66-72`**:
  Wraps an 8dp status dot and 12sp text with `vertical = 0.dp` on the parent Row. Hit target height is ~16-18dp.

---

## 2. Theming, Light Mode & Contrast Failures

### 2.1 Now Playing & Controls Contrast Failures in Light Mode
* **Black-on-Black Title:** In `NowPlayingSkin.kt:104-120`, the artwork-derived background `panel` multiplies RGB by 0.15 (near-black, e.g. `#241B14`). In light theme, `title` is set to `scheme.onSurface` (`#1C1B1B`). This renders black text on a black ground (**1.01:1 contrast ratio — completely invisible**).
* **Invisible Pause Icon:** In `PlayerControls.kt:251, 269`, `PlayPauseBlock` tints with `skin.panel` on `skin.title`. In light mode with art skin, both colors are near-black, making the pause button an invisible black icon on a black pill (**1.0:1 contrast**).
* **Vanishable Status Bar Icons:** In `NavGraph.kt:218-220`, expanded player forces white status bar icons (`isAppearanceLightStatusBars = false`). When `swatch == null` in light theme, `panel` falls back to `surfaceContainerLow` (`#F7F3F2`, near-white), resulting in white icons on a near-white ground (**1.06:1 contrast**).

### 2.2 Secondary Metadata Failing WCAG AA 4.5:1
* **`MiniPlayerSections.kt:289, 312`**:
  Uses `scheme.outline` (`#77767B`) on `surfaceContainerHigh` (`#EBE7E7`). The contrast ratio is **3.70:1** (fails WCAG 4.5:1 for 10sp text).
* **`NowPlayingSkin.kt:99`**:
  `muted = scheme.outline` on `surfaceContainerLow` (`#F7F3F2`) yields **4.11:1** (fails 4.5:1). `dim = scheme.outline.copy(alpha = 0.62f)` yields **2.40:1** (severely fails).

### 2.3 `@HardCasePreviews` Light Mode Defect
* In `HardCasePreviews.kt:16-19`, the annotation tests `UI_MODE_NIGHT_NO`. However, **all 8 preview call sites** (`AlbumSeamHeader`, `PlaylistItem`, `LetterHeader`, `SongItemPreviews`, `ArtistSeamHeader`, `HistorySeamHeader`, `PlaylistSeamHeader`, `NowPlayingRatingRowPreview`) hardcode `SyncPlayerTheme(darkTheme = true)`. Because `darkTheme = true` overrides `UI_MODE_NIGHT_NO`, **light mode was never rendered or validated in previews**.

---

## 3. Window Insets, Occlusion & Keyboard Handling

### 3.1 MiniPlayer Occlusion on Settings Screen
* **`SettingsScreenContent.kt:67, 80`**:
  `SettingsScreenContent` hosts its `LazyColumn` using only `Scaffold`'s padding. Because `MiniPlayer` is hosted globally at root in `NavGraph.kt`, during active playback the mini player (80dp + nav bar) floats over the Settings list, completely occluding `SyncStatusCard` and the "Sync now" button.

### 3.2 Soft Keyboard (IME) Occlusion
* **`LibraryStrip.kt:98` & `PlaylistPickerSheet.kt:76`**:
  Filter text fields lack `Modifier.imePadding()` or `WindowInsets.ime` in list content padding. When the keyboard opens, it covers 50% of the screen, obscuring matching results or dialog submit buttons.

### 3.3 List Padding & Gradient Insets
* **`QueueSheetSections.kt:229`**: `QueueUpNextList` renders `LazyColumn` with no bottom content padding; the last item sits flush against the bottom edge.
* **`LibraryStatusLine.kt:50`**: Applies `.statusBarsPadding()` before `.background(...)`, pushing the gradient start below the status bar and leaving the status bar region unstyled.

---

## 4. Screen States & Edge-Case Completeness

### 4.1 Empty States
* **Blank History Facets (`HistoryTabScreen.kt:100-105`)**:
  Empty state is checked only globally (`recentSongs.isEmpty() && recentAlbums.isEmpty() && recentArtists.isEmpty()`). If a user has played 1 song but 0 albums, switching the facet to "Albums" renders an empty, unstyled, completely blank grid under the seam.
* **Blank Detail Screens (`AlbumDetailScreen.kt:198` & `ArtistDetailScreen.kt:204`)**:
  Render empty `LazyColumn`s without any messaging or actions when empty.
* **Minimalist `LibraryEmptyState` (`LibraryGrid.kt:90-102`)**:
  Renders a single unstyled text line with no icon, explanation, or CTA button.

### 4.2 Initial Loading Flashes
* **Detail Screen Room Queries**:
  `AlbumDetailScreen.kt:66`, `ArtistDetailScreen.kt:66-68`, and `PlaylistDetailScreen.kt:71` collect Room flows initialized with `emptyList()`. They flash empty content / "playlist is empty" panels for the first few frames before database emission.
* **Blank Settings Loading**:
  `SettingsScreenContent.kt:75` renders a blank body inside `Scaffold` while auth and sync states load.

### 4.3 Error Handling & Traps
* **Stuck Retry State (`HomeScreen.kt:200`)**:
  `HomeEvent.Retry` only triggers `libraryViewModel.refreshLibrary()`. It never resets or retries `MetadataViewModel`. If metadata loading failed, clicking Retry traps the user in `LoadErrorState`.
* **Disabled Playback Transport (`PlayerControls.kt:91-92`)**:
  When a track errors (`PlaybackState.ERROR`, e.g. missing file), **all transport buttons (Prev, Play, Next) are completely disabled**. The user cannot skip or retry without backing out.
* **Missing Error Handling in Playlists**:
  `PlaylistUiState` lacks an `Error` state, and `PlaylistViewModel.kt` lacks a `.catch { ... }` block on its repository flow.
* **Hardcoded Strings**:
  `PermissionHandler.kt:154-212` contains hardcoded English strings violating AGENTS.md Rule 4.

---

## 5. Dynamic Font Scaling & Text Overflow

### 5.1 Fixed Height Containers Clipping Under 1.5x–2.0x Scaling
The following components constrain text inside fixed `.height(...)` modifiers:

| File & Line | Current Height Modifier | Impact at 1.5x–2.0x Scale | Recommended Fix |
| :--- | :--- | :--- | :--- |
| **`NowPlayingRating.kt:93`** | `height(FavesRowHeight)` (`14.dp`) | Contains 2 text items. At 1.5x text requires ~22dp. **Completely clipped**. | `heightIn(min = FavesRowHeight)` |
| **`SongItem.kt:77`** | `height(SongItemHeight)` (`64.dp`) | Vertical padding leaves only 40dp for title + subtitle. Subtitle clips. | `heightIn(min = SongItemHeight)` |
| **`PlaylistItem.kt:134`** | `height(PlaylistItemHeight)` (`64.dp`) | Content height 40dp. Text overflows container. | `heightIn(min = PlaylistItemHeight)` |
| **`AlbumTrackRow.kt:98`** | `height(TrackRowHeight)` (`60.dp`) | 24sp numeral + title + duration overflow 60dp. | `heightIn(min = TrackRowHeight)` |
| **`ArtistCatalogRow.kt:85`** | `height(CatalogRowHeight)` (`60.dp`) | Artwork + title + subtitle overflow 60dp. | `heightIn(min = CatalogRowHeight)` |
| **`NowPlayingComponents.kt:142`** | `height(NowPlayingUpNextHeight)` (`64.dp`) | Up Next count + next title overflow 64dp. | `heightIn(min = NowPlayingUpNextHeight)` |
| **`MiniPlayer.kt:255`** | `height(NextBandHeight)` (`29.dp`) | 12sp + 10sp text clipped top and bottom. | Support adaptive height / expand |
| **`PlaylistsActionBar.kt:60`** | `lineHeight = 16.sp` | When font scales to 24sp, fixed line height causes line collision. | Remove fixed `lineHeight = 16.sp` |

### 5.2 Text Truncation Flaws
* **`PlaylistItem.kt:157-175`**: Sets `maxLines = 1` but omits `overflow = TextOverflow.Ellipsis`. Text is hard-clipped abruptly.
* **`SongPickerSheet.kt:137-152` & `PlaylistPickerSheet.kt:118`**: Lack `maxLines` and `overflow`, causing multi-line wrapping and inconsistent row heights.
* **`NowPlayingComponents.kt:76-83`**: Hard-clips track title at the edge with `TextOverflow.Clip` (no marquee animation or ellipsis).

---

## 6. Token Hygiene, Fallbacks & Active State

### 6.1 Fragmented Artwork Fallback Styles
Six divergent fallback implementations exist across the UI:
1. `SongItem`: Displays `Icons.Default.Album`.
2. `MiniPlayer`: Displays 30dp `Icons.Default.Album` on `surfaceContainer`.
3. `LibraryTile`: Displays empty `surfaceContainer` square (no icon).
4. `DetailGround`: Displays `EmptyNameGround` watermark text.
5. `NowPlayingGround`: Displays `SteppedWashGround` staircase bars.
6. `SongPickerSheet`: Displays transparent empty space.

### 6.2 Active Playing Indicator Discrepancies
* **`HistoryFacetItems.kt:43`** hides the playing indicator when paused (`song.id == currentSongId && isPlaying`), violating the contract used in Songs and Favorites tabs.
* `AlbumTrackRow` uses a background tint without a glyph; `ArtistCatalogRow` uses accent text without a glyph; `QueueSheet` suppresses accent color.

### 6.3 Typography & Motion Duplication
* **Missing `MetaLabelMedium` (12.sp)**: `LibraryStrip.kt:217` and `PlaylistsActionBar.kt:60` duplicate an inline 12sp meta-label recipe. Hoist to `val MetaLabelMedium = metaLabel(12.sp)` in `Type.kt`.
* **Unwired `MonoTabularNumerals`**: `Type.kt:148` is not wired to call sites; `AlbumTrackRow` and `ArtistCatalogRow` duplicate it privately.
* **Inline Motion**: `NavGraph.kt:238-267` creates inline `tween(DURATION_MEDIUM_2)` instances instead of using `MotionTokens.FadeInSpec` and `FadeOutSpec`. Living collage flips duplicate 900ms duration.
* **Dead Token**: `FrostedGlassSurface` in `Color.kt` has 0 usages.

---

## 7. Action Plan & Prioritized Roadmap

```mermaid
flowchart TD
    subgraph Phase 1: Critical Fixes
        P1_A[Light Theme Contrast & Controls]
        P1_B[Touch Targets >= 48dp]
        P1_C[Settings MiniPlayer Occlusion]
        P1_D[Fix HardCasePreviews Wrapper]
    end

    subgraph Phase 2: Layout & Scaling
        P2_A[Convert Fixed Heights to heightIn]
        P2_B[Text Truncation & Ellipsis]
        P2_C[IME / Keyboard Padding]
    end

    subgraph Phase 3: State & Token Polish
        P3_A[Detail Screen Loading & Empty Facets]
        P3_B[Error Recovery in Home & Controls]
        P3_C[Unified Fallback Art & MetaLabelMedium]
    end

    Phase 1 --> Phase 2 --> Phase 3
```

1. **Phase 1: Critical Accessibility & Theming (P0)**
   - Fix Light Theme contrast in `NowPlayingSkin.kt` (ensure light theme title uses light-appropriate ground or text) and `PlayerControls.kt` (fix pause icon tint).
   - Enforce 48dp minimum interactive component size on `Modifier.noRippleClickable`, `HistorySeamHeader`, `ArtistSeamHeader`, and `MiniPlayerNextBand`.
   - Add `rememberMiniPlayerInset` to `SettingsScreenContent` bottom padding.
   - Remove `darkTheme = true` from `@HardCasePreviews` call sites so light theme previews function properly.

2. **Phase 2: Dynamic Scaling & Insets (P1)**
   - Convert `.height(...)` to `.heightIn(min = ...)` on `SongItem`, `PlaylistItem`, `NowPlayingRating`, `AlbumTrackRow`, and `ArtistCatalogRow`.
   - Add `overflow = TextOverflow.Ellipsis` and `maxLines = 1` in `PlaylistItem` and picker sheets.
   - Add `Modifier.imePadding()` to search/filter strips and bottom sheets.

3. **Phase 3: State Completeness & Token Hygiene (P1/P2)**
   - Fix empty facet rendering in `HistoryTabScreen` and empty states for detail screens.
   - Wire `HomeEvent.Retry` to recover `MetadataViewModel`; enable skip/retry on `PlayerControls` playback error.
   - Extract hardcoded strings in `PermissionHandler.kt` to `strings.xml`.
   - Consolidate `MetaLabelMedium` into `Type.kt` and remove dead tokens in `Color.kt`.
