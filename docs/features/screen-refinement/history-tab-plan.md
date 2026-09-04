---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# History tab — Synthesis (event-flip hero + counted switch)

> Chosen 2026-08-29, from a canvas brainstorm of twelve hero/pivot directions (H1-H12), narrowed to
> four (H2, H6, H9, H10), a retitle pass over those four, then this synthesis of the four. See
> <https://claude.ai/code/artifact/eae2940e-bcc0-4157-b3dc-eaef2754591f> (pages "12 options: mosaic
> hero + facet list", "Retitled: title = active facet, not \"history\"", and "Synthesis: event flip
> + counted switch" — `Synthesis.dc.html` is the drawn spec, to be committed under
> `.design/history/`). See [[artist-detail-plan]] for the I+H structure this reuses and
> [[screen-refinement-prompt]] for the workflow, which is not optional.
>
> **Shipped 2026-08-29** on `main` in two commits — `9074c71` (rebuild) and `61626b4` (two
> on-device fixes). **DRIFT-5** ([issue #33](https://github.com/jishimwe/SyncPlayer/issues/33))
> is the follow-up for the missing artefacts: `HistoryTabScreenContent` is now extracted, the
> mosaic geometry is unit-pinned, the instrumented test's idle-hang was root-caused and fixed
> (a vestigial `Modifier.animateItem()` on the rows) and the test is re-tracked and device-green
> (`206012e`), and the design doc is written ([[history-tab-refactor-design]]). **Still open:** the
> artboard is uncommitted (it lives only in the canvas artifact) and the device COMPARE has never
> run — see [§What shipped](#what-shipped).

## What this is

History's current three-shelf layout (`HistoryTabScreen.kt`) is replaced with the same I+H
structure already used by Album, Artist and Playlist detail: a fixed mosaic ground of
recently-played covers, an opaque panel riding up over it on a travelling 2dp accent seam, drawn at
the honest 2-songs / 1-album / 1-artist state a new library actually shows — not the padded state
every prior History mockup used.

Two things are new, one taken from each of two of the four narrowed directions:

- **The hero flips on real plays, not a timer.** A cover flips into the mosaic's lead cell exactly
  when a play is recorded — `PlayerRepositoryImpl`'s existing `min(150_000L, duration * 70 / 100)`
  threshold, the same moment it already calls `songRepository.incrementPlayCount` and
  `recordListeningEvent` — not on a `Random`-seeded interval the way `CollageFlipScheduler` drives
  the Playlist detail collage. Nothing moves otherwise. This is deterministic, needs no new
  scheduler, and deletes a class of complexity instead of adding one.
- **The header states the active facet honestly, in its own title.** The title that would read
  "history" instead reads the active facet — singular, lowercase, at the pivot's own scale: "song" /
  "album" / "artist". The facet switch beneath it drops the now-redundant active entry and shows
  only the other two, each with its own count ("1 ALBUM · 1 ARTIST"). The active facet's count is
  never shown in the header — it is already legible as the row count in the list below it.

## Why, over the other three narrowed directions

- **H6 (fixed band, no seam travel)** was dropped. Its whole case was the best thin-state story —
  most rows visible always — but the event-driven hero already answers that better: day one looks
  intentional (your first plays visibly arriving) rather than merely full. What is left of H6's case
  is only its real cost: it refuses the seam every other detail screen shares.
- **H10 (no facet control, one merged list, seam ticks)** was dropped. It is a different interaction
  model, not a compatible piece — no switch at all, versus a switch — and it carries a named,
  unresolved risk (artists sitting roughly 70 rows down unless the ticks are discovered) that a
  switch avoids by construction.
- **H2's counted switch survives** over H9's own plain one because stating "1 ALBUM" is more honest
  about a thin library than a bare word — H2's original thesis, carried over rather than reinvented.

## What the drawing specifies

- **Hero**: three panels sized 216×248 / 144×150 / 144×98dp (the lead cell is twice the other two's
  combined area), each a real cover — not a CSS-gradient placeholder once this is built. A play
  landing flips one cover into the lead cell; the displaced covers slide down one slot. Gate the
  animation on the pager's settled page so it never runs while another tab is focused.
- **Seam**: re-derived arrival/pinned heights, not the raw `0.618`/`0.221` fractions the original I+H
  drawings used — 272dp arrival (~3.4 rows), 120dp pinned (~6.8 rows) on a 628dp tab body. Reuse
  `DetailSeamState` / `panelBelowSeam` / `seamHeight` / `scaledFromTopStart` from
  `ui/shared/DetailSeam.kt` verbatim — it already takes only two pixel values and knows nothing
  about History.
- **Header** (new, local to this screen — `HistorySeamHeader.kt`, following `ArtistSeamHeader.kt`'s
  shape but not shared with it; extraction is a question the project has deliberately deferred, see
  below): title = active facet, singular, lowercase, `displaySmall` trading down to a pinned scale
  exactly as `ArtistSeamHeader` does. Switch = two entries (the non-active facets), each rendered as
  `"<N> <FACET>"` in the mono/caps/tracked register H2's meta line already established, tappable.
  **Deviation from `ArtistSeamHeader`, deliberate**: the active facet must NOT take the semantic
  accent color the way `ArtistSubTab`'s selected label does — that is finding (C) from the canvas
  review (Artist detail spends the accent there; on History that would clone the pivot's own
  active-state code 120dp below it). Weight and color contrast only, no accent, on this screen.
- **Data**: `MetadataUiState.Loaded.recentlyPlayed` / `recentlyPlayedAlbums` /
  `recentlyPlayedArtists` are unchanged as the three facets' data source. "A play landed" is
  detected as a new leading item in `recentlyPlayed` between two emissions of the existing flow — no
  new query, no new event bus.
- **Empty state**: unchanged from the current centred-sentence treatment. The title legitimately
  reads "history" there, since there is no active facet to name — do not delete the word on
  principle just because every other state drops it.

## Standing decisions this touches

- Semantic accent stays reserved per [[screen-refinement-prompt]]'s standing decisions; this plan
  adds one more place it must NOT appear (the active facet label), alongside the places it is
  reserved for (playing row title, equaliser glyph, mini-player progress underline, active sort
  label).
- `SongItem` (64dp / 40dp artwork) is unchanged and stays the shared row.
- The `*GroundFallback` / seam-header extraction question, open since [[artist-detail-plan]] and
  named again in [[playlist-detail-plan]], is not decided by this spike. `HistorySeamHeader.kt` is
  written local and duplicated, matching Album/Artist/Playlist's own precedent, not a fourth
  candidate for early extraction.

## Open questions for the spike to answer

- Does the event-flip animation read as intended at real device speed, not the canvas's static
  frame — and does gating it on the pager's settled page actually prevent it firing while another
  tab is focused?
- Does the two-entry switch (no active word shown) read as clearly tappable without a third, active
  entry beside it for contrast?
- With real embedded/Deezer covers instead of CSS-gradient stand-ins, does the mosaic composition
  still read as intentional at the honest 2/1/1 state?

## What shipped

Landed on `main` directly (no worktree survived to fast-forward — the spike branch was rebased and
merged): `9074c71` rebuilt the screen, `61626b4` fixed two defects found verifying it on a Galaxy
S22 Ultra. `HistoryHeroGround.kt` (event-flip mosaic), `HistorySeamHeader.kt` (counted switch,
`HistoryFacet` enum) and a rewritten `HistoryTabScreen.kt` are the surface; `HomeScreen.kt` threads
`isActivePage` down from `pagerState.settledPage`.

Answers to the three open questions, from the on-device pass recorded in `61626b4`:

- The flip reads at device speed and the settled-page gate holds — no flip fired while another
  library tab was focused.
- The two-entry switch reads as tappable; switching facets also now resets that facet's own scroll
  position (the `61626b4` fix — one `LazyListState` per facet, not one shared).
- The mosaic reads as intentional at the honest 2/1/1 state once real covers replace the CSS
  stand-ins; a bad-but-non-null `albumArtUri` was rendering as a black cell and now falls back to
  `Icons.Default.Album` on `surfaceVariant` (also `61626b4`).

### Deviations from the drawing, all deliberate

- **Hero cell ratio is 1.5×, not the plan prose's "twice".** `216×248` against `144×150 + 144×98`
  is a 1.500 area ratio and a 216:144 width ratio (lead-cell divide at 0.600 of the width). Built
  to `Synthesis.dc.html`'s literal pixels; the "twice" wording was a rounding. Pinned by
  `HistoryHeroGroundTest` (`CELL_A_WIDTH_FRACTION` / `CELL_B_HEIGHT_FRACTION` /
  `CELL_C_HEIGHT_FRACTION`, now `internal`).
- **No straddling play/shuffle block.** None of H2/H6/H9/H10 drew one for History, so the old
  `CollapsibleSectionHeader`'s per-facet shuffle/play-all is dropped, not carried forward. A real
  behaviour change; tapping a row still plays it.
- **`HistoryHeroFallback` (coverless history)** was added for a state no mockup draws, following
  Album/Artist's missing-cover precedent.
- **Seam fractions re-derived** (`272f/628f` arrival, `120f/628f` pinned) rather than reusing
  Album/Artist's `0.618`/`0.221`, because History's `BoxWithConstraints` sits inside the pager, not
  edge-to-edge. `SeamThickness` and the seam machinery are still shared from `DetailSeam.kt`.

### DRIFT-5 follow-up (issue #33), 2026-08-31 → 2026-09-01

- `HistoryTabScreenContent` extracted from `HistoryTabScreen` — the screen shipped without the
  `FooScreen` / `FooScreenContent` split every other screen has. `HistoryTabScreen` is now a thin
  `MetadataUiState.Loaded`-unwrapping forwarder, matching `SongsTabScreen`. Committed with the
  Library-grids / `LibraryTile` work (`cf01a24`…`21dd1c5`), which the split landed alongside.
- `HistoryHeroGroundTest` +3 unit cases pinning the mosaic geometry against `Synthesis.dc.html`:
  lead-cell width divide at 0.600, A:BC width ratio 1.500 (not the plan prose's "2×"), the two
  stacked cells summing to the full hero height. `CELL_A/B/C_*_FRACTION` promoted `private` →
  `internal` for it. 315→318 unit; see CLAUDE.md for the running count.
- `HistoryTabScreenContentTest` was written (5 cases: empty state, default Songs facet, counted
  caps switch, facet switch + re-count, row-click index) and first landed then un-tracked in
  `db00c30` because the screen never reached Compose idle, hanging `waitForIdle()` ~26s per test
  (~163s across the five) and wedging the instrumented run. **Re-tracked in `206012e`** once the
  hang was fixed — device-green on a Galaxy S22 Ultra / Android 16, 5/5, ~1.8s per case.
- **Idle-hang root cause found and removed.** It was **not** the hero flip (already gated by
  `isActivePage`, and `EmptyNameGround` when there is no cover). It was `Modifier.animateItem()`
  on the song / album / artist rows: `animateItem()`'s default `fadeInSpec` runs a `spring`
  appearance animation on every row at first composition, and that kept the `LazyLayout`
  reporting non-idle for the whole test. History was the **only** screen in the app using
  `animateItem()` — every sibling list (Songs, Artists, Playlists, all three detail screens,
  Queue) renders rows without it — and the accepted synthesis direction never asked for row
  animation; it came from the superseded "preview-first" plan and was carried over vestigially in
  the `9074c71` rebuild. Removed from all three row types.
- `Synthesis.dc.html` under `.design/history/` — **still to be committed**, pending an export
  from the canvas artifact (`eae2940e-…`); `.design/.gitignore` tracks `.dc.html` sources per
  DRIFT-6.
- **Design doc written** — [[history-tab-refactor-design]] (`status: implemented`), documenting the
  shipped hero mosaic, the counted header, the three facet lists, the fallback states and every
  deliberate deviation from the drawing. The stale `history-tab-refactor/` plan stays
  `status: superseded` (it is the never-shipped "preview-first" direction, not this one).

### Outstanding

- **Commit `.design/history/Synthesis.dc.html`** once exported from canvas artifact `eae2940e`.
  No copy of the `.dc.html` source exists on disk or in git history — it cannot be reconstructed,
  only exported by someone with canvas access. Re-tracking is one `git add`.
- **COMPARE the build against the drawing on a device** — the workflow's final gate, never run
  for this screen. Same gate the Now Playing 2A and mini-player DF1 landings left open. Blocked on
  the artboard above.
- **Full instrumented suite** device-run on `main` post-merge.
- **Light theme** undesigned here as everywhere in this effort.
