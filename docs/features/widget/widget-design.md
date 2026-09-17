---
type: design
feature: widget
phase: 8
status: superseded
tags:
  - type/design
  - status/superseded
  - feature/widget
---

# Now Playing Widget - Design

> **Corrected 2026-09-16.** This doc described the original Phase 8 build and had not been touched
> since. Three separate rounds of work have overtaken it: Direction E (2026-09-14), the device audit
> (2026-09-15) and the round-2 canvas (2026-09-16). Most notably it claimed the widget is themed
> around a brand accent `#FF1D58` - that accent has been gone since Direction E, and the *semantic*
> accent that briefly replaced it was overturned on device. The history below is now accurate; the
> live design is [[screen-refinement/widget-plan|the Direction E plan]] plus the round-2 canvas mirrored at
> `.design/widget/round-2/`.

## Overview

A Jetpack Glance home screen widget showing the current song with playback controls, at two
responsive sizes (4x1 and 4x2). Its ground is dark and opaque, borderless and square; separation
from the wallpaper is carried by ground colour alone.

## Files, as they stand

### `ui/widget/`
| File | Role |
|---|---|
| `NowPlayingWidget.kt` | The `GlanceAppWidget`: state read, `SizeMode.Responsive` set, ground, tap-to-open, and the STANDARD/TALL dispatch |
| `NowPlayingWidgetStandard.kt` | The 4x1 layout |
| `NowPlayingWidgetTall.kt` | The 4x2 layout |
| `NowPlayingWidgetSections.kt` | Shared primitives: `ControlButton`, `AlbumArt`, the fixed dark colour tokens |
| `NowPlayingWidgetHelpers.kt` | Pure helpers: `widgetArtTargetPx`, `calculateInSampleSize`, `decodeSampledAlbumArt` |
| `WidgetArtCache.kt` | Process-wide art memo, hits **and** misses (#128 / A9, and W6) |
| `NowPlayingWidgetUpdater.kt` | Writes playback state into Glance `Preferences`, pre-decodes art off Main, calls `updateAll()` |
| `WidgetActionCallbacks.kt` | The transport `ActionCallback`s - a short-lived `MediaController` and one session command |
| `NowPlayingWidgetReceiver.kt` | `GlanceAppWidgetReceiver` entry point |
| `WidgetStateKeys.kt` | DataStore preference keys |

### Elsewhere
- `service/WidgetPlaybackCommands.kt` - the session commands the widget sends, and their handler
- `data/SavedPlaybackSession.kt` - the shared reader/writer behind resume-where-you-left-off
- `res/xml/now_playing_widget_info.xml` - provider metadata, including `initialLayout` (W8)
- `res/drawable/` - `widget_background.xml`, `widget_album_art_clip.xml`, `widget_control_bg.xml`,
  `widget_play_btn_bg.xml`, `ic_widget_play/pause/skip_next/skip_previous.xml`

**Gone:** `NowPlayingWidgetPreview.kt` (Glance has no `@Preview`; the parallel Compose mirror drifted
and was deleted - the canvas artboards do that job now), and `PlaybackService`'s three `ACTION_*`
constants with their `onStartCommand` block.

## Design decisions, with their history

- **No brand accent.** The widget originally hardcoded `#FF1D58` to match an early MiniPlayer.
  Direction E removed it: the standing rules forbid brand accent on player chrome. Direction E then
  proposed the *semantic* accent `#FFB2B8` on the play block as the one sanctioned exception
  (Decision 2) - and **COMPARE pass 1 overturned that too**, on device, because a filled slab among
  thin glyphs was the loudest object on the whole home screen. Play/pause now carries its primacy by
  **glyph size**, not by fill. `WidgetAccent` / `WidgetOnAccent` no longer exist.
  *Round 2 restores a filled block, but in `onSurface` rather than accent, at the mini player's own
  geometry - a 40dp square (`IconSize.xl` / `AppShapes.none`) inside a 48dp `TouchTarget`.
  `MiniPlayerNowBand` ships exactly that today, for a reason recorded in code: a block that
  empties out reads as disabled. So the "accent on player chrome" objection does not apply to it;
  the weight question from pass 1 still does, and is flagged on the canvas.*

- **Fixed dark semantic tokens, not `GlanceTheme.colors`.** `GlanceTheme`'s composition tree does not
  wrap `SyncPlayerTheme`, so the extended scheme is unreachable from widget code. The widget pins
  `onSurfaceDark` / `onSurfaceVariantDark` directly. The ground is always dark, so there is no light
  variant to fall back to.

- **A session command, not `startForegroundService`.** *This inverts the original decision.* The
  first build sent custom intents to `PlaybackService.onStartCommand`. Media3 only keeps the
  foreground-start promise for intents **it** recognises, so pausing from the widget threw
  `ForegroundServiceDidNotStartInTimeException` 30s later and then bricked the widget via
  `am_proc_bad` (W1, dropbox-confirmed). The widget now binds a short-lived `MediaController` through
  `context.applicationContext` - a Glance `ActionCallback` runs on a `ReceiverRestrictedContext`,
  which refuses `bindService` outright - and sends one awaitable session command.

- **Glance `Preferences` for state.** Unchanged and still right: the updater writes metadata into
  DataStore before `updateAll()`, and the widget reads `currentState<Preferences>()`. No Hilt needed
  in widget context.

- **`SizeMode.Responsive` with two breakpoints.** Unchanged in shape, wrong in its numbers: both
  declared sizes sat *above* their real measured boxes, so **TALL never once rendered** (W4) and
  landscape 4x2 fell through entirely. **Fixed in `952248a`**, with a probe build rather than an
  inference: a declared size is a *selection threshold*, not a cell size, and the host keeps entries
  where `ceil(available) + 1 > declared`, measured against the host view's own content box rather
  than `appWidgetSizes`. Now `250x72` and `250x130`.

- **Title and artist are ONE joined `Text`** at STANDARD (`joinTitleAndArtist` +
  `widget_title_artist`), stacked in two colours at TALL. Decision 4 originally weighted the title
  and left the artist unweighted, reasoning the artist could never be pushed out; Glance compiles
  that to a LinearLayout that measures the unweighted child at `wrap_content` first, so a long
  credit took the whole row and the title rendered as a bare ellipsis (W3). One string cannot do
  that to itself. Fixed in `952248a`; targets went 44dp to 48dp with the freed vertical.

- **`FLAG_ACTIVITY_SINGLE_TOP or FLAG_ACTIVITY_CLEAR_TOP`** on the widget tap, so it fronts the
  existing activity rather than restarting playback. Unchanged.

- **Art is downsampled, cached and pre-warmed** (#128 / A9). Misses are memoised too, or a track with
  an unresolvable `artworkUri` re-runs a failing `ContentResolver` open on every update - once in the
  pre-warm and once on Glance's composition thread (W6).

## Open

W3 (the text block) and W4 (the breakpoint) were the two open design questions. **Both are fixed and
on device** (`952248a`, merged into this branch 2026-09-16 after sitting unmerged in a worktree).

What is drawn but **not built** is the round-2 canvas's own additions: the up-next band, the sampled
ground, the trailing transport cluster, the shared empty state, and the grown 4x2 cover (the fix for
W11). The rating slot stays blocked on [#97].

---

**Plan docs**: [[widget/widget-plan|the original Phase 8 plan]] (this folder) and
[[screen-refinement/widget-plan|Direction E]] (the relayout, the device audit, and what is live).
**Canvas**: `.design/widget/` (round 1, A-E) and `.design/widget/round-2/` (F, decided).

[#97]: https://github.com/jishimwe/SyncPlayer/issues/97
