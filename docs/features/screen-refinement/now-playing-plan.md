---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Now Playing — Direction 2A, "cover as ground"

> **Chosen, spiked, and merged (2026-08-30).** Built on `spike/now-playing-2a`, three code
> commits (`4703459` rebuild, `1c84f77` first screenshot review, `33905f3` day-one ground
> rework), then fast-forwarded onto `main`. The branch and worktree are gone. 290 unit pass and
> `assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest` pass on `main`
> post-merge; the instrumented suite was **not** device-run for any of the three commits — see
> §Verification. Sources in `.design/now-playing/` (`I2A.dc.html`, `I2AEmpty.dc.html`, the
> `D1`–`D4` / `I2B`–`I2D` option artboards, `canvas.json`). See [[screen-refinement-prompt]] for
> the workflow, which is not optional, and [[now-playing-sheet-plan]] for the earlier, separate
> sheet-drag mechanic this screen sits inside.

## What this is

Now Playing was the last screen still wearing everything the library restyle took off: a blurred
screenshot of the previous screen as a backdrop, a radial palette gradient over it, three
translucent `tertiaryContainer` pills holding the title/album/artist, a frosted pill behind the
transport with two counter-rotating diamonds for play/pause, and a 12dp rounded seek track with a
bordered thumb.

**2A replaces all of it with two fields meeting at a seam.**

- **Above the seam:** the cover, full-bleed, square, hard-edged. No rounded clip, no card.
- **Below the seam:** one flat opaque panel whose colour is sampled from the cover's own Palette
  swatch and scaled straight down — a per-channel multiply, not a blend toward black, so the
  ground keeps the cover's hue instead of merely being tinted by it. `BlurredBackground` and the
  gradient are gone from this screen; there is nothing translucent left for them to sit under.
- **The seam is the seek bar:** a 3dp rule at the cover's bottom edge, filled with the cover's
  swatch rather than the semantic accent, no thumb — the filled fraction is the playhead. The
  3dp rule is drawn at the top of a 16dp touch strip so a finger can still find it.
- **The title** takes the pivot header's own role (`displaySmall`, 36sp at weight 200),
  lowercased and on the 16dp spine exactly as Album, Artist and Playlist detail set their names,
  bleeding off the right edge rather than ellipsing.
- **The transport** is five square controls on the flat panel — repeat, previous, play/pause,
  next, shuffle. Play/pause is the only filled block. `NowPlayingStateLabel` writes the state in
  words below it.
- **The up-next strip** names the next track and opens the queue on tap; it is not a list.

Accent appears **nowhere** on this screen. Repeat and shuffle used to carry it in their ON
state; they no longer do (see below).

## Why 2A, over the other options

The canvas carried four first-pass directions (`D1` house-style, `D2` cover-as-ground, `D3`
type-leads, `D4` the-cover-is-the-seek-bar) and four "best-of" refinements (`I2A`–`I2D`). 2A is
the synthesis the artboard title calls "best-of": **D2's committed opaque ground** (the screen
finally has a real ground instead of a screenshot standing in for one), **D3's hero title** on
the spine, and **D4's seam-as-seek-bar**. 2B (inset block), 2C (cover behind everything) and 2D
(stepped neutral field) each kept one translucent or floating element that 2A removes.

## Deliberate divergences from the artboard

Four, each a knowing departure recorded here so it is not "corrected" later by someone reading
the drawing.

1. **The rating is five tappable cells, always — not a control that collapses once set.** The
   `I2A` artboard draws a hybrid: five cells when unset, collapsing in place to one star + digit +
   word once a value is set. The standing library decision (`library-restyle-design.md`
   §"The rating is `★4`, not `★★★★☆`") is also a compact star+digit. **This screen is a scoped
   exception, decided 2026-08-30.** The library row is a 64dp strip where horizontal space is
   scarce and the rating is a *display*; Now Playing is a full screen where the rating is
   primarily an *input*, and a control you can only change by first dismantling the display of it
   is the worse control here. What survives from the drawing is the second line: the enum's own
   word, and the Favourites threshold stated as a fact (`FAVES FROM HERE`, its tick in the gap
   before the fourth cell) rather than hidden behind a heart. The heart is gone; `Rating.FAVORITE`
   is the fifth star. The `Rating`/`FAVORITE` data-model bug underneath (five stars and FAVORITE
   are the same value) is knowingly untouched — a separate commit.

