---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Album detail — the disc separator

> Issue #123. The one thing [[daily-driver-roadmap]]'s B3 deferred when #96 landed:
> "per-disc section headers on the album screen. The refined numeral-led list has no obvious slot
> for them, so ordering is fixed but the headers remain an open design question."
> Directions drawn and chosen 2026-09-10 on the
> [disc-separator canvas](https://claude.ai/code/artifact/daa3b389-99f2-4da3-a1da-645f77836bd1);
> sources in `.design/album-disc-separator/`.

## Context

#96 split MediaStore's disc-encoded `TRACK` into `trackNumber` + `disc` and ordered
`getSongsByAlbum` by `disc ASC, trackNumber ASC`. `SongDao.kt:100-104` confirms it. The ordering
is right; the presentation is not. A multi-disc album renders as one flat list whose numbering
resets with nothing to explain it:

```
08  We Cry Together
09  Purple Hearts        <- end of disc 1
01  Count Me Out         <- disc 2 starts, nothing says so
```

The header says 19 SONGS and three tracks appear to be numbered `01`. **#96 made this more
visible, not less** — before the split the raw values rendered as `2001`, `2002`: obviously wrong,
but monotonic. Correct per-disc numbering without a separator reads as a numbering bug.

The device has harder cases than the issue's 3-disc example: 93 tracks sit on disc >= 2 and at
least one album carries a **disc 4** (`track=4001` in MediaStore).

## What was chosen

**Direction C — a band of raised ground.** `surfaceContainer` (#201F1F), full-bleed, 36dp, the
disc label in `MetaLabelDefault` on the 16dp spine, sticky. Chosen 2026-09-10 over:

- **A — the library's `LetterHeader`, literally** (what the issue proposed): 24sp ExtraLight on
  the spine. Zero new vocabulary, but `LetterHeader` was drawn for a single glyph; as a *word* it
  puts 24sp sans directly beside the 24sp mono numeral column — two large things in different
  faces, competing.
- **B — the numeral column counts discs**: the disc numeral bright in the 44dp gutter, `DISC`
  recessive on the title spine. Reuses the screen's own graphic element, but a bright `2` in the
  numeral column can read as track 2.

C's cost, accepted deliberately: **a third ground** on a screen whose entire composition is two
grounds meeting at one accent seam. That is the thing COMPARE has to judge.

## Scope

**Included:**

- Disc runs computed for Album detail, alongside the existing `showTrackNumbers` decision.
- A sticky band header on **every** disc run, disc 1 included — the way the library's letter
  headers work. Without disc 1's own header nothing is pinned while you scroll disc 1, and the
  band would appear from nowhere at the first boundary.
- The header appears **only** when an album spans more than one disc.
- A string resource, uppercase in the resource per the Now Playing convention
  (`strings.xml:231` — `MetaLabelDefault` does not uppercase anything).
- Unit tests for the run scan; an instrumented test for the header.

**Excluded:**

- **Artist detail.** `getSongsByArtist` is ordered by `(disc, trackNumber)` too, but
  `ArtistCatalogRow.kt:43` records that it deliberately shows **no track numeral** — "a track
  number only ever meant position within this album". No numbering resets there, so there is
  nothing to explain.
- Any change to `AlbumTrackRow`, the seam machinery, or `SongItem`.
- Generalising `util/LetterKey.kt`. Decided 2026-09-10: the disc scan stays local to
  `albumdetail`, matching `AlbumTrackRow`'s own precedent. The four library surfaces that ride on
  `letterRuns` stay out of this change's blast radius; the cost is that the scan exists twice, and
  `discRuns` carries a comment pointing at `letterRuns` for the shared reasoning.

## Approach

The list already emits rows from a flat `songs` list by position, and **row taps address songs by
index** (`onSongClick(songs, index)`). So the run-headed branch must walk `songs` in its own order
and hand out the same absolute indices — exactly the invariant `SongsTabScreen.songRows` and
`LibraryGrid.letteredTiles` already maintain for letter runs. Both keep a flat fallback branch for
when there are no runs; this follows that shape, so a single-disc album takes a code path
identical to today's.

`discRuns()` returns `emptyList()` for a single-disc album, which selects the flat branch. That is
what makes the "single-disc albums are visually unchanged" acceptance criterion structural rather
than something to eyeball.

## Tasks

1. **`ui/albumdetail/DiscRuns.kt`** (new) — `DiscRun(disc, startIndex, size)` and
   `internal fun List<Song>.discRuns(): List<DiscRun>`. A scan, not a `groupBy`, for the reasons
   `letterRuns` documents. Returns `emptyList()` when the list is empty or spans one disc, so the
   caller's flat branch is selected by the data rather than by a second flag.
2. **`ui/albumdetail/AlbumDetailSections.kt`** — a `DiscHeader` composable (36dp,
   `surfaceContainer`, `MetaLabelDefault` in `onSurfaceVariant`, 16dp spine) and a run-headed
   branch in `AlbumTrackList` alongside the existing flat one, keyed `"disc_${run.startIndex}"`
   with its own `contentType`. Keyed on start index, not disc number, following the letter-run
   precedent.
3. **`ui/albumdetail/AlbumDetailScreen.kt`** — compute `discRuns` beside `showTrackNumbers` and
   pass it down. The issue names this: "the disc-run grouping belongs alongside that decision."
4. **`res/values/strings.xml`** — `<string name="album_disc_header">DISC %1$d</string>`.
5. **Tests** — unit tests for `discRuns` (empty, single disc, two runs, a 4-disc album, a
   non-contiguous disc sequence); an instrumented test asserting the header shows for a multi-disc
   album and is absent for a single-disc one. **Unlike an icon restyle, this one is testable**: the
   header is a `Text`, so it reaches the semantics tree.

## Verification

- The four offline gates: `assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`.
- Unit count must not drop below 395; instrumented not below its current floor.
- **COMPARE on device**, against `.design/album-disc-separator/Main.dc.html`:
  - a multi-disc album shows a band at each boundary, and disc 1's own band pins under the seam
    header;
  - the **4-disc** album on the device, not just a 2-disc one;
  - a single-disc album is unchanged — measure it, do not eyeball it;
  - play-all and shuffle still traverse in `disc, trackNumber` order;
  - the two open questions the canvas records: does the third ground read as structure or as
    chrome, and is disc 1's band too prominent sitting directly under the seam header.
- Measure the band at 3.2px/dp rather than trusting 36dp.

## Notes

- The spike goes in its own worktree per [[screen-refinement-prompt]], and lands or is discarded
  on the COMPARE result.
- The device was asleep and locked when the directions were drawn, so **there is no CAPTURE
  screenshot behind the "Today" artboard** — it is drawn from the code and the measured table in
  [[album-detail-plan]], not photographed. Capture it as part of COMPARE.
