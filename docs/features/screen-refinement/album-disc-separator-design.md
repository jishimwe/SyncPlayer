---
type: design
feature: screen-refinement
status: complete
tags:
  - type/design
  - status/complete
  - feature/screen-refinement
---

# Album detail — the disc separator (as built)

> Issue #123. Plan and decision in [[album-disc-separator-plan]]; directions, drawings and the
> COMPARE captures on the
> [disc-separator canvas](https://claude.ai/code/artifact/daa3b389-99f2-4da3-a1da-645f77836bd1),
> sources in `.design/album-disc-separator/`.

## Overview

A multi-disc album's track numbering resets mid-list with nothing to explain it, so a correct
`09` followed by `01` reads as a numbering bug. Album detail now breaks its tracklist on disc: a
full-bleed band of `surfaceContainer` carrying the disc label in the mono meta voice, sticky, on
every disc run including disc 1. Single-disc albums — the overwhelming majority — render down the
code path that shipped before this change, untouched.

## What was built

- `ui/albumdetail/DiscRuns.kt` (new) — `DiscRun(disc, startIndex, size)` and
  `List<Song>.discRuns()`. A scan, not a `groupBy`. Returns an **empty list for a single-disc
  album**, which is what selects the flat rendering branch.
- `ui/albumdetail/AlbumDetailSections.kt` — `DiscHeader` (36dp, `surfaceContainer`,
  `MetaLabelDefault` in `onSurfaceVariant`, on the 16dp spine) and `trackRows()`, which emits
  either the flat branch or the run-headed one.
- `ui/albumdetail/AlbumDetailScreen.kt` — `discRuns` computed beside `showTrackNumbers`.
- `res/values/strings.xml` — `album_disc_header`, `DISC %1$d`.
- `ui/albumdetail/DiscRunsTest.kt` (new) — 7 unit tests.
- `androidTest/.../AlbumDetailScreenContentTest.kt` — 3 instrumented tests.

## Design decisions

- **Direction C, a band of raised ground.** Chosen over A (the library's `LetterHeader` reused
  literally, which is what the issue proposed) and B (the disc numeral in the 44dp gutter). A puts
  a 24sp sans word directly beside the 24sp mono numeral column — two large things in different
  faces. B's bright numeral in the numeral column reads too easily as a track number.
- **The third ground is the accepted cost.** The screen's composition is two grounds meeting at
  one accent seam, and this adds a third. `LetterHeader` sits on `surface` *precisely so it does
  not read as a band* — `surface` and `background` are identical in all six scheme variants. This
  deliberately does the opposite, because the defect being fixed is one of glanceability.
- **Every disc run gets a header, disc 1 included.** Otherwise nothing is pinned while you scroll
  disc 1 and the band appears from nowhere at the first boundary.
- **The scan is local to `albumdetail`**, not a generalised `letterRuns`. No other screen shows a
  track numeral (`ArtistCatalogRow.kt:43` says so explicitly), so nothing else needs disc runs, and
  the four library surfaces riding on letter runs stay out of this change's blast radius. The cost
  is that the scan exists twice.
- **Uppercase in the resource**, not via a text transform, following the Now Playing convention at
  `strings.xml:231`: `MetaLabelDefault` does not uppercase anything. Note this differs from
  `AlbumSeamHeader` directly above it, which uppercases in Kotlin.
- **The run-headed branch hands out absolute indices** into `songs`, the same invariant
  `SongsTabScreen.songRows` maintains. Here it is load-bearing rather than tidy — that index is
  what gets played — so it carries its own instrumented assertion.

## What COMPARE settled

Run on the S22 Ultra, 2026-09-10. **The device was at density 600 (384 x 823dp, 3.75px/dp)**, not
the 450 x 965dp @ 3.2px/dp the measurements in [[album-detail-plan]] were taken at; the display
zoom has changed since.

| | intended | measured |
|---|---|---|
| Band height | 36.0dp | **36.0dp** |
| Band label, left edge | 16.0dp | 16.5dp |
| Meta line, left edge | 16.0dp | 16.5dp |
| Track row height | 60.0dp | **60.0dp** |
| Bands on a single-disc album | 0 | **0** |

The 0.5dp overshoot is the glyph's own left side bearing, not layout error — the same reading
[[album-detail-plan]] recorded for its type rows. The disc label lands on exactly the same edge as
the meta line above it.

The two questions the canvas deferred to COMPARE, both answered yes: the third ground reads as
structure rather than chrome, and disc 1's band under the seam header is not too prominent — it
gives the header a base.

Verified on device:

- **Mr. Morale & The Big Steppers** (3 discs, 19 tracks) — DISC 2 pins with its tracks scrolling
  under it; DISC 3 appears inline at its boundary. The `09 → 01` reset from the issue is explained.
- **O, Yeah! Ultimate Aerosmith Hits** (2 discs, 2 tracks) — the extreme ratio, two bands for two
  rows. It holds up; the alternation reads without the bands dominating.
- **DAMN.** and a single-disc *The Ultimate Collection* — no band, zero band pixels.
- **Play-all** on Mr. Morale queues `united in grief` (d1t1) → `N95` (d1t2) → … → `Mirror` (d2t9)
  → `The Heart Part 5` (d3t1). Clean `disc, trackNumber` traversal, 19 tracks.

## What the build exposed that no drawing did

**An album tagged disc 3 and disc 4, with no disc 1 or 2.** *The Ultimate Collection* (Michael
Jackson) holds two tracks from a box set, tagged `(3,14)` and `(4,1)`. It renders `DISC 3` /
`14 Black or White` / `DISC 4`.

Left as is, deliberately. The headers report what the tags say; renumbering them to 1 and 2 would
be a lie about the files, and without the band, `14` followed by `01` is exactly the defect #123
reports. It looks unusual because the data is unusual.

Three more things the device showed, none of them this change's to fix:

1. **Three duplicate *The Ultimate Collection* albums**, each "2 songs", one of them single-disc.
   Residual of the duplicate-albums defect (#91), or genuinely distinct MediaStore `albumId`s.
2. **The home pivot and its pager can desync** — the tab label read "albums" while the songs list
   was still showing. A swipe resyncs it. Unrelated to album detail; worth its own issue.
3. **Odd disc tags in the library generally** — a "2 songs" album whose tracks are numbered 02 on
   disc 1 and 03 on disc 2. Library hygiene, tracked under #93.

## Known gaps

- **Light theme is undesigned**, here as everywhere. The band is `surfaceContainer`, which is a
  real colour in the light scheme, but nothing has judged it there.
- **The "today" artboard on the canvas was never photographed.** The device was locked when the
  directions were drawn, so it is drawn from the code and from the measured table in
  [[album-detail-plan]]. The three COMPARE artboards beside it are real captures.
- The measurements above are at 3.75px/dp, so they are not directly comparable to the 3.2px/dp
  table in [[album-detail-plan]].
