---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# Now Playing widget -- Direction E, "the stack"

> **Chosen 2026-09-14.** Canvas: `.design/widget/` (`Main.dc.html` = current, `CurrentEmpty`,
> `DirectionA`..`DirectionC` + their `*Empty` day-one artboards, `DirectionD`/`DirectionD2`
> superseded, `DirectionE`/`DirectionE5`/`DirectionEEmpty` = STANDARD and
> `DirectionETall`/`DirectionETallEmpty` = TALL, `canvas.json`,
> `cover.jpg`, `wallpaper.jpg`). Published canvas:
> https://claude.ai/code/artifact/42ee5168-7c2c-4385-8165-afd565c888a0 . Workflow is
> [[screen-refinement-prompt]] and it is not optional. Harmonises with [[mini-player-plan]]
> (Direction DF1), whose home-screen peer this is.

## What this is

The widget is the **last surface in the app still wearing the pre-restyle look**, and it was never
touched by any wave of the library restyle. Four defects, all measured on device on 2026-09-14
against widget id 53 on the S22 Ultra:

- **Gradient `BrandAccent` border and rounded corners.** `widget_background.xml` is a 1dp
  `#FF1D58` gradient border (alpha `0x3D` -> `0xBF` -> `0x3D`, 135 degrees) at 16dp corners over an
  `#E6111113` fill, and `NowPlayingWidgetSections.kt:318` clips the art `cornerRadius(8.dp)`.
  Border, radius and `brandAccent` are the three things the restyle removed everywhere else.
- **The artist is routinely invisible.** `buildSubtitle` joins album + artist and the subtitle is
  `maxLines = 1` in a text column that only gets ~150dp of the 394. Real captures:
  `Man on the Moon: The End of Da...`, `the Billage of perception: chapter...`,
  `Live In Texas (June 7th, 2006) - Ar...`.
- **The responsive size set does not cover the placement.** See the size section below.
- **Album art silently falls back to the placeholder disc** on some tracks (`princesse` / Nekfeu
  showed it while every other track in the same run resolved). Cause not yet established: null
  `artworkUri` or a decode miss.

