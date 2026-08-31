---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Mini player -- Direction DF1, "the line between now and next"

> **Chosen, spiked, and merged to `main` 2026-08-30.** Built on `spike/mini-player-df1` in a
> worktree, five commits (`4f1d25f` rebuild, `116330d` hairline fix, `a239983` relational test
> widths, `40dadfd` the two COMPARE tweaks), fast-forwarded onto `main`; branch and worktree
> gone. Four gates pass offline on `main` post-merge -- `assembleDebug assembleDebugAndroidTest
> ktlintCheck testDebugUnitTest`. **Unit 297 / 0 / 0** (the "290" CLAUDE.md carried was already
> stale before this work). **`MiniPlayerBarTest` 31/31 device-run** on a Galaxy S22 Ultra at a
> forced 1080x2400 / 420dpi viewport. See §"What actually shipped" for how the build diverged
> from this plan.

> **Chosen 2026-08-30.** Canvas: `.design/mini-player/` (`Main.dc.html` =
> current, `DirectionA`..`DirectionG` + `DirectionDF1`/`DirectionDF2` and their `*Empty`
> day-one artboards, `canvas.json`, `cover.jpg`). Published canvas artifact:
> https://claude.ai/code/artifact/4cf03b32-10ae-4961-b9d0-c1398b2b9e05 . Workflow is
> [[screen-refinement-prompt]] and it is not optional. Harmonises with [[now-playing-plan]]
> (Direction 2A, "cover as ground"), whose collapsed peer this is.

## What this is

The mini player already went square and full-bleed in the library restyle (task 27e / task 37),
but it still diverges from Now Playing 2A in three ways, and one plain defect turned up on device
during capture:

- **Album art is clipped `AppShapes.subtle` (4dp rounded)** -- against "square is the default".
- **The progress underline and the play/pause background use the semantic accent**
  (`LocalExtendedColorScheme.current.accentColor.color`). 2A deliberately took the accent *off*
  the player and moved the seek fill to the cover's own Palette swatch.
- **The second line is bespoke** (`MonoTabularNumerals`, 12sp, not uppercased) rather than 2A's
  `NowPlayingMetaLabel`.
- **`AsyncImage` has no `error`/fallback painter**, so a missing/last-not-yet-loaded cover renders
  as an empty 56dp gap left of the title. `SongItem` rows fall back to `Icons.Default.Album`;
  the mini player does not. This is the day-one state for this component and it looks broken.

DF1 rebuilds the bar as a **two-band now/next strip with the seek bar as the line between the
bands**, on the same 80dp footprint.

## The anatomy (populated, playing)

Within the existing `MiniPlayerHeight = 80.dp` content box (keep the constant -- it is referenced
across the app for bottom-padding maths), plus the unchanged navigation-bar inset below it:

- **Cover:** full-bleed **80dp square**, hard-edged (`AppShapes.none`), flush to the screen's
  left edge -- no 16dp spine on the left, the cover *is* the bar's left boundary. Spans both
  bands. `SubcomposeAsyncImage` (or `AsyncImage` with an `error` painter) falling back to
  `Icons.Default.Album` on a container ground, matching `SongItem`.
- **NOW band, 50dp**, `surfaceContainerHigh` (`#2B2A2A`), content inset 16dp from the cover's
  right edge: the **title** (`titleMedium`, `onSurface`, one line, ellipsis) as the only weighted
  child; then the **remaining-time** meta (`NowPlayingMetaLabel`, uppercased, `onSurfaceVariant`);
  then **play/pause** as one filled `onSurface` square block (24dp glyph in `surface`), then
  **skip-next** (24dp glyph, `onSurfaceVariant`). **No skip-previous** -- it lives in Now Playing
  and on the horizontal swipe.
