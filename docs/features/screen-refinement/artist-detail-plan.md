---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Artist detail — Direction I+H

> Chosen 2026-08-27, directly from the drawing, without a second round of options. See
> [[album-detail-plan]] for the direction this is congruent with, and
> [[screen-refinement-prompt]] for the workflow. The drawings are `ArtistIH1.dc.html`,
> `ArtistIH2.dc.html` and `ArtistIHEmpty.dc.html` in `.design/detail-screens/`; rendered side by
> side with the album artboards at
> <https://claude.ai/code/artifact/baebaf19-8a3a-4072-bf63-d2ff3e922333>.

## What was chosen

**I+H, carried over from Album detail.** The artist photo is the screen's fixed ground; an opaque
panel rides up over it; the 2dp accent seam where they meet travels between `0.618` and `0.221` of
viewport height; the straddling block pair is locked 40dp above the seam; the lowercase name is set
at the pivot's own scale and trades down as the seam travels.

**Direction E — the mosaic (`ArtistE.dc.html` on the canvas) — was not rejected.** It was simply not chosen. Its central
argument, that albums should lead because the screen is about a body of work, is the one thing from
it that this direction adopts wholesale.

## Why, without a second round

Album detail's decision took seven drawn directions and a spike. This one took none of that,
because the question had already been answered: the vocabulary is settled, the only real question
was whether it survives a screen of a different shape, and **the drawing answered that by finding
the one piece that does not survive.**

On Album detail the track numeral is the row's graphic element, promoted into the leading slot
because the artist never varies there and eleven copies of one cover carry nothing. There is no
ordinal across an artist's whole catalogue, and a number that resets at every album boundary is
noise. So the 44dp slot keeps its size and changes its job: **it carries artwork again, precisely
because here artwork is what varies.**

That is the same rule reaching the opposite conclusion — *show what varies on this screen* — and it
is the strongest evidence so far that the rule is the real asset rather than the layout it happened
to produce on the first screen.

## What the drawing specifies

- **Albums lead.** The facet switch is set in the header's own type — weight and colour carry
  active state — not as a bordered pill. I+H does not draw chrome around a control the type can
  carry.
- **The switch survives pinning.** The header is already the one element that rescales continuously
  through seam travel, so it rides that for free. What is dropped at compact size is the **meta
  fact** ("6 albums · 40 songs"), not the control: a fact cannot be acted on, a facet can.
- **The leading slot is 44dp of artwork.** Albums facet: the album cover, subtitle is the song
  count. Songs facet: the song's own album cover, subtitle is the album name — in **prose weight,
  not mono**. That draws a line the album screen never had to: mono stays reserved for the
  meta-label and numeral/duration register, and never carries a name.
- **A missing artist photo** gets the same flat-field, name-as-texture treatment album detail
  landed on, cleared from the semantics tree.

> **Correction, 2026-08-27.** This section originally called a missing portrait "the common case,
> not an edge case". **That was wrong**, and it was restated from the drawing's annotation without
> anyone checking the data layer — the same mistake, about the same subject, that session 1 already
> made once in the opposite direction and had to correct.
>
> `SongDao` does not expose a raw portrait. Its artist query selects
> `COALESCE(ai.imageUrl, <most recent albumArtUri among that artist's songs>) AS artUri`, so an
> artist resolves to null only when a fetched image is absent **and** not one of their songs carries
> embedded album art. Against the real library all 207 artists resolve non-null. The fallback is
> near-unreachable in practice.
>
> It still has to exist and has to look right, so the artboard and the implementation stay. But it
> is a rare state, not a common one, and nothing should be traded away to optimise for it.

## The extraction decision, and its limit

The plan for the three detail screens was always: decide all three visual directions first, *then*
decide what is worth extracting. Playlist detail is still undrawn, so that decision is still open —
with one exception, made here deliberately and kept narrow.

**Extracted: the seam machinery only.** `AlbumSeamState` and its three modifiers (`panelBelowSeam`,
`seamHeight`, `scaledFromTopStart`) contain no album concepts whatsoever — the state takes two pixel
values, the modifiers are pure layout helpers. Moving them to `ui/shared/DetailSeam.kt` is
mechanical and provably safe.

**Not extracted: everything else.** The row template, the header, the action blocks and the corner
blocks stay local to each screen's package, duplicated between `albumdetail` and `artistdetail`.
Deciding their shared shape from two screens out of three is exactly the mistake this ordering
exists to prevent — and the previous plan refused an extraction for a related reason and was right
to. The duplication is deliberate and is marked as such in the code.

## What only the build can answer

Recorded before building so the answers are not rationalised afterwards.