**[#133] is not part of this work.** It was re-run on 2026-09-14 across a plain skip, the Glance
45s session timeout and a cold launch after `am force-stop`, and did not reproduce; the
`Null RemoteViews on updateAppWidgetIds` line its diagnosis rested on turned out to belong to
**Samsung Music's** widget (id 32) and to be benign for both apps. Closed with the evidence.

## The measurement that set the layout

The first three directions (A, B, C) and the B+C merge (D, D2) all forced a choice between the
cover and the title, because they inherited the current code's **single row** -- art, then text and
transports side by side. That constraint was never real. From `dumpsys appwidget`, same home
screen, same launcher (Nova):

| Widget | `appWidgetSizes` | Layout | Transports |
|---|---|---|---|
| YouTube Music | `[394.0x86.28571, 738.0x34.285713]` | stacked right column | 5 |
| Samsung Music | `[410.0x102.28571, 754.0x50.285713]` | stacked right column | 5 |
| **SyncPlayer** | `[394.0x86.28571, 738.0x34.285713]` | **single row** | 3 |

**YouTube Music is at byte-identical geometry to ours** and fits art, title, artist and five
controls. Both neighbours do it by stacking: one text line over a transport row. The width was
never the constraint.

## The size strategy

**Decided 2026-09-14: narrow the advertised range to the two layouts that are actually drawn.**

The grid, derived from every Nova-hosted widget on the device (`dumpsys appwidget`):

| | 1 row | 2 rows | pitch |
|---|---|---|---|
| Portrait | 86.29dp | 188.57dp | 102.29, 16dp gap |
| Landscape | 34.29dp | 84.57dp | 50.29, 16dp gap |

`maxResizeHeight="200dp"` caps this at two rows; three would be 290.86dp.

The provider currently advertises 180x40 to 530x200 while `SizeMode.Responsive` declares only
`{250x72, 250x140}`, which leaves **two dead zones where no declared size fits**:

- **landscape 1-row, 34.29dp tall** -- less than half the smallest declared height, and too short
  to hold a 44dp tap target at all;
- **any 2-column placement, ~189dp wide** -- under the 250dp *both* entries declare.

The platform falls back to the smallest entry and logs a fit warning, so this degrades rather than
crashes -- but it means two reachable placements have never been designed or looked at.

Rather than draw layouts for strips nobody asked for, the range is narrowed to what exists:

```
minResizeWidth  250dp     maxResizeWidth  530dp
minResizeHeight 80dp      maxResizeHeight 200dp
SizeMode.Responsive({ STANDARD 250x86, TALL 250x188 })
```

**Why this matters beyond tidiness:** Glance composes **once per declared size**, and each
composition runs an art decode -- the exact path A9 (#128) just fixed. Every breakpoint is real
work on every widget update, so the set is kept at two.

*Lead, not a fact:* Samsung Music sits at **410 x 102.29** on this same grid where we get
394 x 86.29 -- exactly one full cell pitch, 16dp more in **both** axes. It appears to have opted
out of the host's default widget padding. The mechanism is unverified; if it holds, there is 16dp
of free height available and the STANDARD anatomy below gets easier, not harder.

## The anatomy -- STANDARD (populated, playing)

At the 4x1 placement, 394 x 86.29dp. `DirectionE.dc.html`.

- **Ground** -- `surfaceContainerHigh` `#2B2A2A`, opaque, `RectangleShape`. No border, no radius,
  no elevation. Separation from the wallpaper is carried by ground colour alone, which is the rule
  the standing decisions actually encode.
- **Art** -- 86dp square, **full-bleed flush to the leading edge**: no padding, no radius,
  `ContentScale.Crop`.
- **Right column** -- 16dp horizontal padding, two rows, 5dp between them:
  - **Row 1, text (~20dp).** A `Row`: title takes the weight and ellipsizes (`onSurface`
    `#E5E2E1`, 15sp, w600); artist has **no weight** (`onSurfaceVariant` `#C7C6CA`, 13sp, 6dp
    start padding). Because the artist is unweighted it **can never be pushed out** -- the title
    absorbs the truncation. The album is dropped.
  - **Row 2, transports (44dp).** Rating star, previous, play/pause, next. Play/pause is the one
    filled block: `accentColor.color` `#FFB2B8` ground, `onAccentColor` `#67001D` glyph, square.
    The rest are bare glyphs in `onSurface`. A fifth slot stays free.
- **Vertical budget** -- 8 + 20 + 5 + 44 + 8 = **85dp inside 86.29**, with the 44dp tap target
  intact.
- **Text width** -- 394 - 86 - 32 = **276dp**, against 150dp today: 84% more.

## The anatomy -- TALL (populated, playing)

At the 4x2 placement, 394 x 188.57dp. `DirectionETall.dc.html`.

The family rule is the same: **the cover hugs the leading edge and the top, sized to the text
block**; what changes is that the transports get their own full-width band instead of sharing a
row with the text.

- **Row 1 (88dp).** Art 88dp square, flush left and top, no padding, no radius. Text column takes
  the rest (394 - 88 - 32 = **274dp**): title at 17sp over **up to two lines**, artist at 13sp
  below it. Two lines are affordable here and are not at STANDARD.
- **Row 2 (the remaining ~100dp).** Transports on one full-width band, 16dp side padding, spread
  across 362dp: rating, previous, play/pause, next, and a fifth slot. Targets grow from 44dp to
  48dp, and the play block to 56dp.
- The empty state collapses the band to a single centred Play block (`DirectionETallEmpty`).

TALL is where the fifth transport slot is comfortable; STANDARD leaves it free.

## The day-one / empty state (`DirectionEEmpty` artboard)

Today `hasContent == false` gates `MediaControls` out entirely, so ~60% of the widget is dead and
**there is no way to start playback from it at all**. The replacement keeps the ground and the
placeholder art, and the transport row becomes a single accent Play block plus the words
"Resume where you left off".

This is the one place the plan adds behaviour rather than restyling it, and it is **gated on C14**
-- see below.

## What changes in code

| File | Change |
|---|---|
| `ui/widget/NowPlayingWidgetSections.kt` | `CompactContent`/`ExpandedContent` replaced by the stacked layout; `ControlButton` goes square; art size 56/80dp -> 86dp |
| `ui/widget/NowPlayingWidget.kt` | `SizeMode.Responsive` set re-cut (below) |
| `ui/widget/NowPlayingWidgetHelpers.kt` | `buildSubtitle` no longer joins album + artist; artist is its own field |
| `ui/widget/WidgetStateKeys.kt` | add a rating key |
| `ui/widget/WidgetActionCallbacks.kt` | add the rating-toggle callback |
| `ui/widget/NowPlayingWidgetUpdater.kt` | carry rating; pre-decode at the new art size; narrow the blanket `catch (e: Exception)` |
| `res/drawable/widget_background.xml` | delete the gradient border; solid `surfaceContainerHigh`, no corners |
| `res/drawable/widget_album_art_clip.xml` | drop the 8dp corners |
| `res/drawable/widget_control_bg.xml`, `widget_play_btn_bg.xml` | oval -> rectangle; play uses the semantic accent, not `#FF1D58` |
| `res/xml/now_playing_widget_info.xml` | reconcile `minHeight` / `minResizeHeight` / `targetCellHeight` with the responsive set |
| `res/values/strings.xml` | `widget_not_playing` -> "Nothing playing", plus the resume line and the rating content descriptions |

### The size set

Superseded by the size strategy above. In short: `resizeMode` range narrowed to 250x80 - 530x200,
`SizeMode.Responsive({250x86, 250x188})`, both dead zones removed by making them unreachable, and
`minHeight` / `minResizeHeight` / `targetCellHeight` reconciled with that set.

Correcting one claim from an earlier draft: `EXPANDED` (250x140) is **not** dead code in general.
It never renders at the 4x1 placement, but a 4x2 placement is 188.57dp and would select it today.
It has simply never been looked at, which is why TALL is drawn here rather than assumed.

## Decisions recorded

1. **Ground is opaque `surfaceContainerHigh`, square, borderless.** Standing decision; removes the
   gradient, the radius and `brandAccent` in one move.
2. **The accent is the semantic `#FFB2B8`, on the play block only.** This is the one place the
   [[screen-refinement-prompt]] amendments genuinely conflict: the mini player (DF1) and Now
   Playing (2A) both stripped accent off player chrome, while the detail screens sanction accent on
   a screen's single primary action. The widget is both kinds of surface; it is being treated as
   the latter. **Recorded explicitly so COMPARE can overturn it** -- it is a colour change, not a
   redraw.
3. **Stacked two-row right column**, from the neighbour measurement above.
4. **The artist is unweighted and the title absorbs truncation**; the album is dropped. This fixes
   the truncation defect outright rather than by shortening the string.
5. **The fifth transport slot is the rating, not shuffle/repeat.** Chosen 2026-09-14: SyncPlayer
   exists to sync ratings and play counts, and a star on the home screen is the one thing neither
   neighbour can offer.
6. **The empty state gets a single Play**, gated on C14.

## Dependencies and blockers

- **[#97] (DEF-4) blocks the rating slot.** `Rating.FAVORITE` is the same enum value as 5 stars and
  `getFavoriteSongs()` is really `getSongsByMinRating(4)`, so a widget star has no unambiguous
  meaning to toggle. Settle #97 before wiring it.
- **C14 blocks the empty-state Play.** `PlaybackService.restoreQueueAndPlay` (`:244`) never reads
  DataStore, so widget-play after a reboot restarts at track 1 position 0. Offering Play on an
  empty widget before that is fixed ships the defect straight into the user's face.
- Neither blocks the relayout.

**Therefore, phased:**

| Phase | Content | Blocked by |
|---|---|---|
| 1 | The relayout and de-branding: ground, art, stacked column, unweighted artist, square controls, semantic accent | nothing |
| 2 | The TALL breakpoint, the narrowed resize range, and a resize check on device | nothing (do it with 1: the two layouts share every token) |
| 3 | The rating slot | #97 |
| 4 | The empty-state Play | C14 |

Phase 1 is the spike. Phases 2-4 land after it, or fold in if their blockers clear first.

## Deliberate divergences / risks to weigh at COMPARE

- **Art grows from 56/80dp to 86dp.** A9 (#128) tuned `WidgetArtCache` and the pre-warm against the
  old sizes and the jank was measured back to the widget-removed baseline. That measurement does
  not transfer -- **re-run it**, per [[daily-driver-roadmap]] A9.
- **Full-bleed art has no inset to hide a bad crop.** `ContentScale.Crop` on a non-square cover
  will now show at the widget's edge.
- **A square accent block among bare glyphs may read heavy** at 44dp in a way the 2x drawing does
  not show. This is exactly the class of thing the drawn-vs-rendered gap catches.
- **The drawing is at 2x.** Every artboard is 788x172 px for legibility; the real surface is
  394x86.29dp. Judge type size on the device, not the canvas.

## COMPARE, pass 1 (2026-09-14, device)

Phases 1-2 built, installed and looked at on the S22 Ultra home screen, beside Samsung Music and
YouTube Music. Three findings, all now fixed:

- **The transports were bunched at the leading edge**, three 44dp buttons wrapping to 148dp inside
  the 276dp column and leaving a third of the widget dead. The spike read Glance's missing
  `horizontalArrangement` as "centre the group"; weighted `Spacer`s give a real edge-to-edge
  spread and are what the artboard draws. Fixed at STANDARD and TALL.
- **The artist read as stranded** at the far right rather than as a column edge. Not a defect in
  Decision 4 (the artist must never truncate, and does not) but a consequence of the row beneath it
  being bunched left; spreading the transports anchors the trailing edge and it now reads as
  deliberate.
- **Decision 2 is OVERTURNED.** The filled accent block was the loudest object on the whole home
  screen: a flat `#FFB2B8` slab among thin white glyphs, at 44dp exactly as drawn. The plan
  recorded this risk verbatim ("a square accent block among bare glyphs may read heavy at 44dp")
  and it is what the rendered surface confirmed. Play/pause is now a bare glyph carrying its
  primacy by size (32dp against 22dp at STANDARD, 40dp against 26dp at TALL), which is what both
  measured neighbours do and what the standing "accent never on player chrome" rule already says
  for the mini player and Now Playing. `WidgetAccent` / `WidgetOnAccent` are gone with it.

Two claims from the plan corrected by the device, both about things assumed rather than measured:

- **The corners were never square.** The launcher clips every widget to a rounded outline whatever
  `widget_background.xml` declares, so removing the 16dp radius changed nothing visible. Decision 1
  is untouched, but its radius half was moot for this surface from the start.
- **The play block was exactly square**: 154x154px measured at 3.5x density = 44.0 x 44.0dp. Its
  problem was weight, not shape.

Still outstanding from the verification list: both states at TALL, the 4x2 resize check, the
landscape dead-zone check, and the A9 jank re-measurement.

## Still open

- Whether the placeholder-disc fallback is a null `artworkUri` or a decode miss (one check).
- Whether Samsung Music's extra 16dp per axis is a padding opt-out we can also take.
- Whether the accent block survives COMPARE (decision 2).

## Verification (the four gates + device)

```
.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

All four before any commit. Unit floor is **433** and may not drop. Then, on device:

- COMPARE the built widget against `DirectionE.dc.html`, on the home screen, at the real placement.
- Both states: playing and nothing-playing.
- Resize to 4x2 and confirm TALL selects; resize back and confirm STANDARD does.
- Rotate, and confirm the narrowed `minResizeHeight` keeps landscape out of the old dead zone.
- Re-measure track-change jank per A9, because the art size changed.
- `svc bluetooth disable` first (the paired Bose auto-pauses over AVRCP), and remember
  `cmd media_session dispatch` targets whichever app owns the active session -- usually Samsung
  Music, not SyncPlayer.

## Spike hygiene

Own worktree, one screen, per [[screen-refinement-prompt]]. A fresh worktree cannot build until
`local.properties` and `google-services.json` are copied in. Never run `gradlew --stop` while
another agent is building. Commit with an explicit pathspec -- the tree carries unrelated dirty
files that must never be committed.

[#97]: https://github.com/jishimwe/SyncPlayer/issues/97
[#128]: https://github.com/jishimwe/SyncPlayer/issues/128
[#133]: https://github.com/jishimwe/SyncPlayer/issues/133
