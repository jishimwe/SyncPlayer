---
type: design
feature: history-tab-refactor
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/history-tab-refactor
---

# History tab — Synthesis (event-flip hero + counted switch) — Design

What shipped for the History tab's screen-refinement rebuild, why it looks the way it does, and
where it departs from the drawing. The specification and its brainstorm history are in
[[history-tab-plan]] (`docs/features/screen-refinement/history-tab-plan.md`); the never-shipped
"preview-first collapse" plan it replaced is retained at `status: superseded` in
[[history-tab-refactor-plan]]. This page is the part that does not survive in the code — the
reasoning behind the geometry, and the things a reader will otherwise re-litigate.

**Landed** 2026-08-29 on `main` — `9074c71` (rebuild) and `61626b4` (two on-device fixes) — with
the DRIFT-5 ([issue #33](https://github.com/jishimwe/SyncPlayer/issues/33)) follow-ups
`71dbbbc` (geometry unit-pins, plan-status flips) and `206012e` (instrumented test re-tracked,
device-green). Built from the canvas artboard "Synthesis: event flip + counted switch"
(`Synthesis.dc.html`, canvas artifact `eae2940e-bcc0-4157-b3dc-eaef2754591f`).

Source of record:

- `app/src/main/java/com/jpishimwe/syncplayer/ui/home/tabs/HistoryTabScreen.kt` — the
  `HistoryTabScreen` forwarder and the stateless `HistoryTabScreenContent`
- `app/src/main/java/com/jpishimwe/syncplayer/ui/home/tabs/HistoryHeroGround.kt` — the event-flip
  mosaic, its `newPlayLanded` signal, and the per-cell fallback
- `app/src/main/java/com/jpishimwe/syncplayer/ui/home/tabs/HistorySeamHeader.kt` — the counted
  facet switch and the `HistoryFacet` enum
- `app/src/main/java/com/jpishimwe/syncplayer/ui/shared/DetailSeam.kt` — the seam machinery, shared
  verbatim with Album / Artist / Playlist detail
- `app/src/main/java/com/jpishimwe/syncplayer/ui/shared/EmptyNameGround.kt` — the coverless-ground
  fallback, shared with the three detail screens (DEBT-2)
- `app/src/test/java/com/jpishimwe/syncplayer/ui/home/tabs/HistoryHeroGroundTest.kt` — the
  `newPlayLanded` signal and the mosaic cell-fraction pins
- `app/src/androidTest/java/com/jpishimwe/syncplayer/ui/home/tabs/HistoryTabScreenContentTest.kt`
  — behavioural coverage of the panel below the seam

---

## What this was

History's previous layout was three always-visible, independently-expandable collapsible sections
(songs, albums, artists), every one defaulting to `expanded = true`. It was overwhelming on first
open and empty when collapsed, and its `albumSongs` / `artistSongs` filtering ran inside
`stickyHeader` lambdas, recomputing on every recomposition. The superseded
[[history-tab-refactor-plan]] proposed a "preview-first" fix — collapsed sections showing a subset.
That whole layout was instead dropped during the screen-refinement effort.

Twelve hero/pivot directions (H1–H12) were drawn on a canvas, narrowed to four (H2, H6, H9, H10),
then synthesised into one. The chosen screen carries the **same I+H structure** already shipped by
Album, Artist and Playlist detail — a fixed cover-mosaic ground, an opaque panel riding up over it
on a travelling 2dp accent seam — and adds two ideas, one from each of two of the four:

- **The hero flips on real plays, not a timer** (from the event-driven direction).
- **The header states the active facet honestly, in its own title** (from H2's counted switch).

---

## What shipped

### The screen split

`HistoryTabScreen` is a thin `MetadataUiState.Loaded` forwarder onto the stateless
`HistoryTabScreenContent`, matching `SongsTabScreen`. The screen shipped in `9074c71` without this
`FooScreen` / `FooScreenContent` split — every other screen has it — and it was extracted under
DRIFT-5 so the content is drivable from an instrumented test. `HistoryTabScreenContent` takes the
three already-collected lists (`recentlyPlayed`, `recentlyPlayedAlbums`, `recentlyPlayedArtists`),
the current-playback ids, the row callbacks, and `isActivePage`.

### The hero mosaic — `HistoryHeroGround`

Three fixed panels of real covers, drawn at the arrival-seam height, cell A leading:

| Cell | Drawn size (of a 360×248 hero) | Fraction constant |
|------|-------------------------------|-------------------|
| **A** — leads, full hero height, the only cell that flips | 216 × 248 | `CELL_A_WIDTH_FRACTION = 216/360 = 0.600` |
| **B** — top right | 144 × 150 | `CELL_B_HEIGHT_FRACTION = 150/248 ≈ 0.605` |
| **C** — bottom right | 144 × 98 | `CELL_C_HEIGHT_FRACTION = 98/248 ≈ 0.395` |

B and C share A's right edge and stack; `CELL_B_HEIGHT_FRACTION + CELL_C_HEIGHT_FRACTION == 1`, so
they fill the hero height exactly. The lead cell divides the width at **0.600** and is **1.500×**
the width — and, since B + C sum the height, the area — of the stacked column. The plan prose's
"twice the other two's combined area" is a rounding of `216·248 = 53,568` against
`144·150 + 144·98 = 35,712`; the build follows `Synthesis.dc.html`'s literal pixels, not the
rounded prose. All three fractions are `internal` (not `private`) so `HistoryHeroGroundTest` can
pin them — the audit re-measured the built lead cell dividing at 864/1440 px and wanted it locked.

**The flip.** A single `Animatable` runs `0 → 180` over `FLIP_DURATION_MS = 900` on
`MotionTokens.EasingStandard`, its Y-rotation halved and swapped about the 90° crossing
(`rotationYFor`), with `cameraDistance = 8f * density`. At the crossing the whole mosaic shifts one
slot: `cellC = cellB`, `cellB = cellA`, `cellA = incoming`. Nothing moves otherwise. The rendering
technique is borrowed from `PlaylistCollageGround`; the **scheduling is not** — there is no
scheduler, no `Random` seed, no interval. `newPlayLanded(previous, current)` compares two emissions
of the flow the screen already collects and returns `true` exactly when the leading song id
changed. `ListeningHistoryDao.getRecentlyPlayed` already orders `ORDER BY MAX(playedAt) DESC`, so a
changed leading id *is* a new play landing past `PlayerRepositoryImpl`'s existing
`min(150_000L, duration * 70 / 100)` threshold — the same moment it already increments the play
count. No new query, no new event bus.

**`isActivePage`** is the pager's own `settledPage == page` signal, threaded down from
`HomeScreenContent`. It gates the *animation* only: the `newPlayLanded` comparison still runs while
another library tab is focused, so a play is never missed — its flip is just suppressed and the
mosaic snaps straight to the new order the next time this composable observes the change. The
platform reduce-motion equivalent (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) snaps the same
way.

### The seam and the counted header

The seam machinery — `DetailSeamState`, `panelBelowSeam`, `scaledFromTopStart`, `SeamThickness`,
the `nestedScrollConnection` — is reused verbatim from `DetailSeam.kt`; it takes two pixel values
and knows nothing about History. What is local is the two fractions those pixels are derived from:

```kotlin
private const val ARRIVAL_SEAM_FRACTION = 272f / 628f   // ≈ 0.433 — panel top on arrival
private const val PINNED_SEAM_FRACTION  = 120f / 628f   // ≈ 0.191 — panel top once pinned
```

Album / Artist / Playlist derive their seam from `0.618` / `0.221` of the **full screen** — their
`BoxWithConstraints` spans status bar to mini player. History's does not: it is one page of
`HomeScreenContent`'s `HorizontalPager`, already below the pivot header and above the mini player.
Applying the shared fractions there measured against an already-smaller viewport and left only
~1.6 rows below the seam on arrival (canvas review finding (A)). The plan re-derives the targets
directly — 272dp arrival (~3.4 rows), 120dp pinned (~6.8 rows) against the 628dp tab body the
artboards were drawn at — expressed as fractions of *this* composable's own `maxHeight` so the same
"fraction of viewport" technique still applies, just calibrated to the smaller viewport. These two
constants stay local for that reason; do not replace them with `DetailSeam.kt`'s shared pair.

Under the seam sits a `SeamThickness` (2dp) rule filled with the semantic accent
(`LocalExtendedColorScheme.current.accentColor.color`), then `HistorySeamHeader`.

`HistorySeamHeader` follows `ArtistSeamHeader`'s **shape** — a `displaySmall` title trading down to
`PINNED_TITLE_SCALE` (17/36 ≈ 0.472) via `scaledFromTopStart` as `collapseFraction` runs 0→1 —
not its content. Header padding: `start` / `end` `Spacing.lg` (16dp), `top` `HeaderTopPadding`
(18dp), `bottom` `HeaderBottomPadding` (12dp), `clipToBounds()`. Two deliberate departures from
`ArtistSeamHeader`, both named in the plan:

- **The title states the active facet, singular and lowercase — `"song"` / `"album"` / `"artist"`
  — never `"history"`.** All three facets are also the library pivot's own tab labels; the
  singular form reads as an axis rather than repeating the pivot verbatim (canvas finding (B)). The
  switch below drops the now-redundant active entry and shows only the **other two**, each counted,
  uppercased, in the shared `MetaLabelLarge` register (13sp, 0.13em, `SemiBold`,
  `onSurfaceVariant`) — `"1 ALBUM · 1 ARTIST"` — via the same `song_count_label` /
  `album_count_label` / `artist_count_label` plurals the library grid uses. Entries are
  `noRippleClickable`; the `·` separator carries `SwitchSeparatorGap` (6dp) horizontal padding.
  The active facet's own count is never shown here — it is already legible as the row count in the
  list below. The switch row sits `TitleToSwitchGap` (16dp) below the title and scales to
  `SWITCH_PINNED_SCALE` (13/19 ≈ 0.684) as the seam pins.
- **The active facet takes no accent colour.** `ArtistSubTab`'s selected label spends the semantic
  accent there; on History that would clone the pivot's own active-tab colour ~120dp below it
  (canvas finding (C)). Because the active facet is never rendered *inside* the switch here, there
  is no "selected" state to colour — only two plain, equally-weighted, tappable entries. Weight and
  contrast only.

There is also **no surviving meta line**. `ArtistSeamHeader` keeps one ("6 albums · 40 songs"),
collapsing it to nothing as the seam pins. The synthesis drops that row entirely rather than
collapsing it — restating "2 songs" next to a switch that already reads "1 album · 1 artist" was
judged redundant, not reinforcing.

### The three facet lists

One facet's list is visible below the seam at a time; `selectedFacet` is a
`rememberSaveable` `HistoryFacet`, defaulting to `Songs`. The list is a single `LazyColumn` whose
bottom `contentPadding` is `rememberMiniPlayerInset(isPlayerVisible = currentSongId != null)` —
`currentSongId` is null exactly when the mini player is absent (`NavGraph.kt` gates it on the same
condition).

| Facet | Layout | Row | Menu actions |
|-------|--------|-----|--------------|
| **Songs** | `itemsIndexed(recentSongs)` | shared `SongItem`; playing when `song.id == currentSongId && isPlaying`; `onSongClick(recentSongs, index)` plays from that row | Play next · Add to queue · Add to playlist · Go to artist · Go to album |
| **Albums** | `recentAlbums.chunked(2)` → one `Row` per pair, `padding(horizontal = Spacing.lg, vertical = Spacing.xs)`, `Arrangement.spacedBy(Spacing.md)`, trailing `Spacer(weight 1f)` on an odd row | shared `LibraryTile` (`Modifier.weight(1f)`), `albumTileSubtitle`; playback state from `currentAlbumId` | Add all to queue · Add all to playlist |
| **Artists** | same `chunked(2)` `Row` layout as Albums | shared `LibraryTile`, `artistTileSubtitle`; playback state from `currentArtistName` | Play all · Shuffle · Add to playlist · Go to artist |

The Albums and Artists facets reuse `LibraryTile` and its menu bodies directly — plain `Row`s, no
`LazyVerticalGrid`, no `LetterHeader`, none of the grid chrome (see [[library-grids-design]] §2,
"Reuse in the History tab").

**One `LazyListState` per facet, not one shared.** Sharing a single state preserved the raw scroll
*offset* across a facet switch, so which rows you landed on was an accident of wherever you had
scrolled before — bad on a screen whose three facets differ wildly in length. Each facet now keeps
its own position (its own top the first time, its own remembered spot on every switch back). This
was one of the two `61626b4` on-device fixes. `ArtistDetailScreen`'s two facets still share one
`LazyListState`; that has never needed fixing there because both its facets are short.

**Derived lists are hoisted once, `remember`-keyed on the source lists** — the artist→songs
membership scan and the `chunked(2)` row splits do not re-run on every 500ms playback-position tick
that recomposes this screen (#63). A name `HashSet` turns the inner membership test into a hash
lookup; order is preserved.

**Rows are not `Modifier.animateItem()`d.** The accepted synthesis asks only for the hero flip and
the seam; per-row enter/exit came from the superseded preview-first plan and was carried over
vestigially in the `9074c71` rebuild. It made History the only list screen in the app with row
animation, and its `fadeInSpec` spring kept the Compose test clock busy forever, hanging every
instrumented test (`db00c30`). Removed from all three row types in `07bed53`.

---

## Empty and fallback states

| State | Treatment |
|-------|-----------|
| **All three facets empty** | `LibraryEmptyState(R.string.empty_history)` — "No listening history yet" — centred in a `Column.fillMaxSize()`, no hero, no seam. This is the one place the title legitimately still reads "history": there is no active facet to name. |
| **History exists but no embedded art anywhere in `recentSongs`** | `EmptyNameGround(name = "history", survivingBandFraction = null)` — a committed flat `surfaceVariant` field with the name as 96sp texture at 0.17 alpha, cleared from the semantics tree. `survivingBandFraction` is `null` because History has no travelling seam *over* its hero, so the type centres on the whole box rather than a surviving band. Shared with the three detail screens' coverless grounds since DEBT-2 (issue #36) folded four near-identical private fallbacks — `HistoryHeroFallback` among them — into `EmptyNameGround`. |
| **One cell's cover fails to decode** (deleted file, revoked permission, corrupt embedded art — a bad-but-non-null `albumArtUri` that `mapNotNull` does not catch) | `SubcomposeAsyncImage`'s `error` slot draws `HistoryHeroCellFallback`: an `onSurfaceVariant`-tinted `Icons.Default.Album` inset with `Spacing.xl` padding over the cell's `surfaceVariant` background. This is the fix for the **"solid black cell"** bug (`61626b4`): plain `AsyncImage` left a failed URI as an unpainted transparent cell, which read as solid black against this screen's near-black background. It reuses `AlbumItem`'s grid-tile disc treatment rather than `EmptyNameGround`'s name-as-texture one — "history" cramped up to three times into small cells did not fit cleanly. |

---

## Accessibility and testing

**Provided today:**

- The hero mosaic carries `clearAndSetSemantics {}` — it is decorative; the covers are named
  everywhere they are actionable (the rows below, the detail screens they navigate to). This is
  why the mosaic geometry is pinned in a **unit** test (`HistoryHeroGroundTest`, the cell
  fractions) and not an instrumented one — a Compose test cannot see the cells, and there is no
  screenshot harness (see [[library-restyle-design]]).
- The facet switch entries are real text nodes (`"1 ALBUM"`, `"1 ARTIST"`) and are tappable via
  `noRippleClickable`; asserted in `HistoryTabScreenContentTest`.
- The shared `SongItem` and `LibraryTile` bring their own name-qualified `contentDescription`s on
  their overflow and play controls.

`HistoryTabScreenContentTest` (5 instrumented cases, device-green on a Galaxy S22 Ultra /
Android 16 per `206012e`, ~1.8s each) drives `HistoryTabScreenContent` with `isActivePage = false`
— the tests are about the panel below the seam, not the mosaic — and covers:

1. `emptyState_showsHistoryTitle` — all facets empty shows "No listening history yet".
2. `songsFacetLeadsByDefault_showsSongRows` — the `rememberSaveable` default is `Songs`, so its
   rows render without interaction.
3. `facetSwitch_countsTheOtherTwoFacetsInCaps` — with `Songs` active, the header title reads
   `"song"` and the switch reads `"1 ALBUM"` / `"1 ARTIST"`; the active facet is never counted.
4. `tappingAlbumEntry_switchesTheListAndRecountsTheSwitch` — tapping `"1 ALBUM"` swaps the list to
   albums and re-counts the switch around the new active facet (`"2 SONGS"` joins, `"album"`
   leaves).
5. `clickingSong_passesItsRowIndex` — `onSongClick` receives the tapped row's own index
   (`recentlyPlayed` is already newest-first and the list walks it in that order).

**Deliberate limitations:**

- **The device COMPARE against `Synthesis.dc.html` has never run** — the workflow's final gate,
  still open for this screen (the same gate the Now Playing 2A and mini-player DF1 landings left
  open). It is blocked on the artboard, which is not in the repo (see below).
- **Light theme is undesigned** here as everywhere in the screen-refinement effort.
- **`animateItem()`'s absence is a real regression from the drawn intent's spirit** only if a
  future spike decides rows *should* animate — it would need a spec that does not hang the test
  clock.

---

## Deviations from the plan and the drawing — all deliberate

| Deviation | Why |
|-----------|-----|
| **Hero lead cell is 1.500× the stacked column, not "twice"** | Built to `Synthesis.dc.html`'s literal pixels (216×248 vs 144×150 + 144×98); the plan prose's "twice … combined area" was a rounding. Pinned by `HistoryHeroGroundTest`. |
| **No straddling play / shuffle block** | None of the four narrowed directions (H2, H6, H9, H10) drew one for History; only a fifth, dropped variant did, for unrelated reasons. The old per-section shuffle / play-all is dropped, not carried forward — a real behaviour change, flagged in the spike report. Tapping a row still plays it. |
| **Seam fractions re-derived (`272/628`, `120/628`)** | History's `BoxWithConstraints` sits inside the pager, not edge-to-edge, so Album/Artist's `0.618` / `0.221` measured against the wrong viewport. The seam machinery itself is still shared. |
| **`HistorySeamHeader` written local, not shared with `ArtistSeamHeader`** | Matches Album / Artist / Playlist's own precedent of duplicating this trio rather than extracting it early. The `*GroundFallback` / seam-header extraction question stays deliberately deferred (see [[artist-detail-plan]], [[playlist-detail-plan]]). |
| **`HistoryHeroCellFallback` and the coverless `EmptyNameGround` path added** | For states no mockup draws, following Album/Artist's missing-cover precedent. Both surfaced only against real embedded/Deezer covers, not the canvas's CSS stand-ins. |
| **VIS-47 (#61) simplification** | `rememberDetailSeamState` now wraps its gate in `rememberUpdatedState`, so History passes `{ lazyListState.canScrollForward }` plainly — its earlier nine-line stale-lambda workaround is gone. |
| **VIS-11 token fold** | The counted switch carried its own near-copy meta label (0.14em / `Medium`) before VIS-11; folded into the shared `MetaLabelLarge` token (0.13em / `SemiBold`). |

The three open questions the spike was to answer, from the on-device pass in `61626b4`:

- **The flip reads at device speed** and the `settledPage` gate holds — no flip fired while another
  library tab was focused.
- **The two-entry switch reads as tappable** without a third active entry beside it for contrast;
  switching also resets that facet's own scroll position (the per-facet `LazyListState` fix).
- **The mosaic reads as intentional at the honest 2/1/1 state** once real covers replace the CSS
  stand-ins — after the black-cell fallback fix.

---

## What is still open (DRIFT-5, issue #33)

- **`.design/history/Synthesis.dc.html` is not in the repository.** It exists only inside canvas
  artifact `eae2940e-bcc0-4157-b3dc-eaef2754591f` and has never been exported to disk — an
  exhaustive search of the working tree, every git object on every branch, and the local machine
  found no copy. `.design/.gitignore` excludes only the large seeded HTML payloads, so the
  `.dc.html` source is meant to be tracked once someone with canvas access exports it; that is a
  one-line `git add` for whoever does. Every other refined screen's artboards are committed under
  `.design/`.
- **The device COMPARE against that drawing has never run** — blocked on the artboard above.
- **Light theme** for this screen is undesigned.
