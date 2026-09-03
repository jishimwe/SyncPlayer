---
type: reference
tags:
  - type/reference
  - ui/audit
status: superseded
---

# UI Consistency Audit (Superseded)

> **Status**: This audit is **superseded**. The complaints identified here have been largely resolved:
> - `myAccentColor` is removed and accent reads route through `LocalExtendedColorScheme`
> - `dp` literals in spacing have been consolidated into `Spacing`, `IconSize`, and `AppShapes` tokens
> - Action bars (`AlbumActionBar`, `PlaylistActionBar`, etc.) have been extracted into reusable components
> - Icon sizes are standardized
>
> The current audit tracker is GitHub issue #78. This document is retained for historical reference.

Audit of `app/src/main/java/com/jpishimwe/syncplayer/ui` covering spacing, sizing, shapes, colors, typography, and componentization. Groups findings by theme, quantifies the drift, and lists concrete consolidation opportunities.

Scope: 41 files, ~364 `*.dp` literals, ~52 `RoundedCornerShape(...)` sites, 17+ direct `myAccentColor` references.

## 1. Spacing — No Central Scale

### Finding

Padding / margin / spacer literals are scattered across components with no shared scale. Values observed: `2, 4, 6, 8, 12, 16, 20, 24, 32, 40, 48, 52, 54, 56, 64, 72 dp`.

- **On-scale (good):** `4, 8, 12, 16, 24, 32` (multiples of 4, follow Material 8dp grid).
- **Off-scale (outliers):**
  - `2.dp` (action-bar vertical) — `AlbumActionBar.kt:63`, `PlaylistActionBar.kt:54`, `PlaylistsActionBar.kt:69`, `SortFilterBar.kt:89`, `ArtistSubTabHeader.kt:69`.
  - `6.dp` (pill spacer) — `FrostedGlassPill.kt:93,103`, `ArtistItem.kt:167`, widget preview.
  - `18.dp` icon size — `CollapsibleSection.kt:89,99`, `ArtistItem.kt:191`.
  - `20.dp` bottom gap for pill overlap — `ArtistItem.kt:119`.

### Recommendation

Introduce a `Spacing` object in `ui/theme/`:

```kotlin
object Spacing {
    val xxs = 2.dp     // tight vertical padding inside pills
    val xs  = 4.dp
    val sm  = 8.dp
    val md  = 12.dp
    val lg  = 16.dp
    val xl  = 24.dp
    val xxl = 32.dp
}
```

Replace inline `.dp` literals in `ui/` with these tokens. Exceptions (hero heights, explicit layout dimensions) stay inline but should be commented.

## 2. Corner Radii — Semantic Tokens Missing

### Finding

Seven distinct radii in use:

| Radius | Used for | Sites |
|---|---|---|
| `3.dp` | Seek thumb | `SeekBar.kt:41` |
| `4.dp` | Small album art in list rows | `SongListItem.kt:141`, `MiniPlayer.kt:130`, `PlaylistCollage.kt:35`, `SongPickerSheet.kt:117`, `NowPlayingComponents.kt:95` |
| `8.dp` | Action bars, section headers, most cards | 15+ sites |
| `12.dp` | `cavedIn` default, control buttons | `PlayerControls.kt:55`, `Modifiers.kt:64` |
| `16.dp` | MiniPlayer outer, widget, playlist detail | `MiniPlayer.kt:51`, `AlbumDetailScreen.kt:54` (PanelTopShape), widget previews |
| `20.dp` | Player controls outer pill | `PlayerControls.kt:54` |
| `percent = 50` | `FrostedGlassPill`, alphabetical index | `FrostedGlassPill.kt:46`, `AlphabeticalIndexSidebar.kt:59` |

Plus 3 asymmetric shapes (`AlbumItem.kt:81-83`, `AlbumDetailScreen.kt:272`, `NowPlayingScreenContent.kt:326`) — intentional "dovetailed" corners, OK.

### Recommendation

Prefer `MaterialTheme.shapes` and add a project-level `Shapes` object for domain shapes:

```kotlin
object AppShapes {
    val thumb  = RoundedCornerShape(4.dp)   // list album art
    val chip   = RoundedCornerShape(8.dp)   // action bars, section headers
    val card   = RoundedCornerShape(12.dp)  // control buttons
    val panel  = RoundedCornerShape(16.dp)  // detail panels, mini player
    val pill   = RoundedCornerShape(percent = 50)
}
```

Currently only **one** site uses `MaterialTheme.shapes.small` (`SongListItem.kt:76`); everywhere else is inline. Retarget the M3 shape scheme or use `AppShapes` consistently.

## 3. Colors — Dual Track (`myAccentColor` vs `LocalExtendedColorScheme`)

### Finding

Two parallel color systems exist:

- `ui/theme/Color.kt:301-303` defines ad-hoc globals `myAccentColor`, `myBackgroundDark`, `myFrostedGlassSurface`.
- `ui/theme/Theme.kt` already exposes `LocalExtendedColorScheme.current.accentColor.color` (the proper M3 extended scheme).

Usage is split roughly 50/50:

- Direct `myAccentColor` import (17 files): `AlbumItem.kt`, `MiniPlayer.kt`, `CollapsibleSection.kt`, `SortFilterBar.kt`, `PlaylistsActionBar.kt`, `ArtistSubTabHeader.kt`, `FrostedGlassPill.kt`, `HistoryTabScreen.kt`, `AlbumDetailScreen.kt`, `Modifiers.kt`, `NowPlayingWidgetPreview.kt`, `SeekBar.kt` (commented), etc.
- Through extended scheme: `SongListItem.kt` (`accentColor()` helper), `ArtistItem.kt`, `PlaylistItem.kt`.

Result: **the accent color cannot be themed per contrast level**. `myAccentColor` is a static literal; `LocalExtendedColorScheme.current.accentColor.color` already swaps between `extendedLight/extendedDark/extendedLightMediumContrast/extendedLightHighContrast/…`.

### Other color issues

- Hardcoded `Color(0xFFD32F2F)` — `QueueSheet.kt:187`. Use `MaterialTheme.colorScheme.error`.
- Hardcoded shadow colors `Color(0xFF2E292C)` / `Color(0xFF000000)` — `PlayerControls.kt:96-97`. Fine as private constants but document the intent.
- `Color.White.copy(alpha = …)` in `PlayerControls.kt`, `GlassEffect.kt`, widget — uses literal white in a "dark-only" context. Acceptable for specular highlights but should be named constants (`GlassHighlight`, `GlassBorder`).
- Near-identical gradient triplet repeated inline **6+ times**:

  ```kotlin
  listOf(
      myAccentColor.copy(alpha = 0.24f),
      myAccentColor.copy(alpha = 0.75f),
      myAccentColor.copy(alpha = 0.24f),
  )
  ```

  Sites: `MiniPlayer.kt:76-78`, `SortFilterBar.kt:63-65`, `PlaylistsActionBar.kt:47-49`, `CollapsibleSection.kt:60-62`, `AlbumDetailScreen.kt:141-143`, `Modifiers.kt:48-50` (already inside `gradientBorderStroke`).

  → `gradientBorderStroke()` already exists in `Modifiers.kt`. Five callers re-build the brush by hand.

### Recommendation

1. **Delete** `myAccentColor`, `myBackgroundDark`, `myFrostedGlassSurface` from `Color.kt`. Route all accent reads through `LocalExtendedColorScheme.current.accentColor.color` (or a convenience `@Composable accent()` top-level function).
2. Replace the 5 hand-rolled gradient-border sites with `Modifier.gradientBorderStroke()`.
3. Move `QueueSheet.kt` red to `colorScheme.error`.
4. Extract an `accented(isActive: Boolean): Color` `@Composable` helper — replaces the `if (isActive) myAccentColor else MaterialTheme.colorScheme.onSurface` pattern currently repeated in `AlbumItem.kt`, `ArtistItem.kt`, `MiniPlayer.kt`, `PlaylistItem.kt`, `ArtistSubTabHeader.kt`, `HistoryTabScreen.kt`. A local version already exists as `accentColor(accented)` in `SongListItem.kt:54` — promote it to `ui/theme/`.

## 4. Typography — Ad-hoc Weight Overrides

### Finding

The `AppTypography` definition in `Type.kt` has suspicious defaults:

- `titleMedium` → `FontWeight.Thin` (line 121). Usually `Medium` or `SemiBold`; Thin is borderline unreadable at body size.
- `displayLarge/displaySmall/headlineLarge/titleLarge` → `ExtraBold` (some intentionally).
- `labelSmall` → `fontSize = 12.sp, Normal` — duplicates default.

Downstream, callers repeatedly patch weight:

```kotlin
style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
```

Seen in `SongListItem.kt:217`, `PlaylistItem.kt:133`, `AlbumItem.kt:251`, `CollapsibleSection.kt:78`, `ArtistItem.kt:175`, `NowPlayingComponents.kt:116`. This is a symptom — the default is too thin.

### Hardcoded sizes

- `fontSize = 9.sp` — `AlphabeticalIndexSidebar.kt:110`. Below Material's 11sp accessibility floor.
- `fontSize = 13/14/15.sp` in widget files. Glance uses its own typography system; acceptable, but prefer constants (`WidgetTitleSize`, `WidgetSubtitleSize`).

### Recommendation

