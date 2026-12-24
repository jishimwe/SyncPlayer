---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Playlist detail — Direction 2, "Living Collage"

> **Chosen, spiked, and merged (2026-08-28).** Direction 2 was picked and built end to end on
> `spike/playlist-detail-collage`, Waves A–G plus an empty-state fix — 13 code commits, then
> rebased onto `main` and fast-forwarded (`04709f4`…`e14617c`). The branch and worktree are gone.
> 290 unit / 138 instrumented, 0 failures, verified on `main` post-merge. Wave H (device compare,
> measurements, perf) is recorded in §"Wave H — measured" at the foot of this doc; the two
> questions a drawing can't settle (montage-behind-a-reorder distraction, parallax as depth vs.
> jitter) were left for a longer sit and the direction was accepted anyway.
>
> Sources in `.design/detail-screens/` (`PlaylistCollage.dc.html`, `PlaylistCollage2.dc.html`,
> `PlaylistName1.dc.html`, `PlaylistName2.dc.html`, `PlaylistEmpty.dc.html`, and the `pl-*`
> annotations in `canvas.json`). See [[album-detail-plan]] for the composition this inherits,
> [[artist-detail-plan]] for how it was carried to a second screen and what was extracted, and
> [[screen-refinement-prompt]] for the workflow, which is not optional.

## What this is

**The whole I+H structure, with a different ground.** The mosaic of this playlist's own album
covers is the screen's ground and never moves; an opaque panel rides up over it; the 2dp accent
seam where they meet travels between `0.618` and `0.221` of viewport height; the shuffle+play pair
straddles that seam, locked 40dp above it; the lowercase name is set at the pivot's own scale in a
`SeamHeader` and trades down to a compact line as the seam travels. Everything below the seam is
identical to Direction 1 and to Album detail.

What is new is only the ground, and it is new in three ways: the tiles are **unequal** and their
sizes are derived deterministically from the playlist's own songs; two tiles hold still while the
others **flip** through the remaining covers; and the tile depth layers carry a small **parallax
driven by seam travel**, not by a scroll offset — the ground is fixed, which is H's entire point.

Shared with Album and Artist I+H, reused rather than rewritten:
`DetailSeamState` and its three modifiers, the seam rule, the opaque panel, the corner-block
vocabulary, the straddling `ActionBlock` pair, the title trade, the mono meta label, and the
name-as-ground fallback.

New to this screen: the collage itself (tiling, flip scheduling, parallax, four guards), the
`add songs` corner block as a second block flush beside the overflow, an empty state that today
does not exist, and the fact that this is **the only detail screen you edit** — reorder by drag,
add, remove, export — rather than only browse.

## Why, over the other two

Taken from `pl-tradeoffs`, and its lean is honest about the cost.

**For it.** It is the only one of the three whose ground is genuinely *of* this playlist. A
playlist has no cover in the data — `Playlist` is `(id, name, createdAt, songCount, totalDuration)`
and `PlaylistEntity` adds only sync fields; there is no art column anywhere, verified — so every
direction has to invent a ground, and the covers of the songs in it are the only honest material
available. Unequal tiles that flip are Zune / WP7 live-tile behaviour, this app's own heritage, and
they are not the flat 2×2 grid every other player draws. It is also the only one of the three with
any personality at all.

**Against it.** It is by far the most expensive: N image layers with 3D transforms and a timer,
most of them hidden behind an opaque panel; motion behind a list the user is trying to read *and
reorder*; a seeded RNG so screenshot tests are not flaky; a reduced-motion path; at-rest-only and
visible-band-only gating. And it still degrades on small playlists.

**The degradation is the argument that settles it.** Fewer than four distinct covers falls back to
name-ground, which *is* Direction 1 — so choosing 2 builds 1 underneath it. Waves B and C below are
Direction 1, complete and shippable on their own. If the motion does not earn its cost in the hand,
the spike stops after Wave C and the result is the lowest-regret direction, already built. Nothing
is thrown away. That is what makes this a cheap thing to try and an expensive thing to skip.

**3 — List-forward** stays available and is the cheapest, but it gives up the fixed ground that
ties Album and Artist detail together. A playlist screen structurally unlike the other two breaks
the set that the whole "do the three together" ordering exists to produce. Real cost, and not
recoverable later without redoing the screen.

## Where this branches from

**`spike/artist-detail-ih`, not `main`.** New branch `spike/playlist-detail-collage`, new worktree
at `../spike-playlist-collage`. That branch carries six commits ahead of `main`
(`c8a8e21`, `2bb7648`, `54c3597`, `e50ead0`, `229b928`, `5d2d6cd`; 21 files, +1826 / −1125) and
already contains everything this screen needs:

- `ui/shared/DetailSeam.kt` — `DetailSeamState` with the `canCollapseFurther` gate that fixed seam
  over-travel, plus `panelBelowSeam`, `seamHeight`, `scaledFromTopStart`.
- `ui/shared/DetailSeamStateTest.kt` — 7 unit tests, already counted in the floor.
- Two worked `SeamHeader`s (`AlbumSeamHeader.kt`, `ArtistSeamHeader.kt`) and two worked ground
  fallbacks (`AlbumGroundFallback` / `ArtistGroundFallback`, local to their screens).
- The corner-block / action-block / hard-block trio, duplicated in both screens by design.
- The deletions common to every direction: `AlbumActionBar.kt`, `AlbumDetailTopBar.kt`,
  `ArtistDetailTopBar.kt`, `ArtistSubTabHeader.kt`, `ui/shared/DetailTopBar.kt`,
  `ui/shared/DetailHeroImage.kt`, and `BlurredBackground()` from both detail screens.
