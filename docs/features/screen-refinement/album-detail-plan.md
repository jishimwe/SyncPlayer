---
type: plan
feature: screen-refinement
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/screen-refinement
---

# Album detail — Direction I+H

> The decision session 1 left open. Chosen 2026-08-26 from four live directions (G, H, I, I+H)
> drawn on the [detail-screens canvas](https://claude.ai/code/artifact/7bb08e64-8980-40b6-a37f-ac23ff3454bc);
> sources in `.design/detail-screens/`. See [[session-2-handoff]] for how the four were reached
> and [[screen-refinement-prompt]] for the workflow this follows.

## What was chosen

**I+H** — H's fixed-ground structure carrying I's typography, joined by an accent seam that the
play block straddles. Artboards `AlbumIH1.dc.html` (arrival) and `AlbumIH2.dc.html` (scrolled).

The composition, in one sentence: **the cover is the screen's ground and never moves; an opaque
square panel rides up over it, and the 2dp accent seam where they meet is the line the whole page
hangs off.**

## Why, over the other three

Session 1's handoff was honest that the drawings could not separate them, and named two questions
only a build could answer. **One of the two turned out to be answerable from the code**, and that
is what settled it.

> **Verified, not restated.** The player sheet does not compete with a collapsing header.
> `NavGraph.kt:299-342` confines the sheet's drag to the MiniPlayer strip's own `pointerInput`
> bounds, and the only `NestedScrollConnection` in `app/src/main/java/` is at
> `NowPlayingScreenContent.kt:190` — inside the expanded player's own content. Nothing wires a
> detail screen's scroll to `PlayerSheetState`. A collapsing header on Album detail is therefore
> an ordinary local scroll problem.

That deletes the larger of I+H's two costs. What remains is the title trade — how the album name
travels between its two sizes as the seam moves — which is a feel question and is exactly what
this spike exists to answer.

I+H is also the **lowest-regret** of the four, because it shares its entire component vocabulary
with I: the lowercase title at the pivot's own scale, the mono meta label, the oversized track
numeral, the hard accent action blocks. Only the page composition differs. If the travelling seam
feels cheap in the hand, the parts are stripped back to I rather than thrown away.

- **G — bleed right** is the cheapest and stays available. Its one idea (artwork bleeding off the
  right edge as the pivot's labels do) is not exclusive to it and could be folded into a later pass.
- **H — fixed ground** is I+H with conventional typography. It carries the same scroll cost for
  less of the payoff, and risks reading back toward C.
- **I — type at album scale** is the fallback, not the target: a static page that gives up the
  fixed ground entirely.

## What the spike must answer

1. **Does the title trade feel right in motion?** It is implemented as a continuous scale from the
   pivot's own `displaySmall` (36sp, ExtraLight, lowercase) down to a compact line, driven directly
   by seam travel. Static drawings cannot show this.
2. **Does a band of artwork surviving at every scroll position read as intentional, or as a bug?**
   This is H's central claim and nothing has tested it.
3. **Does the straddling play block hold the two grounds together?** The canvas note is explicit
   that without it the composition "collapses back into H".
4. **How badly is the cover cropped?** The drawings use a full-bleed gradient, which hides the
   question completely. See the deviation below.

## Deviations from the drawing, and why

Both are recorded here rather than silently built, per the workflow's spec rule.

### The ground is the seam's height, not the whole screen

The drawing paints the ground across the full viewport. Doing that literally with real square
artwork on the test device (450 x 965dp) means `ContentScale.Crop` scales the cover to 965dp tall
and shows **only 47% of its width** — a severe centre crop that would mutilate most covers.

The ground is therefore a box of exactly the arrival seam height. Below that line the panel always
covers, so nothing is lost, and the crop falls to ~25% of width. The fixed-ground behaviour is
unchanged: the cover still never moves, and a band of it still survives every scroll position.

### The track numeral is lighter than drawn

The drawing sets the recessive numeral at `#3a3a3d`, which on `#141313` measures **1.65:1** — below
the 3:1 floor for large text, and the track number is information, not decoration. It is built at
`onSurfaceVariant` α0.45 (≈`#646467`, ~3.2:1), still plainly recessive against the `#E5E2E1` title.
If that reads too loud on device, the fix is a different treatment, not a darker grey.

## Proportions

Seam positions are **fractions of viewport height**, not fixed dp. The drawing is 360x760 (2.11)
and the device is 450x965 (2.14) — close enough that a fraction preserves the composition exactly,
where fixed dp would not.

| | drawing | fraction | on device |
|---|---|---|---|
| Arrival seam | 470 / 760 | `0.618` | 596dp |
| Pinned seam | 168 / 760 | `0.221` | 213dp |

The straddling block's top edge is locked **40dp above the seam at every scroll position** — this
falls straight out of the drawing (arrival 430 vs seam 470; scrolled 128 vs seam 168) and means
only its height changes, 56dp → 40dp, so its overhang below the seam shrinks to zero as it pins.
That is why it stops covering the first track row when collapsed.

## Standing decisions this touches

- Accent is `LocalExtendedColorScheme.current.accentColor.color` — used on the seam, the play
  block, and the playing row. Never `brandAccent`.
- Square everywhere: `RectangleShape` for the ground, the panel, the seam, the action blocks and
  the top-bar blocks. The C spike's scrim **discs** go.
- The 16dp spine holds for all type. The top-bar blocks are corner-anchored and bleed to the screen
  edge — their glyphs land within 2dp of the spine's centre line. **Measure this in the compare
  step** rather than trusting it.
- `AlbumTrackRow` stays local to `albumdetail`. `SongItem` has seven callers and this spike must not
  destabilise them; folding it in is a separate decision.

## Build on the C spike, not on main

`spike/album-detail-c` (c8a8e21) is not merging as-is, but its **deletions are common to every
direction**: the glass panel and its two rounded lips, the blurred backdrop, the pill top bar, the
accent-bordered action bar, and the parallax with its content-padding arithmetic. I+H branches from
it and additionally deletes `AlbumDetailTopBar.kt` and `AlbumActionBar.kt`, which C orphaned but
left on disk.

## Not in this spike

Three defects found by session 1, none a design question, each wanting its own commit:

1. **Duplicate albums** — (G)I-DLE and Orelsan albums appear twice with disagreeing counts.
   The most important of the three: it makes the library look broken regardless of any restyle.
2. **Queue sheet is not opaque** — Now Playing renders through it and stays fixed while the list
   scrolls underneath.
3. **Empty playlist detail renders nothing** — no message, icon or action.

Also deferred: Artist detail and Playlist detail (one direction each drawn, neither decided), the
Queue sheet, Now Playing and Settings.