1. Fix `titleMedium` to `FontWeight.Medium` or `SemiBold` in `Type.kt` — removes the 6 downstream `.copy(fontWeight = SemiBold)` calls.
2. Audit `fontSize = 9.sp` in `AlphabeticalIndexSidebar` — minimum should be 11sp or use `labelSmall`.
3. If some screens genuinely need Thin title text, create a named variant (`titleMediumThin`) rather than patching at call sites.

## 5. Sizing — Touch Targets & Icon Sizes

### Icon sizes (drift)

| Size | Count | Usage |
|---|---|---|
| `12.dp` | 1 | Star rating |
| `16.dp` | 2 | Menu button inside album card, filter chip leading icon |
| `18.dp` | 3 | Collapsible-section actions, artist overflow |
| `20.dp` | 3 | Album play overlay, artist play overlay |
| `24.dp` | ~15 | Standard action-bar icons, back button, tabs |
| `28.dp` | 2 | Now-playing queue / more |
| `32.dp` | 5 | MiniPlayer play icon, queue inner |
| `40.dp` | 5 | MiniPlayer skip buttons, now-playing prev/next |

Three distinct "small" sizes (`16/18/20`) do essentially the same job. Two distinct "large" sizes (`32/40`).

### Touch targets

- `CollapsibleSection.kt:84,94,110` — `IconButton` with `Modifier.size(36.dp)` is **below Material's 48dp minimum accessibility target**.
- `ArtistItem.kt:191` — 18dp `noRippleClickable` overflow menu icon has no expanded hit area.
- `AlbumItem.kt:211` — 16dp `MoreVert` icon inside a 48dp hit area (OK).

### Recommendation

Collapse icon sizes to a token ladder:

```kotlin
object IconSize {
    val xs = 16.dp   // inline / chip
    val sm = 20.dp   // compact list-row trailing
    val md = 24.dp   // standard action bar
    val lg = 32.dp   // prominent (player controls)
    val xl = 40.dp   // hero (MiniPlayer play)
}
```

Fix `CollapsibleSection` to use 48dp `IconButton` with 24dp inner icon.

## 6. Componentization — High-Value Consolidations

### 6.1 Action bar — five near-identical implementations

| File | Leading | Trailing | Border | Bg |
|---|---|---|---|---|
| `AlbumActionBar.kt` | `songCount` Text | Shuffle + PlayAll | `accentBorderBrush` param | `frostedGlassRendered` |
| `PlaylistActionBar.kt` | `label` Text | Shuffle + PlayAll | `gradientBorderStroke()` | `frostedGlassRendered` |
| `PlaylistsActionBar.kt` | empty spacer | Create playlist | inline gradient brush | `frostedGlassRendered` |
| `SortFilterBar.kt` | Sort `FilterChip` | Shuffle + PlayAll | inline gradient brush | `frostedGlassRendered` |
| `ArtistSubTabHeader.kt` | Songs/Albums toggle | Shuffle + PlayAll | `gradientBorderStroke()` | `frostedGlassRendered` |

All share:
- `RoundedCornerShape(8.dp)` (named `BarShape`/`TabBarShape`/`barShape` inconsistently).
- Outer padding `horizontal = 12.dp, vertical = 4.dp` (three of five).
- Inner row padding `horizontal = 8.dp, vertical = 2.dp` (all five).
- Right-aligned `IconButton { Icon(size = 24.dp) }` cluster.

**Extract** `FrostedActionBar(leading: @Composable RowScope.() -> Unit, actions: @Composable RowScope.() -> Unit)` into `ui/components/`. Each screen-specific bar becomes ~15 lines. `PlaylistActionBar.kt` and `AlbumActionBar.kt` in particular are 90% duplicated.

### 6.2 Frosted-glass container — repeated 2-box pattern

```kotlin
Box(modifier = ...clip(shape)) {
    Box(Modifier.matchParentSize().frostedGlassRendered())
    Row { content }
}
```

Seen verbatim (or near-verbatim) in all five action bars plus `PlaylistDetailScreen.kt:199`, `MiniPlayer.kt`, `AlbumActionBar`. Extract `FrostedGlassSurface(shape, border?, content)`.

### 6.3 Accent border brush — 5 hand-rolled copies

Already covered in §3. Replace with `Modifier.gradientBorderStroke()` at call sites.

### 6.4 Accent-or-default color helper

See §3 recommendation. Currently re-derived in 8+ composables.

### 6.5 Circular icon-over-image overlay — 2 copies in one file

`AlbumItem.kt:159-215` — **twice** builds the same 48dp-hit-area / 32dp-circle / 0.45-alpha-black / icon-inside stack (once for play, once for menu). Extract `OverlayIconButton(icon, onClick, contentDescription, modifier)`.

### 6.6 `DetailTopBar` wrappers

