---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# Mini player, Direction H: a slice of Now Playing - Plan

> **Chosen by the maintainer on 2027-01-02**, from drawings compared at phone size (411dp). Nothing is
> built. Drawings: `.design/mini-player/DirectionH.dc.html`, `DirectionHEmpty.dc.html` and
> `DirectionHStates.dc.html`. It replaces Direction DF1 in [[mini-player-plan]].
> Issue: #333.

## Context

A review of release v1.5.0-2, run on the tablet at 1080x2400 and 420dpi, found:

- **The swipe up looks broken.** The bar stays in place and fades while the list shows through it. Past
  halfway the sheet jumps fully open and can't be pulled back. The fade is left over from the glass
  design, not a choice to keep.
- **The bar doesn't look like the page it opens.** It is grey; Now Playing takes its colours from the
  cover ([[now-playing-plan]], Direction 2A).
- **The artist is missing**, and the bar can't grow, so at 200% text even "Dots & Lines" is cut.

## Scope

**Included:** the bar's colours and layout, its last-song and can't-play states, large text, names for
TalkBack, and the swipe between the bar and Now Playing.

**Excluded:**

- The snackbars that cover the bar: issue #314.
- The queue sheet and Now Playing's own layout.
- Two bugs from the same review, which should land first as their own PRs because neither needs a drawing:
  - #331: skipping while paused keeps the previous song's position until playback starts.
    `onMediaItemTransition` in `PlayerRepositoryImpl.kt` never resets `currentPosition`.
  - #332: with the phone in light mode, the clock is black on the dark app and the navigation strip turns
    white. `NavGraph.kt` sets the status icons from the system theme; the strip's cause is not confirmed.

## Approach

### Colour: the same recipe as Now Playing

| Part | Value |
|---|---|
| NOW ground | swatch x `PANEL_SCALE` (0.15) |
| NEXT ground, and the navigation inset below it | swatch x `STRIP_SCALE` (0.11) |
| Title, skip icon | `onSurface` |
| Artist, next title | `NowPlayingSkin.secondary` |
| NEXT label | as `NowPlayingSkin.muted`, but lifted 0.60 instead of `MUTED_LIFT` (0.48) |
| Play block, playing | `onSurface` ground, NOW-ground glyph |
| Play block, paused | `NowPlayingSkin.pausedBlock` ground, `onSurface` glyph |
| Seam | 16% `onSurface` track; swatch fill, lifted by `seamFillForContrast` to 3:1 |
| No usable swatch | `NowPlayingSkin`'s neutral set: `surfaceContainerLow` and `surfaceContainer` |

Use `rememberNowPlayingSkin` rather than a copy, so the two surfaces can't drift apart. Colours
cross-fade between songs as they do there.

The label needs the larger lift: at 0.48 it measures 3.3:1 on Crying Lightning, and at 0.60 it measures
4.6:1.

**Rejected:** the same hue at the lightness of today's greys. It stood out more, but for Crying Lightning
it put `rgb(94,21,80)` next to a page that is `rgb(10,1,9)`, and the two read as different surfaces.

### Layout: still 80dp

Top to bottom, to the right of the 80dp cover:

1. **Seam, 3dp, on the bar's top edge.** It was between the bands. The new ground is only 1.03 to 1.11:1
   against the list, so the line now marks where the bar starts. Now Playing has its seam in the same
   place, on top of its panel. The grey hairline goes.
2. **NOW, 48dp.** Title over artist. The remaining time goes; the seam already shows progress.
3. **NEXT, 29dp.** The word NEXT and the title. The queue count and the arrow go, and no queue icon
   replaces them: a label and an icon together were too busy. The whole strip still opens the queue.

### States

- **Last song:** no NEXT strip, NOW takes its 29dp, and skip is disabled.
- **Can't play:** a short reason replaces the artist, and play is disabled. `PlaybackError` needs a short
  string per case, because the existing `np_error_*` texts are full sentences.
  #330 comes first: a failed track can lose its error state today.
- **No cover:** the disc on a neutral ground, as now.
- **Large text:** the bands grow instead of cutting. Every list reserves `MiniPlayerHeight`, and the
  sheet's peek uses it too, so the height has to become a function of the font scale, as
  `selectionBarHeight()` already is.

### Swipe

- One solid sheet that follows the finger from the first pixel. Nothing fades to show the list.
- The bar sits on the sheet's top edge, and its cover grows into the large one.
- The drag can be reversed at any point until the finger lifts. Today `PlayerSheetPanel` removes the
  bar from the tree past halfway, which ends the gesture.
- The sheet's rounded corners go; the app is square.
- Keep what removing the bar was for: once open, it must not take taps from Now Playing's bottom edge.

### TalkBack

The cover and the navigation inset are tap targets with no name today. Each repeats its neighbour's
action, so remove them from the accessibility tree rather than name them twice.

## Tasks

1. The bar: colours, layout, states, height at large text, TalkBack. Update `MiniPlayerBarTest`, which
   pins the seam between the bands, the queue count and the remaining time.
2. The swipe. Update `PlayerSheetStateTest`.

Each is its own branch and PR. The swipe comes second because it relies on the bar and the page sharing
a ground.

## Open questions

- **Is the seam visible enough on very dark covers?** On Crying Lightning its track is 1.26:1 against the
  list, the faintest of the six covers compared. Judge this on a device before merging task 1.

## Verification

- The four gates, then `bash scripts/device-test.sh run` for `MiniPlayerBarTest`.
- COMPARE against the drawings on a device, at phone size, at 100% and 200% text, with a dark cover, a
  bright cover, a black-and-white cover and no cover.
- Check contrast from a screenshot, not from the code.
- Judge the swipe on a release build: slow, fast, reversed before and after halfway, and started on the
  cover, the NOW band and the NEXT strip.
- After opening, tap Now Playing's up-next strip to prove the bar no longer takes its taps.