2. **Repeat / shuffle ON is a hard 2dp rule under the glyph, not `Icons.Default.RepeatOn` /
   `ShuffleOn`.** Those glyphs each ship their own filled rounded container, which put the one
   rounded shape and the one accent this screen is supposed to carry nowhere back into the
   transport row. ON is now the plain glyph in `onSurface` over the same underline the library
   uses to mark an active pivot; OFF is the same glyph dimmed with no rule. The glyph does not
   move between states, so nothing in the row shifts on a tap.

3. **The paused play/pause block is `NowPlayingSkin.pausedBlock`, not the rating cell's ground.**
   The cell sits one container rung above the panel; at 56dp square that read as a hole on a
   device, not a block. `pausedBlock` is lifted a quarter of the way to `onSurface` rather than
   multiplied down from the swatch, because a multiply lands back in the panel whenever the cover
   is dark.

4. **The day-one ground is a stepped wash, not the artboard's two-tone field.** The `I2AEmpty`
   artboard (borrowed from D4) draws a flat unplayed field plus a lighter played strip split by a
   bright playhead. At 0:00 that collapses to a single near-black rectangle exactly where a cover
   would be — a failed image load, not a design. See §"The day-one ground" for what replaced it.
   The artboard has **not** been updated to match, because the canvas is published and editing one
   draft in place would desynchronise it.

## The day-one ground

With no cover there is no swatch, so `NowPlayingGround` stops rendering a picture and
`NowPlayingSkin` falls back to the theme's neutral surfaces (which is literally what the day-one
artboard was drawn out of — its panel `#1C1B1B` is `surfaceContainerLow`, its seam track
`#2B2A2A` is `surfaceContainerHigh`, to the byte). The ground itself becomes `SteppedWashGround`:
a hard-edged five-band vertical staircase.

The first spike pass built this as the raw container ladder top-to-bottom
(`surfaceContainerHighest` → `Lowest`) with the played side that same ladder lifted one rung.
Recaptured on a Galaxy S22 Ultra at 1080×2400, three things failed **only at 0:00**, invisible in
both the drawing and the code, and were fixed in `33905f3`:

- **The 2dp playhead was drawn unconditionally**, so at position zero it was a rule pinned to the
  far-left edge — a stray border, not a readout. It now draws only once there is a played portion;
  the seam seek bar directly below carries 0:00.
- **The ladder's middle rungs sit four values apart** (`surfaceContainer` / `surfaceContainerLow`),
  so the staircase collapsed into one flat block wherever nothing was lifted. The ramp is now
  stepped **evenly** between `surfaceContainerLowest` and `surfaceBright` — ~10 values a band,
  enough for the structure to read as deliberate with no progress to carry it. The played side is
  every band lifted the same fraction (`PLAYED_LIFT = 0.14`) toward `onSurface`, so the lift no
  longer fades out at the top where the ladder ran out of rungs.
- **The ramp ran light at the top**, putting its brightest band under the two scrimmed corner
  blocks; the dark blocks over the light band cut a lighter strip that read as a header bar, and a
  large light rectangle at the top of a square is the shape a failed cover takes. The ramp now
  runs **dark at the top and lightens toward the seam**: the corner blocks sit on the darkest band
  and disappear into it, and the bright end is a band above the seek bar where it reads as a
  lead-in to the control.

No value in the wash comes from the song, so the field is identical for every track and cannot
inherit a swatch that survived a failed image load.

## Structure of the code

New files under `ui/player/`:

- **`NowPlayingSkin.kt`** — `NowPlayingSkin` (`@Immutable` data class of every colour the screen
  paints) and `rememberNowPlayingSkin` / `rememberCoverSwatch`. Two modes: art-derived (every
  colour multiplied/lerped from the cover's `lightVibrant ?: vibrant ?: darkVibrant` swatch) and
  neutral (theme surfaces). Fills cross-fade between songs; `isArtDerived` is not animated because
  it selects a different ground *structure*.
- **`NowPlayingGround.kt`** — the full-bleed square (`SubcomposeAsyncImage`, both loading and
  error slots fall to the wash), `SteppedWashGround`, and `NowPlayingCornerBlock` (48dp scrimmed
  square, one glyph).
- **`NowPlayingRating.kt`** — `NowPlayingRatingRow`, the five-cell control and the threshold line.
- **`NowPlayingGestures.kt`** — `rememberSheetScrollConnection` (drag-down-to-dismiss via nested
  scroll, fling-up-to-open-queue) and `Modifier.swipeToSkip` (horizontal skip with the shared
  `artOffset` tilt). Lifted out of `NowPlayingScreenContent` unchanged, for file length only.

> **Superseded in part, 2026-09-10.** The song-change transition described here -- an
> `AnimatedContent` sliding the whole song block, with `swipeToSkip` driving a shared `artOffset`
> tilt -- was replaced by the deck (#108). Only the cover and the title block move now; the seam,
> the rating row and the transport are fixed structure. The 3D tilt, `MotionTokens.SwipeExitFling`
> and `songSlideEnter`/`songSlideExit` are all gone. Everything else on this page still stands.
> See [[now-playing-skip-transition-plan]].

Rewritten: `NowPlayingScreenContent.kt` (now a `verticalScroll` column, transport group in flow
rather than bottom-anchored — see `1c84f77`), `NowPlayingComponents.kt` (`NowPlayingTrackInfo`,
`NowPlayingUpNextStrip`, `NowPlayingStateLabel`, the shared `NowPlayingMetaLabel` style),
`PlayerControls.kt` (five flat squares, the ON rule), `SeekBar.kt` (3dp seam on a 16dp strip, no
thumb), `NavGraph.kt`, `NowPlayingPreviews.kt`.

Strings: `np_never_played`, `np_play_count` plural, `np_rating_*`, `np_faves_threshold`,
`np_state_*`, and eleven `cd_*` accessibility strings that were literals in the composables
until 2A. All uppercase **in the resource**, not via a text transform — the mono meta style does
not uppercase anything and every call site that relied on it to shipped lowercase.

## Verification

- `assembleDebug`, `assembleDebugAndroidTest`, `ktlintCheck`, `testDebugUnitTest` pass offline on
  `main` post-merge. **290 unit tests, 0 failures** — unchanged across all three commits; none of
  2A is unit-testable (icons and colours never reach the semantics tree, the same blind spot the
  library restyle documented).
- Instrumented: **152 `@Test` by source count** (was 138 device-run after the playlist spike).
  `NowPlayingScreenContentTest` rewritten to 22 cases including a measured assertion that the
  rating-to-transport gap has a ceiling. **The suite has NOT been device-run for any 2A commit** —
  the device was behind a keyguard for the review commit, and the merge was taken on the source
  count. This is the outstanding gate.
- Day-one states recaptured on a Galaxy S22 Ultra at 1080×2400 / 420dpi after `33905f3`: no edge
  line, five distinct steps, no header seam, reads as a deliberate panel rather than a broken
  image. The `ZzCaptureHarness` used for the recapture was a throwaway and was not merged.

## Outstanding

- **Instrumented suite device-run** for the 2A commits (above).
- **Full artboard COMPARE** — only the day-one state was compared on a device against `I2AEmpty`.
  The populated / rated / paused states have device captures (`01`–`03` in the review) but were
  not put beside `I2A` frame by frame.
- **`.design/now-playing/` is untracked on `main`** — the option and best-of artboards plus
  `canvas.json` want their own design commit.
- **Light theme** is undesigned here as everywhere in this effort.
- The **`Rating` / `FAVORITE` data-model bug** (divergence 1) still wants its own commit.
- Proportions verified on one 450dp phone forced to a 1080×2400 viewport; the design targets
  ~360×760 artboards.
