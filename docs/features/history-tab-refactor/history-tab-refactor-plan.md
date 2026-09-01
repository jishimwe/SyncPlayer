---
type: plan
feature: history-tab-refactor
status: superseded
tags:
  - type/plan
  - status/superseded
  - feature/history-tab-refactor
---

# History Tab Refactor Plan — SUPERSEDED

> **This plan never shipped and has been overtaken.** It proposed a "preview-first" collapse
> pattern for the old three-shelf History layout. That whole layout was instead replaced during
> the screen-refinement effort by the I+H event-flip synthesis — see
> [[history-tab-plan]] (`docs/features/screen-refinement/history-tab-plan.md`), shipped on `main`
> in `9074c71` / `61626b4`. Nothing below was implemented.
>
> Kept as a record of a considered-and-dropped direction (DRIFT-5, issue #33). Do not act on it.

---

## Goal (not pursued)
Replace the binary show/hide collapse behaviour with a **preview-first** pattern: sections default to collapsed but show a meaningful subset of data, expanding to the full list on demand.

## Problems with the then-current implementation
- All sections default to `expanded = true` → screen is overwhelming on first open
- Collapsed state = completely empty (no data shown at all)
- `albumSongs` / `artistSongs` filtering runs inside `stickyHeader` lambdas, recomputing on every recomposition
- No animation on section expand/collapse

These were instead resolved by removing the three-shelf layout altogether: one facet's list is
visible at a time below a travelling seam, so there is no "collapsed empty" state and no competing
`stickyHeader` filtering.

---

## Original task list (superseded, left for the record)

- [ ] **Default all sections to collapsed** — change `mutableStateOf(true)` → `mutableStateOf(false)` for `songsExpanded`, `albumsExpanded`, `artistsExpanded`
- [ ] **Add preview constants** — define `SONGS_PREVIEW = 5`, `GRID_PREVIEW = 4` (= 2 rows) at file level
- [ ] **Songs section: preview mode** — collapsed emits first `SONGS_PREVIEW` items, `"Show N more"` footer expands
- [ ] **Albums section: preview mode** — first 2 rows, same footer pattern
- [ ] **Artists section: preview mode** — same as albums
- [ ] **Add `count` param to `CollapsibleSectionHeader`** — `"Title (N)"` when non-null
- [ ] **Hoist derived list computation** — move `albumSongs` / `artistSongs` filtering above the `LazyColumn`
- [ ] **Add enter/exit animation** — `Modifier.animateItem()` on each row
- [ ] **Update `HistoryTabScreenPreview`** to include multiple songs/albums/artists

## Out of scope (original)
- ViewModel changes (no new data needed)
- Changes to `AlbumGridItem` or `ArtistItem` components
- Horizontal LazyRow variant (grid preview is sufficient)