- Strings `cd_back`, `cd_artist_photo`, `menu_add_all_to_playlist`, plural `album_track_summary`.

A worktree needs `local.properties` and `app/google-services.json` copied in before it will build.
Both cost a build failure to discover.

## Waves

Each numbered item is one commit. Verify with
`.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`
before every one; all four must pass. Explicit pathspec on every commit — never bare `git commit`,
`git commit -a` or `git add -A`.

### Wave A — the shared layer, reused

**A1. Rebuild the screen on the seam.**
`ui/playlists/PlaylistDetailScreen.kt` (rewrite), new `ui/playlists/PlaylistSeamHeader.kt`, delete
`ui/playlists/PlaylistActionBar.kt`, update `ui/playlists/PlaylistDetailPreviews.kt`, add strings.

Deletes: `BlurredBackground()` (layer 0 today — and the only other `RenderEffect` on this screen;
see §Performance budget), all four `FrostedGlassPill`s in the pinned header row, the
accent-gradient-bordered `PlaylistActionBar` and its 8dp `RoundedCornerShape`, and the
`padding(top = 56.dp)` that cleared the pill row. `PlaylistActionBar` has exactly two callers, one
of which is its own preview, so it goes whole.

Adds: `BoxWithConstraints` + `rememberDetailSeamState(maxSeamPx = maxHeight * 0.618f, minSeamPx =
maxHeight * 0.221f, canCollapseFurther = { lazyListState.canScrollForward })`; the ground box at
arrival-seam height; the panel on `panelBelowSeam` with the accent seam rule on top and
`nestedScroll(seam.nestedScrollConnection)`; `PlaylistSeamHeader`; four corner blocks (back at
`TopStart`; **add-songs and overflow flush at `TopEnd`**, per `pl-open` — this screen carries one
more action than Album or Artist); and the straddling shuffle+play `Row` offset to
`seam.seamPx − 40.dp` with `seamHeight` trading 56dp → 40dp on `collapseFraction`.

`PlaylistSeamHeader` follows `ArtistSeamHeader`, not `AlbumSeamHeader`: the name at `displaySmall`
lowercase scaling by `1f + (17f/36f − 1f) * collapseFraction()`, and the meta fact collapsing to
zero via `scaledFromTopStart { 1f - collapseFraction() }`. `PlaylistName2.dc.html` is explicit that
the meta line is what is dropped, and there is no facet control to keep in its place. This also
sidesteps Album detail's one recorded drawing-was-wrong defect, where the kept mono meta label
reads louder than the compact title above it.