`AlbumDetailTopBar.kt` and `ArtistDetailTopBar.kt` are both 30-line pass-through wrappers that only build the subtitle string. The subtitle-building logic could live at the caller; the wrappers add indirection with no encapsulation. Consider deleting them and calling `DetailTopBar` directly from each screen.

### 6.7 Reusable "sticky-header background mask"

`AlbumActionBar.kt:46` and `ArtistSubTabHeader.kt:50` both wrap the bar in `Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f)))` to mask scrolling content behind the sticky header. `PlaylistActionBar` and `SortFilterBar` don't — a visual inconsistency. Decide once and apply everywhere.

## 7. `noRippleClickable` Usage

`noRippleClickable` is used ~12 times across the codebase (SongListItem, FrostedGlassPill previews, CollapsibleSection, AlbumItem, ArtistItem, ArtistSubTabHeader, etc.). It removes Material ripple feedback entirely.

This is fine when rendering a custom active state (album card, artist pill), but mixing `clickable` and `noRippleClickable` within one component (`PlaylistItem.kt` uses `.clickable`, `ArtistSubTabHeader.kt` uses `.noRippleClickable` on tab text) is inconsistent.

**Recommendation:** Document when each is allowed; consider a `softClickable` helper with a subtle custom indication for list rows so behaviour is uniform.

## 8. Shape Constants — Private `val` Drift

Files define shape constants privately (good pattern) but with inconsistent naming:

- `PlayerControls.kt` → `PillShape`, `ButtonShape`, `PlayButtonShape`
- `MiniPlayer.kt` → `PillShape`, `InfoBackgroundShape`
- `AlbumActionBar.kt` / `PlaylistActionBar.kt` / `ArtistSubTabHeader.kt` → `BarShape` / `TabBarShape`
- `SortFilterBar.kt` / `PlaylistsActionBar.kt` / `CollapsibleSection.kt` → inline `val barShape`
- `SeekBar.kt` → `TrackShape`, `ThumbShape`

Two files name the same shape `PillShape` but with different values (`MiniPlayer` = 16.dp, `PlayerControls` = 20.dp). Confusing.

Consolidate through the `AppShapes` object suggested in §2.

## 9. Motion — Centralised (Good)

`MotionTokens` in `ui/theme/Motion.kt` is well organised. No action required.

One gap: inline `tween(…)` / `spring(…)` usages in `CollapsibleSection.kt:51` (`animateFloatAsState`) and widget files. Consider routing these through `MotionTokens.EasingStandard` for consistency.

## 10. Prioritised Action List

Ranked by impact × ease:

| # | Action | Impact | Effort |
|---|---|---|---|
| 1 | Replace 5 hand-rolled gradient brushes with `gradientBorderStroke()` | High | S |
| 2 | Extract `FrostedActionBar` (kills ~60% of action-bar code) | High | M |
| 3 | Delete `myAccentColor` + route accent through `LocalExtendedColorScheme` | High | M |
| 4 | Add `Spacing`, `AppShapes`, `IconSize` tokens in `ui/theme/` | High | S |
| 5 | Fix `titleMedium` weight in `Type.kt`, drop downstream `.copy(weight=SemiBold)` | Medium | S |
| 6 | Extract `FrostedGlassSurface` (clip + glass layer + content slot) | Medium | M |
| 7 | Extract `accented(isActive)` helper; replace ternary sites | Medium | S |
| 8 | Fix `CollapsibleSection` IconButton to 48dp (a11y) | Medium | XS |
| 9 | Bump `AlphabeticalIndexSidebar` 9.sp → 11.sp+ (a11y) | Medium | XS |
| 10 | Fix hardcoded red in `QueueSheet.kt:187` → `colorScheme.error` | Low | XS |
| 11 | Collapse `16/18/20.dp` icon sizes to a single `IconSize.sm` (20) | Low | S |
| 12 | Inline or delete `AlbumDetailTopBar` / `ArtistDetailTopBar` wrappers | Low | XS |

## Appendix — File Coverage Summary

Files scanned: all 58 `.kt` files under `ui/`.  
Patterns counted via `rg`:

- `*.dp` literals: 364 (41 files)
- `RoundedCornerShape(...)`: 52
- Direct `Color(0x…)` outside theme: 4 (2 are private shadow tokens in `PlayerControls.kt`, 1 widget-preview bg, 1 hardcoded red in `QueueSheet`)
- `myAccentColor` direct reference: 17 files
- `fontSize = N.sp` at call site: 9 (7 widget, 1 sidebar, 2 `Type.kt` overrides)
- `fontWeight = FontWeight…` at call site: 26 (of which 8 are in `Type.kt`)

No issues found with: motion tokens (`Motion.kt`), Hilt wiring, navigation graph structure.