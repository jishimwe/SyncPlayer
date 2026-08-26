---
type: plan
feature: screen-refinement
status: in-progress
tags:
  - type/plan
  - status/in-progress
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

**[[artist-detail-e]] — the mosaic — was not rejected.** It was simply not chosen. Its central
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
- **A missing artist photo is the common case, not an edge case.** MediaStore gives per-track
  embedded album art, but an artist portrait has no embedded-tag equivalent at all and exists only
  if something fetched one. It gets the same flat-field, name-as-texture treatment album detail
  landed on, cleared from the semantics tree.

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

## Not in this spike

The four defects listed in [[album-detail-plan]] and `CLAUDE.md` remain unfixed and each still wants
its own commit — duplicate albums (the worst of them), the transparent queue sheet, the empty
playlist screen rendering nothing, and the scanner storing MediaStore's disc-encoded `TRACK` value
raw.

Playlist detail, the Queue sheet, Now Playing and Settings are all still untouched.