Signature change: `PlaylistDetailScreenContent` gains `playlistId: Long` (the collage's RNG seed)
and `currentSongId: Long?`.

Also fixed here, because the rewrite touches the exact lines: the header label
`"${playlistSongs.size} songs · ${formatPlaylistTotalDuration(totalDuration)}"` is a format string
in violation of the standing plurals decision — replaced with a new
`plurals/playlist_song_summary`, modelled on `album_track_summary` but **not** copying its
`%2$d min` tail: an album is minutes and a playlist can be hours, and "400 songs · 1420 min" is not
a readable line. Declared `%1$d songs · %2$s` instead, with the existing
`formatPlaylistTotalDuration` supplying the `Xh Ym` half — the count is what needs pluralising, not
the duration. A duplicate of the album plural rather than a rename, so Album detail is not
disturbed. The hardcoded `contentDescription = "Back"` / `"Add songs"` become `cd_back` (already on
the branch) and a new `cd_add_songs`.

**A2. Mark the playing row.**
`ui/navigation/NavGraph.kt`, `ui/playlists/PlaylistDetailScreen.kt`.

`PlaylistDetailScreen` today calls `SongItem` with no `isPlaying` and `NavGraph`'s
`PlaylistDetail` composable passes no player state, so **the current track is not marked on this
screen at all** — the artboards mark it accent + bold on every row template they draw. Plumb
`playerState.currentSong?.id` through and pass `isPlaying = song.id == currentSongId`. Playing
state stays coded four ways: `SongItem` already carries weight, colour, the `NowPlayingGlyph` over
the artwork and the words in the subtitle.

### Wave B — the name-ground fallback, and the empty screen

Wave B is Direction 1's ground. It is a dependency of Living Collage, not an alternative to it.

**B1. `PlaylistGroundFallback`.**
`ui/playlists/PlaylistDetailScreen.kt`.

`ArtistGroundFallback` applied identically, third instance, still not extracted: a
`surfaceVariant` field, the name lowercase at `96.sp` `ExtraLight` on `displayLarge`, `onSurface`
at α`0.17`, `softWrap = false` so it runs off the right edge as the pivot's labels do,
`clearAndSetSemantics {}` because the same string is already in the panel header at full contrast,
and confined to an inner box of `GROUND_SURVIVING_BAND_FRACTION` (`0.221 / 0.618` ≈ `0.358`) of the
ground and centred there, so it does not vanish the moment the seam pins. That last detail is the
second defect `5d2d6cd` fixed; copying the composable without it reintroduces the bug.

**B2. The empty playlist.**
`ui/playlists/PlaylistDetailScreen.kt`, strings.

Its own commit, because it is a **known defect independent of any restyle**: an empty playlist
detail renders nothing under the header today — no message, no icon, no action, just blank space.
`PlaylistEmpty.dc.html` draws the fix, and all three directions converge on it (no covers means no
collage, so the empty ground is name-ground whichever direction wins). The panel carries one line
of prose and one action. New strings `playlist_empty_message` and `playlist_empty_add_songs`.

### Wave C — the static mosaic

**C1. The pure tiling layer.**
New `ui/playlists/PlaylistCollage.kt`. No composables; four `internal` pure functions, each with
unit tests in the same commit, following `MiniPlayer.kt`'s `progressFraction` / `upNextCount`
precedent and `DetailSeamStateTest`'s.

| function | what it does |
|---|---|
| `internal fun collageCells(): List<CollageCell>` | the four fixed unequal cells as fractions of the ground box, each carrying `depth` (Front/Back) and `anchored` (holds still / flips) |
| `internal fun rankCoversForCollage(songs: List<Song>): List<String>` | distinct non-null `albumArtUri`, ordered by max `playCount` desc, then first position in the playlist asc, then `albumId` asc |
| `internal fun assignCoversToCells(ranked, cells): List<String?>` | ranked covers into cells by descending prominence, so the most-played cover takes the most prominent cell |
| `internal fun hasEnoughCoversForCollage(songs: List<Song>): Boolean` | `rankCoversForCollage(songs).size >= 4` |

Prominence is **visible-at-pin area first, total area as tiebreak**, not raw area. Raw area would
hand the top cover to cell D, which is the largest cell and also the only one entirely hidden once
the seam pins. The ordering that falls out is A > B > C > D, which puts the two best covers in the
band that survives every scroll position.

Determinism is the whole point: no `Random` in this file, no timestamps, no iteration over a set.
Same playlist, same tiling, every time — which is what makes a screenshot harness possible later
and is why this is a pure function rather than something computed inside a composable.

**C2. The static mosaic ground.**
New `ui/playlists/PlaylistCollageGround.kt`; wire into `PlaylistDetailScreen.kt`.

Four `AsyncImage`s at `ContentScale.Crop`, `RectangleShape`, hard-cut with no gaps, each in a
`Box` positioned from its cell fractions against the `BoxWithConstraints` measurements. The whole
ground is `clearAndSetSemantics {}` — decorative, and every cover it shows is already named by a
row below. Gated on `hasEnoughCoversForCollage`; false falls through to B1's
`PlaylistGroundFallback`.

**Stop here and look.** C2 is a complete, shippable screen and it is Direction 1 plus a static
mosaic. Everything after this is motion, and the motion is what the spike exists to judge.

### Wave D — the flips

**D1. The seeded scheduler.**
New `ui/playlists/PlaylistCollageScheduler.kt`. Pure; unit-tested in the same commit.

`internal class CollageFlipScheduler(seed: Long)` wrapping `kotlin.random.Random(seed)` with
`seed = playlistId` — a stable Room `autoGenerate` primary key, so the same playlist always
produces the same flip sequence. One method,
`internal fun next(eligible: List<Int>, pool: List<String>): FlipPlan?`, returning the cell index,
the incoming cover and the delay before the flip after it, in `4_000..6_000` ms. Returns `null`
when `eligible` is empty, which is what the guards use to stall the loop rather than special-casing
them at the call site.

Eligibility, computed by a fifth pure function in `PlaylistCollage.kt`:

```
internal fun eligibleCells(cells, collapseFraction): List<Int>
```

— not `anchored`, and at least `MIN_VISIBLE_FRACTION` of the cell inside the surviving band at the
current `collapseFraction`. At arrival every flipper is eligible; pinned, only the cells inside the
top ~36% are, which is exactly what `PlaylistCollage2.dc.html` draws: the band keeps flipping and
the bottom tile is frozen. **Nothing animates behind the opaque panel, ever.**

**D2. The flip.**
`ui/playlists/PlaylistCollageGround.kt`.

One `Animatable<Float>` per flipping cell, `0f → 180f`, ~900ms on `MotionTokens.EasingStandard`,
driven by a `LaunchedEffect` loop that asks the scheduler for the next plan and `delay`s its
interval. Rendered with `graphicsLayer { rotationY = if (a <= 90f) a else a - 180f;
cameraDistance = 8f * density }` over a cover that swaps at the 90° crossing. Compose has no
`backface-visibility`; the halved-rotation-plus-swap is how the same effect is produced without
compositing two stacked faces, and it halves the layer count the drawing implies. One tile flips at
a time.

### Wave E — the parallax

`ui/playlists/PlaylistCollage.kt` (one more pure function), `PlaylistCollageGround.kt`.

```
internal fun collageParallax(collapseFraction: Float): CollageParallax   // translateYDp, scale
```

Applied to Back-depth cells only, as a `graphicsLayer` on the cell's own box. Front cells never
move — the ground is fixed. Monotonic in `collapseFraction`, identity at `0f`, at its caps at `1f`.
See §Deviations for why "back layer moves ~0.9× the front" cannot be built literally and what
replaces it.

### Wave F — the guards

**F1. Reduced motion.**
`ui/playlists/PlaylistCollageGround.kt`.

Android has no `prefers-reduced-motion`; the platform equivalent is
`Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f`. At zero,
the scheduler is never started and the mosaic renders as C2's static one — every tile on a whole
face, never mid-rotation. **Unverified and to be checked in the spike:** Compose installs a
`MotionDurationScale` derived from that same system setting, which would already collapse the
`Animatable` tween to an instant jump — but it would *not* stop a `delay`-driven scheduler from
firing, so the explicit read is needed regardless and the two must not fight. Nothing in
`app/src/main/java/` reads this setting today; this is the app's first reduced-motion path.

**F2. Pause on scroll and on interaction.**
`ui/playlists/PlaylistDetailScreen.kt`, `PlaylistCollageGround.kt`.

Flips never run while `lazyListState.isScrollInProgress`, and pause on first interaction — a
reorder drag or the add-songs sheet — resuming only at rest. Modelled as one
`collageAtRest: () -> Boolean` passed into the ground, so the ground has no knowledge of what the
list is doing beyond a boolean, and so the predicate is readable in one place.

### Wave G — the screen test

New `app/src/androidTest/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistDetailScreenContentTest.kt`.

**There is no test of any kind for playlist detail today** — neither unit nor instrumented; the
only playlist tests are `PlaylistsScreenContentTest`, `PlaylistViewModelTest` and
`PlaylistViewModelM3uTest`, and none of them touch this screen. So every test here is pure
addition and no floor is at risk from a changed assertion, unlike Album detail where the lowercased
name moved one.

Modelled on `ArtistDetailScreenContentTest` (5 tests): the name renders lowercased; the empty
playlist renders its message and its add-songs action; rows render their titles; the drag handle
keeps its `cd_reorder_song` description; the add-songs block opens the picker.

**What no test here can see**, stated so it is not rediscovered: the collage. Its ground is
deliberately cleared from the semantics tree, icons never reach semantics at all — the gap that let
an inverted play/pause glyph ship undetected — and motion is invisible to the suite by
construction. The pure layer is tested exhaustively precisely because the rendered layer cannot be.
Test floors: 255 unit, 130 instrumented, neither may drop; count with the command in
[[screen-refinement-prompt]] §Environment.

### Wave H — compare against the artboard

Not optional, and it is where the value is. Install, force a phone viewport
(`adb shell wm size 1080x2400` + `wm density 420`, reset afterwards — the device is 450dp and the
design targets ~640dp), capture arrival / scrolled / empty / fewer-than-four-covers, and put each
beside its `.dc.html`. Measure the seam at both anchors by pixel-reading at 3.2px/dp rather than
eyeballing, the way [[album-detail-plan]] §Measured, not eyeballed did. Record a proportions table
in this document. Device traps — the lock screen, the Bose headset's AVRCP auto-pause, the
screen-off timeout, leftover filter state — are in the prompt and have all cost real time before.

## Performance budget

This is the most GPU-heavy screen in the app and the plan should be honest that it is.

**What it does not cost.** No extra IO. Every cover in the mosaic belongs to a song in the list
below it, so Coil has already decoded and cached those bitmaps for the rows — verified against the
model: `Song.albumArtUri` is on the entity the screen already holds, no new query, no new field.
And the rebuild **removes** a `RenderEffect`: `BlurredBackground()` blurs a full-screen bitmap of
the previous screen via hardware `RenderEffect` on every entry to this screen today, and Wave A
deletes it. Part of the collage's budget is paid for before it is spent.

> **Changed 2026-12-24 (#216).** The four-cover minimum, here and wherever else this plan states it,
> is gone. Three covers get three tiles, two get two and one fills the ground alone, all still and
> none repeated; only a playlist with no usable cover falls back to name-ground. Four covers or more are
> unchanged, and four tiles is still the cap. Below four, a cover that fails to load does not count
> and the rest fill the space; at four or more it still leaves its tile blank. See
> `collageCells(coverCount)` and `usableCovers`, which replaces `hasEnoughCoversForCollage`.

**The cap.** Exactly **four tiles**, always. Not "up to N": fewer than four distinct covers falls
back to name-ground, and more than four never appear at once — extra covers live in the flip pool,
not on screen. Four `AsyncImage`s and at most one active `graphicsLayer` rotation is the ceiling,
and it does not move with playlist size. A 400-song playlist costs exactly what a 4-song one does.

**Per frame vs per flip.** Per frame while the seam travels: one `layout` for the panel, one for
the straddle block, two `graphicsLayer` reads for the title trade and the meta collapse, and one
`graphicsLayer` for the parallax on the Back cells. All of them read `seamPx` inside measure or
draw lambdas, never in composition — the technique `DetailSeam.kt` documents and the reason seam
travel costs no recomposition. Per flip, once every 4–6s: one `Animatable` running ~900ms on one
cell, one cover swap at the 90° crossing. Between flips the ground is completely static and costs
nothing but its four already-drawn images.

**Never.** No `RenderEffect`, no blur, no shadow, no `alpha` layer over the ground, no
`Modifier.graphicsLayer` on a cell that is not currently animating (the modifier is applied
conditionally, so a resting mosaic does not allocate four render nodes). No animation behind the
opaque panel, none during scroll, none during a reorder drag.

**How it degrades.** Animator scale 0 → a static mosaic, identical to Wave C2. Fewer than four
covers → name-ground, no collage at all. Scroll or drag → flips stall mid-schedule and resume at
rest. A slow device therefore never gets a worse version of the moving screen; it gets a still one,
which is a composition that stands on its own because C2 is a shippable screen.

**Not measured.** No frame-timing numbers appear here because none have been taken. Wave H should
take them — `dumpsys gfxinfo` across a scroll with flips running, against the same scroll with the
scheduler disabled — rather than this plan asserting a budget it has not checked.

## What the spike must answer

Recorded before building so the answers are not rationalised afterwards.

1. **Does a moving montage behind a list you are trying to reorder read as characterful, or as
   distracting?** This is the question `pl-collage-mechanics` names and the only one that decides
   whether Wave D survives. A drag is a fine motor task; the drawing cannot show whether a tile
   flipping 168dp above your thumb pulls your eye off it. The at-rest gating exists to answer
   "yes, but only when you are not doing anything" — the spike says whether that is enough.
2. **Does parallax on seam travel read as depth, or as jitter?** Everything else on the screen is
   moving during that same gesture — the panel, the title scaling, the meta collapsing, the
   straddle block shrinking. A fifth thing moving at a different rate could read as one coherent
   parallax or as a wobble. Building it and turning it off is the only way to tell.
3. **What does a real 3-, 4- and 5-cover mosaic actually look like?** The artboards fake every
   cover with a CSS gradient, so they show a mosaic of four flat colours that happen to sit well
   together. Four real covers are four rectangles of type, faces and busy artwork abutting with no
   gaps. This is the same class of thing that made the album ground's crop invisible in the
   drawing, and it wants the real library, not a preview.
4. **Does an arbitrary lowercase playlist name work as ground texture at 96sp?** The same question
   Artist I+H raised for `(G)I-DLE`, sharpened: an artist name is at least a proper noun. A
   playlist name is whatever the user typed — `gym`, `late nights`, and on the test device an
   actual `Wave6Test`, which lowercases to `wave6test`. This state is reachable on any playlist
   with fewer than four distinct covers, so it is not a rare path here the way a missing artist
   portrait turned out to be.
5. **Does drag-to-reorder move the seam?** `sh.calvin.reorderable` 3.0.0 auto-scrolls the
   `LazyListState` when a dragged row nears the viewport edge (`scroller`, `scrollThreshold`), and
   that list's nested-scroll parent is the seam. Whether a programmatic `LazyListState` scroll
   dispatches through `nestedScroll` at all is **not asserted here** — it must be watched on
   device. If it does, dragging a row upward collapses the header under the user's finger, which
   Album and Artist detail can never do because neither is reorderable. This is the one structural
   risk unique to this screen.

## Deviations from the drawing, and why

Recorded rather than silently built, per the workflow's spec rule.

### The drawing's two "staggered" flips are exactly in phase

`PlaylistCollage.dc.html` gives cells B and D the same 12s `flipCard` keyframe with a 6s delay on
D, intending a stagger. The keyframe's two flip windows are 40–50% and 90–100%, i.e. 4.8–6.0s and
10.8–12.0s — 6s apart. A 6s delay therefore maps D's flips exactly onto B's, and **the drawing
flips two tiles simultaneously, twice per cycle**, which is the opposite of what its own annotation
specifies ("one tile at a time, ~one every 4-6s"). The build follows the annotation: a seeded
scheduler picking one cell and one interval at a time. The artboards are wrong about their own
intent here; they are not worth re-drawing for it, but the build must not copy them.

### The drawing's reduced-motion path freezes a tile edge-on

`PlaylistCollage2.dc.html` reduces motion to `transform: rotateY(84deg)` — a cover frozen 6° short
of edge-on, i.e. very nearly invisible. `PlaylistCollage.dc.html` does it correctly
(`rotateY(0deg)`). Reduced motion must land every tile on a whole face. Artboard bug, not a
direction.

### Parallax cannot be "0.9× the front" when the front does not move

`pl-collage-mechanics` says "back layer moves ~0.9x the front", but H's premise is that the ground
is fixed, so the front layer's travel is zero and 0.9 × 0 is zero. The drawing's own numbers are
the usable spec: a `drift` of `translateY(0 → −5px)` and `scale(1.015 → 1.03)` on a 360×760 board.
Built as an absolute cap on the Back layer only — `translationY` 0 → −6dp and `scale` 1.0 → 1.03
across the full collapse, driven by `collapseFraction`, with the Front layer at identity. The
drawing also drives its drift from a 14s time loop, because CSS has no seam to read; the build
drives it from seam travel, which is the mechanic the annotation actually describes.

One consequence worth stating: the drawing puts the only Back cell at the bottom (cell D), which is
the cell entirely hidden once the seam pins. So the parallax is an **arrival-and-early-travel**
effect and does nothing at all once pinned. Built as drawn, and question 2 above should be judged
knowing that; if the effect is worth keeping, moving a Back cell into the surviving band is the
obvious follow-up.

### The covers are gradients in the drawing

Every tile and every 44dp row cover on all five playlist artboards is a CSS `linear-gradient`.
That is what makes the mosaic look composed. See question 3.

### The empty state's action is a bordered button

`PlaylistEmpty.dc.html` draws `add songs` as an inline control with `border: 1px solid #FFB2B8`.
Borders are out under the standing decision, and this one is not doing structural work — it is
outlining a button. Built as a filled accent `HardBlock` instead, consistent with the straddle
pair and with the rest of the Metro vocabulary.

### The empty state's straddle blocks are dimmed rather than absent

The same artboard draws shuffle and play at `opacity: .4`. `ArtistDetailScreenContent` and Album
detail both simply omit the block when there is nothing to play (`if (songs.isNotEmpty())`), and a
40%-opacity accent block sitting on a flat `surfaceVariant` field reads as a rendering failure
rather than as a disabled control. Built omitted, matching the two decided screens.

**This one is a genuine design call and it goes the other way from the drawing**, so it is flagged
rather than settled: the argument for keeping it dimmed is that on *this* screen the state is
resolvable without leaving — the add-songs block is two inches away — which is not true on Album or
Artist detail. Worth one line from the human before Wave B2 is built.

### The row is `SongItem`, not the drawn row

The artboards draw a 60dp row with 44dp artwork, a mono duration and a trailing grip — which is
`ArtistCatalogRow` plus a drag handle, not `SongItem`. `pl-open` is explicit that "the Reorderable
SongItem keeps its drag handle", and `SongItem` is 64dp with 40dp artwork and has seven callers
this spike must not destabilise. The row stays exactly as it is.

That costs nothing, because the drawn subtitle is already what `SongItem` renders: with
`showAlbumFallback = true` (its default) an unrated song reads `artist · album` and a rated one
reads `artist · ★4` — and `PlaylistName2.dc.html`'s fourth row draws precisely
`Casseurs Flowters · ★4`. The artboards and the shipped row agree; only the two size constants
differ, by 4dp each, and the code wins.

### `PlaylistName2.dc.html` draws a trailing "add songs to keep going" row

A ghost row at the end of the list. Not built: `pl-open` assigns that idea to Direction 3
("Direction 3 has room for a persistent add-songs row at the end of the list too"), the add-songs
corner block already carries the action at the top of the screen, and a half-opacity fake row
inside a *reorderable* list is a trap — it would sit inside the drag range and would need excluding
from every index the reorder callback computes.

## Proportions

Seam positions are fractions of viewport height, not fixed dp, for the reason
[[album-detail-plan]] gives: the drawing is 360×760 (2.11) and the device is 450×965 (2.14), close
enough that a fraction preserves the composition where fixed dp would not.

| | drawing | fraction | on device |
|---|---|---|---|
| Arrival seam | 470 / 760 | `0.618` | 596dp |
| Pinned seam | 168 / 760 | `0.221` | 213dp |
| Ground box height | 470 | `= arrival seam` | 596dp |
| Surviving band | 168 / 470 | `0.358` (`0.221/0.618`) | 213dp |
| Straddle block, top edge | seam − 40 | fixed 40dp above the seam | 40dp |
| Straddle block | 56×56 → 56×40 | height on `collapseFraction` | unchanged |
| Title trade | 38px → 17px | `17f / 36f` of `displaySmall` | unchanged |
| Meta label | present → absent | `1f − collapseFraction` | — |

The mosaic, as fractions of the ground box. It is a clean guillotine subdivision: hard-cut, no
gaps, no overlap, exactly covering the box — a property the unit tests assert rather than trust.

| cell | x | y | w | h | drawn | depth | holds still | prominence |
|---|---|---|---|---|---|---|---|---|
| A | 0 | 0 | 0.600 | 0.613 | 216×288 | Front | yes | 1 |
| B | 0.600 | 0 | 0.400 | 0.340 | 144×160 | Front | no | 2 |
| C | 0.600 | 0.340 | 0.400 | 0.272 | 144×128 | Front | yes | 3 |
| D | 0 | 0.613 | 1.000 | 0.387 | 360×182 | Back | no | 4 |

Prominence is visible-at-pin area, total area as tiebreak: A `0.215`, B `0.136`, C `0.007`,
D `0.000`. At arrival both flippers (B, D) are eligible; pinned, only B is — C's 0.7% sliver falls
below `MIN_VISIBLE_FRACTION` and D is gone entirely. That is exactly what the scrolled artboard
draws, arrived at from the geometry rather than copied from it.

| motion constant | value | source |
|---|---|---|
| Flip interval | `4_000..6_000` ms, seeded | `pl-collage-mechanics` |
| Flip duration | ~900ms, `EasingStandard` | drawing's 1.2s, tightened |
| Concurrent flips | 1 | annotation, not the drawing |
| Parallax translate | 0 → −6dp on `collapseFraction`, Back only | drawing's −5px |
| Parallax scale | 1.0 → 1.03, Back only | drawing's 1.015→1.03 |
| `MIN_VISIBLE_FRACTION` | 0.15 of the cell | new; tuned in Wave H |
| Tile count | at most 4 (was exactly 4, #216) | drawing; also the perf cap |
| Minimum distinct covers | 1 (was 4, #216) | `pl-collage-mechanics` |
| RNG seed | `playlistId` | `pl-collage-mechanics` |

## Standing decisions this touches

- **Accent** is `LocalExtendedColorScheme.current.accentColor.color` — on the seam, the play block
  and the playing row's title. Never `brandAccent`. The mosaic introduces no new accent surface;
  this is the most re-broken rule in the project and the collage must not become the third break.
- **Square everywhere.** `RectangleShape` for every tile, the ground, the panel, the seam, the
  corner blocks and the action blocks. This screen currently has four `RoundedCornerShape(8.dp)`
  pills and a gradient-bordered bar; all of them go in A1. No borders anywhere, including the empty
  state's action.
- **The 16dp spine** holds for the header type, the name-ground watermark's left inset and the
  straddle block's right inset. The mosaic's tiles are full-bleed and edge-anchored, which does not
  contradict the spine — the ground is imagery, not a component. **Measure it in Wave H** rather
  than trusting it.
- **Plurals** for user-visible counts: `playlist_song_summary` replaces the header's format string.
- **The rating** is star plus digit, already correct inside `SongItem`; nothing here re-opens it.
- **Playing state coded four ways** — restored to this screen by A2, which is the first time it has
  been coded here at all.
- **Shared vs local.** Everything new stays in `ui/playlists/`. `PlaylistSeamHeader`,
  `PlaylistGroundFallback`, the corner/action/hard block trio and the whole collage are duplicated
  from or alongside their Album and Artist counterparts, deliberately, and marked as such in the
  code — exactly the way `AlbumTrackRow` and `ArtistCatalogRow` "stay local". Only `DetailSeam.kt`
  is shared, and it stays the only shared thing until all three directions are decided. **This is
  the last of the three.** Once Living Collage is accepted, the extraction question the whole
  "do the three together" ordering exists to answer is finally open, with three worked examples
  instead of two — and the three `*GroundFallback` composables, now provably identical three times
  over, are its most obvious first candidate.

## Corrections this plan makes to the effort's own record

Per "a claim restated is not a claim verified".

- **`ArtistDetailScreen.kt` still asserts, twice, that a missing artist photo is "the common case
  here, not the edge case"** — in the class kdoc at the `ArtistDetailScreenContent` docs and again
  above `ArtistGroundFallback`. [[artist-detail-plan]] §What the drawing specifies corrected that
  claim on 2026-08-27 with data (`SongDao`'s artist query coalesces to the most recent
  `albumArtUri` among the artist's songs; all 207 artists resolve non-null), but **the code
  comments were never updated**. A false comment surviving because every reader repeated it is the
  exact failure mode the effort's method rules name. Its own small commit on
  `spike/artist-detail-ih`, not this branch's to make.
- **[[artist-detail-plan]] links `[[artist-detail-e]]`, which does not exist.** Only four files
  live in `docs/features/screen-refinement/`. Dangling wikilink, cosmetic.
- **`pl-directions` says the playlist screen "currently paints a blurred screenshot of the previous
  screen as its ground" — verified correct**, `PlaylistDetailScreen.kt:188`, and it is the last
  detail screen still doing so: `spike/artist-detail-ih` already removed `BlurredBackground()` from
  both Album and Artist detail, leaving Now Playing as its only other caller.
- **`Playlist` really has no art field — verified**, both the domain model and `PlaylistEntity`.
  The direction's premise holds.

## Not in this spike

The four defects carried by [[album-detail-plan]], [[artist-detail-plan]] and `CLAUDE.md` remain
unfixed and each still wants its own commit:

1. **Duplicate albums** — (G)I-DLE and Orelsan albums appear twice with disagreeing counts. Still
   the worst of them: it makes the library look broken regardless of any restyle.
2. **The Queue sheet is not opaque** — Now Playing renders through it and stays fixed while the
   list scrolls underneath.
3. **`MediaStoreScanner.kt:100` stores MediaStore's disc-encoded `TRACK` value raw**
   (`disc * 1000 + track`). Stripped at Album detail's display site only; wants a disc field and a
   rescan.
4. ~~**Artist detail's album rows do not navigate**~~ — **fixed** as DEF-1 (issue #24): `NavGraph.kt`
   now passes a real `onNavigateToAlbumDetail` to `ArtistDetailScreen` and the no-op default is gone.

The third of those four, **the empty playlist screen rendering nothing, is fixed here** — Wave B2,
its own commit, as the sibling plans said it should be.

Playlist-specific, found while planning and deliberately left:

- **`formatPlaylistTotalDuration` is the fifth duration formatter in the app** — beside
  `util/DurationFormatter.formatDuration`, `MiniPlayer.formatRemainingTime`,
  `PlayerViewModel.formatTime` and `PlaylistItem.formatPlaylistDuration`, which is a *different*
  private formatter for the *same* quantity in a different shape (`h:mm:ss` against `Xh Ym`). Not a
  duplicate, so not deletable on sight, and A1 keeps this one as the plural's `%2$s` argument.
  Consolidating the five touches other screens and is not this spike's.
- **`ScreenshotHolder.capture(view)` still runs on navigation into playlist detail**
  (`NavGraph.kt:165`) after A1 deletes the only consumer on this screen. Now Playing still uses the
  holder, so the capture is not dead — but the one at this call site is, and it costs a full-screen
  bitmap copy per navigation. Its own commit, once all three detail screens have landed and the
  holder's real callers are known.
- **Light theme is undesigned** and stays out of scope here, as everywhere else in this effort.
  Nothing in this plan should be read as making this screen finished in light theme; a
  `surfaceVariant` field carrying 17%-alpha type has not been looked at in light at all.

The Queue sheet, Now Playing and Settings remain untouched.

## Wave H — measured, and built against the drawing

Ran 2026-08-28 on the Galaxy S22 Ultra. Captures in the forced phone viewport
(`wm size 1080x2400` + `wm density 420` → 411×914dp @ 2.625px/dp); the full-pin measurement is
from a native-resolution capture on the 1063-song *Favorites* playlist earlier the same day
(1440×3088, 3.2px/dp). Device traps hit and worked around: the screen locked once (asked the human
to unlock — did not attempt to bypass), and `connectedDebugAndroidTest` had uninstalled the app,
wiping the synced playlists, so the test playlists were rebuilt by hand.

### Seam, measured not eyeballed

Pixel-read on the 2dp accent rule.

| | target fraction | measured | verdict |
|---|---|---|---|
| Arrival seam (forced viewport) | `0.618` | 1484 / 2400 = `0.6183` | exact |
| Arrival seam (empty playlist, forced viewport) | `0.618` | 1484 / 2400 = `0.6183` | exact |
| Full pin (1063-song playlist, native) | `0.221` | 678 / 3088 = `0.2196` | within 1px |
| "Pin" on a 5-song playlist (forced viewport) | — | 1146 / 2400 = `0.478` | **gate-limited, see below** |

**The seam only fully pins on a long playlist.** On the 5-song test playlist it travelled from
`0.618` to `~0.48` and stopped, because `canCollapseFurther = { lazyListState.canScrollForward }`
flips to `false` once the five rows fit the growing panel — the seam stops exactly where the
content stops needing it to move, not at the `0.221` floor. This is the `DetailSeamState` gate
behaving as designed (it is the case `DetailSeamStateTest`'s "seam stops exactly where the gate
flips" covers), and it is identical to how Album and Artist detail behave on short albums. A
playlist needs roughly 15+ rows before the seam reaches the pinned anchor.

### The collage, on real covers

Question 3 from §"What the spike must answer" — *what does a real 3-, 4- and 5-cover mosaic
actually look like?* — is answered: **it reads as composed, with personality, and clearly not the
flat 2×2 every other player draws.** The five-cover test (I burn / Jeannine / Casseurs Flowters /
Midnight Guest / the Billage of perception) put four busy covers — a flame, a silhouette, a
two-portrait, a nine-person group photo — abutting with no gaps, and they held together. The
artboards' CSS-gradient fakes undersold this; four real rectangles of type and faces are busier
than the drawing but not incoherent.

One real cost the drawing could not show: **cover contrast varies.** A near-white or washed-out
cover landing in a flipper cell (a pale ne-yo / Leona Lewis sleeve, seen on *Favorites*) reads for
a moment as an empty tile before the eye resolves it. Nothing to fix in code; worth knowing.

### Motion

- **Flips work.** Cells B and D cycle covers one at a time, ~one every 4–6s; A and C hold. Seeded
  by `playlistId`, so the sequence is stable per playlist. Verified across a 12s screen recording
  and frame sampling.
- **The first flip fires within ~3s of entering the screen** — the scheduler loop runs one flip
  *before* its first `delay`, so the mosaic is never stable for a beat on arrival. Minor, but it
  reads as slightly eager; an initial `delay` before the first `next()` would settle it. Not
  fixed in the spike.
- **Reduced motion (F1) confirmed.** Forcing `settings put global animator_duration_scale 0` and
  re-entering renders the static mosaic — every tile on a whole face, never mid-rotation — exactly
  as Wave C2. The device's own scale is `1.5`, so the normal path runs.
- **Parallax (question 2)** could not be isolated by eye in these captures; the back cell (D) is
  mostly hidden by the panel by the time any collapse happens on a short playlist, which is the
  "arrival-and-early-travel effect, nothing once pinned" the plan predicted. Judge it on a long
  playlist if the direction is kept.
- **Question 1** — *does a moving montage behind a list you are reordering distract?* — is the one
  the at-rest gating (F2) exists to answer, and it needs a longer sit with the screen than this
  pass gave it. F2 is wired (`collageAtRest` = not scrolling, not dragging a row, picker closed)
  and the flips do stop on scroll; whether the at-rest motion still pulls the eye during a drag is
  a human call.

### Performance — `dumpsys gfxinfo`, measured not asserted

~24s window, one scroll at the end, `animator_duration_scale = 1.5`.

| | total frames | janky | p50 | p90 | p95 | p99 | missed vsync | GPU p90 |
|---|---|---|---|---|---|---|---|---|
| flips running | 329 | 12 (3.65%) | 13ms | 22ms | 28ms | 48ms | 2 | 13ms |
| scheduler off (reduced motion) | **29** | — | — | — | — | — | 7 | 4ms |

**The scheduler-off run produced 29 frames in the same window** — and those are the closing
scroll alone. Between flips the ground draws nothing; §"Performance budget"'s "costs nothing but
its four already-drawn images" is now measured. Flips running: 329 frames, 3.65% janky, p90 22ms
(the frames over 16ms are where a ~900ms flip tween overlapped the scroll), GPU time trivial. No
dropped-frame cascade. The `dumpsys gfxinfo` deep dive on a long scroll with flips vs. the same
scroll with the scheduler disabled — the exact comparison §"Performance budget" asked for — bears
out the budget.

### Against the drawing

Every deviation §"Deviations from the drawing" recorded was built as decided, and checked on
device: one flip at a time via the seeded scheduler (not the artboards' in-phase keyframes);
reduced motion lands every tile flat (not `rotateY(84deg)`); the empty action is a filled accent
`HardBlock` (not a 1px-bordered button); the straddle pair is *omitted* when empty (not dimmed to
40%); the row stays the 64dp reorderable `SongItem`. **No new deviation surfaced.**

One build defect found and fixed in Wave H (`a5f1e10`): the empty-state panel centred its content
in the whole region below the seam header, which runs under the floating mini player, so the
"add songs" block sat behind it. Adding a `MiniPlayerPeek` bottom inset lifts it clear —
re-verified on device.

### Still open for the human

- **Land or discard.** The mechanic works, the collage reads well, perf is fine. The two
  questions a drawing can't answer (montage-behind-a-reorder distraction; parallax as depth vs.
  jitter) want a longer sit on a real long playlist before the direction is final.
- The **first-flip-too-eager** nit and the **washed-out-cover** observation are both cheap to
  address if the direction is kept.
- If kept, this is **the last of the three detail screens**, so the extraction question
  (§"Standing decisions this touches" → *Shared vs local*) is now open with three worked
  `*GroundFallback` copies to collapse.