- **The seek bar IS the line between NOW and NEXT:** a **3dp rule**, full width of the band
  region (from the cover's right edge to the screen edge), unfilled track
  `onSurface.copy(alpha = 0.16f)` (or `outlineVariant`), **filled left-to-right from the cover's
  Palette swatch** -- the same swatch source 2A's `rememberCoverSwatch` uses
  (`lightVibrant ?: vibrant ?: darkVibrant`). Non-interactive, no thumb. This is the playhead:
  it advances from the now-playing info toward the what's-next info.
- **NEXT band, 27dp**, `surfaceContainer` (`#201F1F`) -- one rung down, separated by ground not a
  border: `NEXT` label (`NowPlayingMetaLabel`, `outline`), the next track's title
  (`bodyMedium`/13sp, `onSurfaceVariant`, one line, ellipsis), an `N queued` count
  (`NowPlayingMetaLabel`, `outline`), a chevron. **The whole band is one tap target that opens
  the queue sheet**, exactly as 2A's up-next strip does.
- **Navigation-bar inset:** unchanged -- blank space below the content, painted with the NEXT
  band's colour so the background still reaches behind the gesture bar.

Accent appears **nowhere**. The only colour in the bar is the swatch-filled seam.

## The day-one / degraded state (`DirectionDF1Empty` artboard)

Freshly scanned library: no cover, playback at 0:00, nothing queued yet.

- No cover -> the 80dp square is the `Icons.Default.Album` disc on a container ground.
- No swatch -> the seam falls back to the neutral unfilled track only (as 2A's neutral skin does).
- **Nothing queued -> the NEXT band is omitted entirely.** The NOW content then centres in the
  full 80dp, and the 3dp seam drops to the bar's bottom edge (above the nav inset), unfilled at
  0:00. So the degraded bar is a plain 80dp strip with a full-height disc and an empty seam --
  it does not hold a 27dp empty slot open.
- The remaining-time meta shows just `-M:SS`; the `up next N` segment is already omitted by
  `buildMiniPlayerSecondLine` when the count is 0, so no new logic there -- but the NEXT *band*
  needs its own "is the queue non-empty" guard.

## What changes in code

- **`MiniPlayer.kt`** -- the composable is rebuilt from a single centred `Row` into the
  cover + `Column(NOW, seam, NEXT)` structure above. The pure helpers
  (`progressFraction`, `upNextCount`, `formatRemainingTime`, `buildMiniPlayerSecondLine`) are
  unaffected; `buildMiniPlayerSecondLine`'s job shrinks to just the remaining time now that
  "up next" moved into its own band, but keep the helper and its tests -- decide during the
  spike whether the NOW meta still wants the combined string or just the time.
- **Cover swatch** -- reuse 2A's `rememberCoverSwatch` / the swatch plumbing in
  `NowPlayingSkin.kt` rather than re-deriving a Palette. If that means lifting `rememberCoverSwatch`
  to a shared location, that is the first real answer to the extraction question the detail
  screens left open -- flag it, do not do it silently.
- **Fallback painter** -- add `error = rememberVectorPainter(Icons.Default.Album)` (or the
  `SubcomposeAsyncImage` equivalent) so missing art stops rendering blank.
- **Strings** -- new plurals/resources for the NEXT band (`NEXT`, `N queued`, the queue-open
  content description). Uppercase in the resource, not via a text transform (matches 2A).
- **`NavGraph.kt`** -- the NEXT band's tap needs to open the queue sheet; wire it to the same
  action 2A's up-next strip uses.
- **`MiniPlayerPreviews.kt`** -- add the day-one (no art / no queue) and no-NEXT states.
- **Tests** -- `MiniPlayerTest` (unit, pure helpers) must not drop. `MiniPlayerScreenContentTest`
  (instrumented) gains cases: NEXT band present vs omitted, seam fill fraction, queue-open tap,
  fallback painter. Instrumented floor 138 (source count) must not drop; unit floor per
  [[screen-refinement-prompt]] is 255 -- current is 290.

## Deliberate divergences / risks to weigh at COMPARE

1. **NEXT band is 27dp -- below the 48dp touch minimum.** (This plan first cited 44dp; that is
   the iOS figure. Material and Android's accessibility scanner want 48dp. Corrected per
   DRIFT-4, issue #32.) It is a *disclosure* target (opens the queue), never an action target,
   and the whole band including its 16dp of vertical neighbourhood is tappable, but it is still
   small. If it does not feel reachable on device, the fallbacks are: grow NOW->NEXT split to
   46/31, or make the chevron a proper 40dp button and leave the band text as label only.

   **DRIFT-4 outcome:** the split is 48/3/29 -- NOW dropped to exactly the 48dp minimum so the
   transport controls' 48dp hit targets seat without clipping, and the 2dp went to NEXT (27 ->
   29). 29dp is the most a disclosure band can take inside a fixed 80dp bar that must also seat
   a 48dp NOW and the 3dp seam; combined with the nav-bar inset (which carries its `onClick`) it
   clears 48dp on gesture nav and lands a little short on 3-button nav -- the one residual, and
   it is on a disclosure, not an action, target.
2. **No skip-previous in the bar.** Acceptable per 2A (previous lives in the full screen + the
   swipe). Note it explicitly so it is not "fixed" later.
3. **Semantic accent leaves the mini-player progress underline.** [[screen-refinement-prompt]]
   §"Standing decisions" *sanctions* accent on that underline. This plan overrides that, to
   match 2A. Recorded here so the override is deliberate; the design doc must restate it.
4. **The cover at 80dp full-bleed breaks the 16dp left spine** for this component -- the cover
   sits at 0dp, text at 96dp. 2A's own cover is also full-bleed to the screen edges, so the
   precedent is the expanded player, not the library rows. Weigh whether the bar reads as
   "part of Now Playing" (good) or "off the grid" (bad) on a real screenshot.
5. **Swatch reads on a dark cover.** 2A hit this and picked
   `lightVibrant ?: vibrant ?: darkVibrant`; a 3dp seam is far less forgiving than 2A's large
   panel. If the seam vanishes on a dark cover, fall the seam back to `onSurfaceVariant` (not
   the accent).

## What actually shipped

The structure landed as drawn -- measured against `DirectionDF1` / `DirectionDF1Empty` on a
device, every band height, the 80dp cover, the 16dp content inset, the seam position and its
fill fraction matched to within a pixel; the seam fill tracked the media session's own reported
position to under half a pixel. Five departures from this plan, each found by looking at the
build rather than reading it:

1. **Seam contrast is a computed lift, not a fixed fallback.** Risk 5 guessed the failure mode
   was a *dark* cover. It is a *saturated mid-luminance* one: an EVERGLOW cover's swatch measured
   1.11:1 against the track and the playhead read by hue alone, dead in greyscale. `40dadfd`
   adds `seamFillForContrast` -- pure, tested (`relativeLuminance`, `contrastRatio`) -- which
   lifts the swatch toward `onSurface` by the smallest fraction that clears 3:1 (the
   graphical-object threshold), and only then. The neutral end is still `onSurfaceVariant`, never
   the accent. Orange covers (~4:1) and the no-art path (~5.4:1) are untouched.
2. **The NEXT band's tap target reaches through the nav-bar inset.** The visible band is 27dp
   with the ~15dp inset dead below it swallowing near-misses. `40dadfd` gives the inset the
   band's `onClick`, so the two are one contiguous ~42dp strip. This plan originally called that
   "over the 44dp minimum on the test device" -- wrong twice: the minimum is 48dp, not 44, and
   ~42dp does not clear even 44. Corrected under DRIFT-4 (issue #32), which took the split to
   48/3/29; the band + inset now clears 48dp on gesture nav and stays a few dp short on 3-button
   nav, the residual the 80dp bar forces on a disclosure target. The `46/31` and chevron-button
   fallbacks the plan named were still not taken.
3. **The top hairline had to be redrawn over the bands.** The plan never mentioned it though
   both artboards draw it; the rebuild reproduced the old `drawBehind`, and because each band
   now paints its own full-width ground the line was covered and never reached the screen. Only
   the first device capture caught it. `116330d` switches to `drawWithContent { drawContent();
   drawLine(...) }`.
4. **`rememberCoverSwatch` needed no lifting to be reused.** The plan floated that reusing it
   might force a shared-location extraction and thereby answer the detail screens' open
   question. It is already `public` in `NowPlayingSkin.kt` and `MiniPlayer.kt` already imports
   from `ui.player`, so the reuse is a plain import. **The extraction question stays open** --
   this was not the forcing case.
5. **The degraded spec was self-contradictory and the artboard won.** "no swatch -> unfilled
   track only (as 2A's neutral skin does)" -- but 2A's neutral skin sets the seam to `onSurface`.
   Shipped with `onSurfaceVariant` per risk 5, which the measurements vindicate (5.4:1). The
   day-one stacked title/meta and the nav inset taking the bottom band's colour were in the
   artboard but not this plan's prose; implemented per artboard.

`NavGraph.kt` opens the existing `QueueSheet` from a new `showMiniQueue` state, deliberately
separate from `NowPlayingScreenContent`'s own `showQueue` -- the collapsed bar is out of the
tree once the sheet passes half open, so the two disclosures never coexist. New strings
`mini_player_next`, `mini_player_queued` (plural), `cd_mini_open_queue`, uppercase in the
resource. New instrumented `MiniPlayerBarTest`, 31 cases, all dimensional or behavioural since
the bar's colour and geometry never reach the semantics tree.

## Still open

- **Full instrumented suite device-run** (`connectedDebugAndroidTest`) on `main` post-merge --
  only `MiniPlayerBarTest` was run on device, 31/31. The screen-refinement floor of 138 is a
  source count; a full green run was not taken.
- **The extraction question** (divergence 4) -- `rememberCoverSwatch` is now shared by Now
  Playing and the mini player by import; the three `*GroundFallback` composables the playlist
  plan named are still the live candidate.
- **CLAUDE.md** test counts and Current Status still to be updated for this landing.
- **Light theme** undesigned here as everywhere in this effort.

## Verification (the four gates + device)

Per [[screen-refinement-prompt]] §Environment, all four must pass before any commit:

```
.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Then on the Galaxy S22 Ultra, forced to a phone viewport
(`wm size 1080x2400` + `wm density 420`, reset after): screenshot the spike in **playing +
queued**, **paused + queued**, and **day-one (no art, no queue, 0:00)**, and put each beside
`DirectionDF1` / `DirectionDF1Empty`. Watch the device traps -- it locks (black screenshots
under FLAG_SECURE), a paired Bose headset auto-pauses over AVRCP (`svc bluetooth disable`
first), and the screen-off timeout kills the instrumented suite mid-run.

## Spike hygiene

- Own git worktree, branch `spike/mini-player-df1`. Serialise the one device.
- Never `git commit -a` / `git add -A` -- the working tree carries unrelated dirty files
  (`.idea/*`, `.obsidian/*`, `settings.gradle.kts`, `docs/features/android-auto/*`, a staged
  deletion of `Untitled.base`). Commit with explicit pathspecs only.
- `.design/mini-player/` is untracked and wants its own docs commit on `main`, separate from
  code commits.
- Land the worktree if it holds up against the artboards; delete it if it does not.
