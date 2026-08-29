---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# History tab — Synthesis (event-flip hero + counted switch)

> Chosen 2026-08-29, from a canvas brainstorm of twelve hero/pivot directions (H1-H12), narrowed to
> four (H2, H6, H9, H10), a retitle pass over those four, then this synthesis of the four. See
> <https://claude.ai/code/artifact/eae2940e-bcc0-4157-b3dc-eaef2754591f> (pages "12 options: mosaic
> hero + facet list", "Retitled: title = active facet, not \"history\"", and "Synthesis: event flip
> + counted switch" — `Synthesis.dc.html` is the drawn spec). See [[artist-detail-plan]] for the I+H
> structure this reuses and [[screen-refinement-prompt]] for the workflow, which is not optional.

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