1. **Does the facet switch survive the title trade cleanly?** Album detail's trade moves one object
   between two sizes. This adds a line that appears and disappears mid-animation, and the facet
   labels also jump weight — 200 at arrival, 600 pinned. One continuous move, or a jump cut?
2. **Does lowercasing real artist names hold up?** `(G)I-DLE` becomes `(g)i-dle`. A drawing can show
   it; only a library full of stylised names shows whether it reads as house style or as a bug.
3. **Can an album row be "playing"?** The Albums facet marks the album containing the current song
   with the accent. The standing decision lists the accent's permitted places explicitly, and an
   album row is not among them. Defensible, but it is a new use.

## Corrections this direction made to the effort's own record

- **Artist detail has no circular image to remove.** `ArtistDetailScreen.kt:269` already uses the
  shared rectangular `DetailHeroImage`; `CircularArtistImage` is only called from `ArtistItem.kt`,
  the library grid tile. The brief that commissioned the drawing asserted otherwise and was wrong.
- **`Album` carries no `year` field** (`id`, `name`, `artist`, `songCount`, `albumArtUri`), so the
  Albums-facet subtitle does not show one. Total album duration *is* derivable from the loaded
  `songs` list without a model change, and is used instead.

## Known-stale, not this screen's to fix

`AlbumIH1.dc.html` and `AlbumIH2.dc.html` still draw the secondary straddle block as
semi-transparent `rgba(20,19,19,.86)`. That is the exact value the coverless-ground work identified
as a bug and replaced with opaque `surfaceContainerHigh`. **The album build is correct; those two
album drawings are stale.** The artist artboards are drawn already-fixed. Worth a separate commit.

## What the build exposed

Two defects, both in the **shared seam machinery** (`ui/shared/DetailSeam.kt`), so both affected
Album detail as well. **Both fixed 2026-08-27 on this branch (`5d2d6cd`).**

1. **The seam over-travels.** `DetailSeamState` consumed upward drag into the seam before the list
   saw it, and a `LazyColumn` dispatches pre-scroll whether or not it can still scroll. So the seam
   always collapsed its full 383dp, and a short list finished pinned with most of the panel empty:
   five albums left about 450dp of dead ground, two tracks left roughly two-thirds of the screen.
   **Fix:** a `canCollapseFurther` gate on the seam's collapse consumption, which both screens wire
   to `lazyListState.canScrollForward`. The seam rises only while the list can still scroll; the
   moment everything fits, the gate flips and it stops — at whatever point between the two anchors
   the content needed. A list that fits at arrival never moves the seam. The reverse direction
   (`onPostScroll`) was already gated by the list's own consumption. Adds `DetailSeamStateTest`
   (7 cases). Device-verified: 5-album artist 596.2→437.8dp and holds, reading as intentional in
   the hand. The precompute-content-height alternative was rejected as circular — the viewport's
   height depends on the seam position being solved for.
2. **The coverless watermark vanishes exactly when it is needed.** The name-as-texture was placed
   `Alignment.CenterStart` within a ground box the height of the arrival seam, which put it around
   y=298dp. The pinned band is 0..213dp, so once collapsed the visible strip was empty field and
   the "name is the ground" idea disappeared. **Fix:** the watermark is confined to an inner box
   sized to `PINNED_SEAM_FRACTION / ARRIVAL_SEAM_FRACTION` (~36%) of the ground — the top slice
   never covered at any scroll position — and centred within that band, in both
   `AlbumGroundFallback` and `ArtistGroundFallback` (applied identically, not extracted, per the
   standing decision to keep the two fallbacks independently owned until Playlist detail is
   settled). No automated test: the watermark string is deliberately cleared from the semantics
   tree, so its position needs pixel measurement the suite has no harness for.

## Not in this spike

The four defects listed in [[album-detail-plan]] and `CLAUDE.md` remain unfixed and each still wants
its own commit — duplicate albums (the worst of them), the transparent queue sheet, the empty
playlist screen rendering nothing, and the scanner storing MediaStore's disc-encoded `TRACK` value
raw.

Also surfaced by `5d2d6cd`: **Artist detail's album rows do not navigate.** `ArtistCatalogRow`
wired `onClick` to `onAlbumClick`, but `NavGraph.kt`'s `ArtistDetailScreen(…)` call never passed
`onNavigateToAlbumDetail`, so it fell back to the no-op default. **Fixed** as DEF-1 (issue #24) in
its own commit — `NavGraph` now passes a real lambda to `Screen.AlbumDetail`, the no-op default is
gone so an omission is a compile error, and `ArtistDetailScreenContentTest` covers the album row
and the "Go to album" song-menu action.

Playlist detail, the Queue sheet, Now Playing and Settings are all still untouched.
