---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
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

## Outcome

**Spiked, verified and accepted as a direction** on `spike/album-detail-ih` (`2bb7648`, `54c3597`),
branched from the C spike. Three of the four questions below were answered yes; the fourth was
answered by a decision, recorded under §The coverless ground. The comparison against the
artboards is at <https://claude.ai/code/artifact/e32448c3-aab6-437b-a364-d79ff3bc9e3c>.

**Still not merged.** What the spike proves is that the direction works. What it has not had is a
review pass over the code, or any judgement about whether `AlbumTrackRow`, the seam machinery and
the hard-block vocabulary should be shared with Artist and Playlist detail. That order -- decide the
visual direction for all three, then decide what is worth extracting -- is the point of doing the
three detail screens together, and it is why this stays on a branch.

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

## The coverless ground

Question 4 turned out to be the direction's real weakness, and the drawings hid it completely by
using a full-bleed gradient for the artwork. Built literally, a coverless album gave **596dp --
62% of the screen -- of flat grey with one small disc icon floating in it**, and on a short album
the seam appeared not to travel at all.

> **Correction, 2026-08-27.** That last clause was wrong, and it was an assumption stated as a
> fact rather than something tested. The seam **does** travel on a two-track album, all the way to
> pinned — verified on device by pixel-reading the seam at 596.2dp before the scroll and 213.1dp
> after. `DetailSeamState.onPreScroll` consumes upward drag into the seam before the list sees it,
> and a `LazyColumn` dispatches pre-scroll whether or not it has anything left to scroll. The grey
> can be scrolled away after all.
>
> What is actually wrong is the opposite and is a real defect: **the seam over-travels.** It
> collapses the full 383dp regardless of how little content there is, so a short list ends up
> pinned with most of the panel empty — two tracks leave roughly two-thirds of the screen blank.
> This lives in the shared seam machinery and therefore affects Artist detail too. See
> [[artist-detail-plan]] §What the build exposed.
>
> **Fixed 2026-08-27 on `spike/artist-detail-ih` (`5d2d6cd`), in the extracted shared
> `ui/shared/DetailSeam.kt`.** `DetailSeamState` gained a `canCollapseFurther` gate that both
> detail screens wire to `lazyListState.canScrollForward`: the seam rises only while the list still
> has more to reveal, and stops at whatever point between the two anchors the content actually
> needs — a list that fits at arrival never moves it. The coverless-watermark defect
> ([[artist-detail-plan]] §What the build exposed, defect 2) is fixed in the same commit, which
> also adds `DetailSeamStateTest` (7 cases). Device-verified on an SM-S908B: long list
> 596.2→213.1dp (pins, unchanged), 2-song coverless album 596.2→596.2dp (no move), 5-album artist
> 596.2→437.8dp and holds — a resting point between the anchors that "reads as intentional in the
> hand". An earlier album-only fix on `spike/album-detail-ih` (`1f9e3ed`) was superseded by this
> and dropped; that branch is reset to `54c3597`.

**Decided 2026-08-26: the name becomes the ground.** Set at a scale nothing else in the app reaches,
as a *tonal shift in the field* rather than as a second title -- texture, not a heading -- and
allowed to run off the right edge the way the pivot's labels do. The seam, the panel and the
straddle are all unchanged; only what the ground is made of changes, so there is still one layout
and one behaviour. The field is `surfaceVariant`, the same one the library's own no-art tiles use,
so the two states agree. Drawn as `AlbumIHEmpty.dc.html` on the canvas's Bolder page.

Two consequences worth carrying forward:

- The watermark is **cleared from the semantics tree**. The same string is already in the panel
  header at full contrast, and two nodes would make it ambiguous to TalkBack and to
  `onNodeWithText`.
- The straddling shuffle block is **the only element that has to read against three grounds** --
  arbitrary artwork, the near-black panel, and the `surfaceVariant` field. Each of the first two
  fixes broke the third. `surfaceContainerHigh`, opaque, clears all three.

> The canvas's seeded `syncplayer-detail-screens.html` is gitignored and does **not** yet contain
> the new artboard. Re-seed with the `design` skill's `seed-canvas.mjs` to see it there; the
> `.dc.html` source and the `canvas.json` entry are committed.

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

## What the build exposed that no drawing could

Three defects, all fixed in the spike, one of them also reported upstream.

1. **The tracklist read `1001, 1002, 1003`.** MediaStore's `TRACK` column is disc-encoded --
   `disc * 1000 + track` -- and `MediaStoreScanner.kt:100` stores it raw. Stripped at the display
   site, because in this direction the numeral is the row's graphic element and a wrong one wrecks
   the row. **The scanner still stores the raw value**: that is a data-layer defect wanting its own
   commit and a rescan, and a real multi-disc album wants a disc field and per-disc grouping rather
   than a modulo. Visible in the build as track 09 followed by 01 with no separator.
2. **The straddling block only half-straddled.** See §The coverless ground.
3. **Untagged files left a 44dp hole.** Voice memos and loose downloads carry no track number at
   all, so every title indented against nothing -- the row kept the hole where its graphic element
   should be. The slot is decided for the whole album now, since albums are tagged or untagged
   together.

One instrumented assertion changed: the album name is lowercased now -- the same transform
`CustomTabRow` applies to its labels -- and that reaches semantics.

## Measured, not eyeballed

Read off device screenshots at 3.2px/dp on a 450 x 965dp viewport.

| | intended | measured |
|---|---|---|
| Seam on arrival | 596.0dp | **596.2dp** |
| Seam pinned | 213.0dp | **213.1dp** |
| Album title, left edge | 16.0dp | 16.9dp |
| Meta label, left edge | 16.0dp | 16.6dp |
| Row title, left edge | 74.0dp | 74.7dp |
| Back glyph box, left edge | 16.0dp | **16.0dp** |
| Action block, right inset | 16.0dp | 15.9dp |
| Action block width | 56.0dp | 55.9dp |
| Action block height, arrival | 56.0dp | 55.9dp |
| Action block height, pinned | 40.0dp | **40.0dp** |

Sub-dp overshoots on the type rows are the glyphs' own left side bearings, not layout error -- the
text boxes start on the spine. The corner-block claim in §Standing decisions is therefore
confirmed, and was understated: the glyph box sits *exactly* on the spine, not merely within 2dp.

## One thing the build shows that the drawing got wrong

Pinned, the compact 17sp ExtraLight title reads **quieter than the 11sp uppercase tracked mono meta
label beneath it**. The drawing avoided this by putting the artist inline beside the title rather
than stacking a full meta line under it. Not fixed: it is a legitimate refinement for whoever picks
this up, and it is recorded here so it is not rediscovered from scratch.

## Not in this spike

Three defects found by session 1, none a design question, each wanting its own commit:

1. **Duplicate albums** — (G)I-DLE and Orelsan albums appear twice with disagreeing counts.
   The most important of the three: it makes the library look broken regardless of any restyle.
2. **Queue sheet is not opaque** — Now Playing renders through it and stays fixed while the list
   scrolls underneath.
3. **Empty playlist detail renders nothing** — no message, icon or action.

Also deferred: Artist detail and Playlist detail (one direction each drawn, neither decided), the
Queue sheet, Now Playing and Settings.
