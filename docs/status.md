---
type: overview
tags:
  - type/overview
---

# SyncPlayer — Current Status

The full working record. `CLAUDE.md` carries only the snapshot; everything below is the detail
behind it — what shipped, what is still open, and why decisions went the way they did.

**Last updated**: 2026-09-03 — GRID-4 closed

---

## Now

- **Phase**: Post-Phase 7. Phases 1–7, the UI redesign, Android Auto, the widget and CI/CD are all
  complete. Phase 8 (external integrations) is still the next *feature* phase.
- **Focus**: **Screen refinement** — the successor the library restyle handed off. Prototype each
  screen in a design canvas, decide, spike it in a worktree, then COMPARE the build against the
  drawing. The workflow is in [[screen-refinement-prompt]] and **it is not optional**.
- **Next screen**: **Settings**.

---

## Screen refinement — what has shipped

| Screen | Direction | Plan | Landed on `main` | Commits |
|--------|-----------|------|------------------|---------|
| Album detail | I+H | [[album-detail-plan]] | merged | `f336879`…`6285d02` |
| Artist detail | I+H | [[artist-detail-plan]] | merged | (same range) |
| Playlist detail | 2 — "Living Collage" | [[playlist-detail-plan]] | 2026-08-28 | 13 code commits `04709f4`…`e14617c` |
| History tab | "Synthesis" — event-flip hero + counted switch | [[history-tab-plan]] | 2026-08-29 | `9074c71` rebuild, `61626b4` fixes |
| Now Playing | 2A — "cover as ground" | [[now-playing-plan]] | 2026-08-30 | 3 code commits `4703459`…`33905f3` |
| Mini player | DF1 — "the line between now and next" | [[mini-player-plan]] | 2026-08-30 | 4 code commits `4f1d25f`…`40dadfd`, docs `1638349` |
| Queue sheet | B — "opaque sectioned sheet" | [[queue-redesign-plan]] | 2026-08-31 | `16137a6` plan+canvas, `d0563e4` rebuild, `e71b435` COMPARE fix |
| Library grids | GRID-3 — one `LibraryTile` | [[library-grids-design]] | 2026-09-01 | 3 commits, then `449dcfb` design doc, `bbcde28` shared element, `001f498` uncropped fix |
| Settings | — | — | not started | — |

Every spike branch and worktree listed above is gone: `spike/album-detail-*`,
`spike/artist-detail-ih`, `spike/playlist-detail-collage`, `spike/now-playing-2a`,
`spike/mini-player-df1`, `spike/queue-redesign-b`.

### Now Playing — 2A "cover as ground"

The cover becomes the ground of the screen. The heart was removed here (see the `Rating.FAVORITE`
defect below, which the spike deliberately left untouched).

### Mini player — DF1 "the line between now and next"

F's now/next two-band strip carrying D's full-bleed cover; the seek bar is the swatch-filled 3dp
rule *between* the two bands. Full-bleed 80dp cover, 48dp NOW band / 3dp swatch seam / 29dp NEXT
band that opens the queue. No skip-previous. Missing art falls back to the disc.

It moves the mini-player progress indicator **off** the semantic accent and onto the cover's
Palette swatch — a deliberate override of the standing decision that sanctions accent there, taken
to match 2A.

### Queue sheet — B "opaque sectioned sheet"

The translucent `frostedGlassSurface` sheet — the last frosted surface in the app — became an
opaque cover-sampled panel with HISTORY / now-playing / UP-NEXT bands. `syncQueueState()` already
carried played items, so the split is pure UI.

- `QUEUE` / `N UP NEXT · M MIN` header with a `CLEAR` text action.
- Collapsed `HISTORY` band that expands; reorderable `UP NEXT`.
- Accent-free now-playing row on `skin.cell` with a 3dp swatch seek-rule.
- Adds `SongItem.playingTitleUsesAccent` (default `true`; the queue passes `false` to keep accent
  off the player, matching 2A and DF1).
- `QueueSheet.kt` split into `QueueSheet` / `QueueSheetSections` / `QueueSheetHelpers`.

### History tab — "Synthesis"

The same I+H fixed-hero / travelling-seam structure as the detail screens, carried to a library
tab. Shipped 2026-08-29; `HistoryTabScreenContent` and its test were added 2026-08-31 under
DRIFT-5.

### Library grids — GRID-3, one `LibraryTile`

Unified for artists **and** albums: a square, uncropped cover with overflow top-end and play
bottom-end, and the name + subtitle in a caption **below** the art, on the list background.

- **Direction G ("name as ground") was spiked first and dropped at device COMPARE** — type over a
  per-cover contrast-computed scrim proved unreadable over busy or bright covers. Its own artboard
  put both controls at the top corners while the shipped prose put play at the bottom, which is
  what actually collided with the two-line name. Its plan is `superseded`.
- `scrimAlphaForContrast` was removed with it. Kept in `ContrastUtils.kt`: `relativeLuminance`,
  `contrastRatio`, `seamFillForContrast` — still used by the mini-player seam.
- Fluid `GridCells.Fixed(2)` geometry (12dp gutters, per-column 16dp outer margin) fixes the
  right-spine defect.
- `OverlayIconButton` squared **and** its scrim darkened with a white glyph. It was
  `onSurfaceVariant` grey on a 0.45 veil, which read as a rendering artifact on real covers.
- `CircularArtistImage`, `ArtistItem` and `AlbumGridItem` retired.
- A first Gemini-agent pass was reset for not compiling and for rewriting `MiniPlayer.kt` and
  `HistoryTabScreen.kt` well beyond scope; the work was then reworked again after device COMPARE
  rejected Direction G.
- GRID-3 (issue #29) **closed 2026-09-02**: `library-grids-design.md` written (`449dcfb`,
  `status: implemented`) and the grid→detail shared-element transition restored (`bbcde28`) —
  `LibraryTile` gained optional `sharedElementKey` / `sharedTransitionScope` /
  `animatedVisibilityScope` params that `ArtistsTabScreen` and `AlbumsTabScreen` thread through.

---

## Shared-primitive extraction

Being worked down deliberately.

- `ContrastUtils.kt` extracted from `MiniPlayer.kt` — `relativeLuminance`, `contrastRatio`,
  `seamFillForContrast`.
- `rememberCoverSwatch` is shared by Now Playing, the mini player, the queue sheet and the library
  grids.
- **DEBT-2 (issue #36) merged to `main`** — 3 code commits (`546b22f`…`52b90fe`) plus docs
  `23523c5`:
  - a shared `ui/components/LetterHeader` that owns the 16dp spine (both library grids reworked to
    carry their tile margin per-column, so a full-span header no longer double-insets);
  - the seam constants (fractions, block/corner dims, scrim alpha) moved into `DetailSeam.kt` and
    pinned by `DetailSeamConstantsTest`;
  - the four `*GroundFallback` copies unified into `ui/shared/EmptyNameGround` (History passes
    `survivingBandFraction = null`, having no seam over its hero).
- **Remaining known duplication**: `rotationYFor` in `HistoryHeroGround.kt` and
  `PlaylistCollageGround.kt`.

---

## Open gates and follow-ups

| Item | What is open |
|------|--------------|
| Now Playing 2A | Instrumented suite never device-run |
| History tab | COMPARE-against-the-drawing pass never device-run |
| Queue sheet | Component COMPARE device-run; full instrumented suite not |
| Mini player | `MiniPlayerBarTest` 31/31 device-run; the 2 DRIFT-4 touch-target cases (→33) not |
| DEBT-2 | Not device-verified: grid COMPARE on the two library tabs, and the four coverless grounds |
| DRIFT-5 | `.design/history/Synthesis.dc.html` still to be committed (pending export from the canvas artifact) |
| GRID-5 (#41) | Fix landed; device COMPARE of a non-square cover in the grid still pending |

**GRID-4 (#40) is closed** (`9247959`, 2026-09-03) — `LibraryTile`'s `MoreVert`
`OverlayIconButton` drew unconditionally, so a null `menuContent` left a live-looking 48dp tap
target in the cover's top-end corner that set `menuExpanded` with no `DropdownMenu` behind it (a
latent bug — all four callers pass `menuContent`, so it was never on screen). The button is now
gated on `menuContent != null`, and the button + menu moved into a private `TileOverflowMenu` that
owns the `expanded` state, clearing the `var menuExpanded` that sat wedged between the `AsyncImage`
and the overlay `Box`. `LibraryTileTest` gained two cases — the null path draws no button, the
non-null path opens the menu and fires an item — bringing it to 10, all device-run on the S22
Ultra / Android 16. Four offline gates green. The DEBT-2 caption-padding note in the issue was left
as-is: spine alignment is deliberately the caller's job.

**GRID-6 (#42) is closed** (2026-09-02) — the grid scaffold copy-pasted into `ArtistsTabScreen`
and `AlbumsTabScreen` (fixed columns, 12dp gutters, `MiniPlayerPeek` pad, sticky `LetterHeader`
runs + empty-to-flat fallback, per-column 16dp spine inset, the `"letter_header"` content type —
~60 lines each) moved into a shared `ui/components/LibraryGrid.kt`: a `LibraryGrid(items,
itemKey, letterRuns) { item, tileModifier -> … }` composable plus `LibraryEmptyState` and the
`artistTileSubtitle` / `albumTileSubtitle` builders. Each tab keeps only its `tile` body and its
`rememberXLetterRuns` mapping. `GRID_COLUMNS = 2` is now one constant (`index % 2` and the spine
inset both read it). Both "also seen" items folded in: the hand-concatenated `pluralStringResource`
subtitles (Artists, Albums **and** both History facets) now call the shared builders, and
`ArtistsTabScreen`'s per-tile `songs.filter { it.artist == … }` (O(artists × songs)) is replaced
by `LibraryUiState.Loaded.songsByArtist`, a `by lazy` `groupBy` built once from the same filtered
`songs`. 324 unit tests unchanged; four offline gates green. `LibraryTileTest` is now device-run
(GRID-4, 2026-09-03); the grid COMPARE on both tabs remains the standing post-merge gate.
`HistoryTabScreen`'s own per-tile `artistSongs.filter` was left as-is — different, bounded
(recent-only) list.

**GRID-5 (#41) is closed** (`001f498`, 2026-09-02) — `ContentScale.Crop` centre-cropped non-square
art, contradicting the "square, uncropped cover" the GRID-3 docs promised. Now `ContentScale.Fit`;
non-square art letterboxes onto the cover Box's existing `surfaceContainer` ground. The KDoc and
`library-grids-design.md` were reconciled to match. Four offline gates green. Not yet device-run:
a COMPARE of a non-square cover in the Albums/Artists grid — no test can see `contentScale`.

The instrumented suite is **not** fully device-run post-merge — component runs only.

---

## Tests

**324 unit tests passing**, verified with
`assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest` (DEBT-2 on its branch,
earlier gains post-merge on `main`).

| Delta | Source |
|-------|--------|
| 318→324 | `ContrastUtilsTest` — `relativeLuminance` / `contrastRatio` / `seamFillForContrast` cases moved out of `MiniPlayer.kt`. `scrimAlphaForContrast` and its 4 cases were added for Direction G's scrim, then removed with it |
| 315→318 | Three DRIFT-5 assertions in `HistoryHeroGroundTest` pinning the hero-mosaic cell fractions against `Synthesis.dc.html` — lead-cell width divide 0.600, A:BC width ratio 1.500, the two stacked cells summing to the full hero height |
| 313→315 | Two DRIFT-4 assertions in `DetailSeamConstantsTest` — the pinned action block clears 48dp in every state, and its bottom still lands on the seam |
| 310→313 | `DetailSeamConstantsTest`'s original three assertions pinning the shared seam fractions and `GROUND_SURVIVING_BAND_FRACTION` |
| 307→310 | `SongMediaItemTest` — the DEF-2 `toMediaItem` / `toSong` round trip |
| 297→307 | `QueueSheetHelpersTest` — `upNextTotalMillis` / `upNextHasUnknownDuration` / `queueMinutes` |

**Instrumented**, by spike:

- `LibraryTileTest` — 10 cases, 10/10 device-run on the S22 Ultra / Android 16 (square cover,
  caption, playing/paused/none, play control, and the two GRID-4 menu cases — no button when
  `menuContent` is null, button opens the menu and an item fires when it is not).
- `MiniPlayerBarTest` — 31 cases, all dimensional or behavioural, 31/31 on a Galaxy S22 Ultra,
  plus 2 for DRIFT-4's 48dp transport hit targets (not device-run).
- `PlaylistCollageTest` (`visibleGroundFraction` / `eligibleCells` / `collageParallax` /
  `rotationYFor`), `PlaylistCollageSchedulerTest`, and the 7-case
  `PlaylistDetailScreenContentTest`.
- `NowPlayingScreenContentTest` — rewritten to 22 cases by the 2A spike.
- `SongMediaItemInstrumentedTest` — 2/2 on a Galaxy S22 Ultra / Android 16 (the extras-backed
  fields).
- `HistoryTabScreenContentTest` — 5 cases in `ui/home/tabs/`. It compiles under
  `assembleDebugAndroidTest` but hangs `waitForIdle()` on `HistoryHeroGround`'s animation and
  wedges the instrumented run, so it is **deliberately un-tracked** and is not part of any gate.

---

## Known defects

None fixed. Each wants its own commit.

1. **Duplicate albums** — the same album listed twice with disagreeing counts. The worst of the
   three; it makes the library look broken.
2. **Disc-encoded track numbers** — `MediaStoreScanner.kt:100` stores MediaStore's `TRACK` value
   raw (`disc * 1000 + track`). Needs a disc field and a rescan.
3. **Favourite collides with five stars** — `Rating.FAVORITE` and five stars are the same enum
   value, so a favourite cannot be rated anything else. Left untouched by the Now Playing 2A
   spike, which removed the heart (see [[now-playing-plan]]).

### Fixed

- **Empty playlist rendered nothing** — fixed in the Living Collage spike, Wave B2.
- **Mini player's missing-art gap** — fixed in the DF1 spike; falls back to `Icons.Default.Album`
  like the song rows.
- **Queue-sheet opacity** — fixed by the Direction B rebuild; the sheet is an opaque cover-sampled
  panel, no `frostedGlassSurface`.
- **Artist detail's dead album-row navigation** (DEF-1, issue #24) — `NavGraph.kt` now passes a
  real `onNavigateToAlbumDetail` to `ArtistDetailScreen`, and the parameter's no-op default was
  removed so a future omission is a compile error.
- **Every queue row reading `0:00`** (DEF-2, issue #25) — `Song.toMediaItem()` wrote only four
  `MediaMetadata` fields, so the `MediaController` round trip in `syncQueueState()` zeroed
  `duration`, `albumArtist`, `trackNumber`, `year`, `albumId`, `contentUri` and `dateAdded`. It
  now sets the metadata-backed fields and carries `albumId` / `dateAdded` / `contentUri` through
  `MediaMetadata` extras, guarded by `SongMediaItemTest` and `SongMediaItemInstrumentedTest`.
  This is **not** the `MediaStoreScanner` disc-`TRACK` bug above — that one is about track numbers
  and still stands. An earlier note pinning the queue's `0:00` on it was wrong.

---

## Deliberate limitations

Three, all documented and all accepted:

1. **Light theme is undesigned** — explicitly excluded from scope.
2. **No test in the suite can see a restyle** — icons never reach the semantics tree, so an
   inverted play/pause glyph shipped and survived undetected. A screenshot harness is proposed in
   [[library-restyle-design]] but not built.
3. **The mini-player NEXT band is a ~29dp disclosure target** — the most it can take inside a fixed
   80dp bar that also seats a 48dp NOW band and the 3dp seam. It relies on the navigation-bar inset
   carrying its `onClick` to reach 48dp, which holds on gesture nav but falls a few dp short on
   3-button nav (DRIFT-4, issue #32).

Proportions throughout are verified on one 450dp phone against a ~640dp design.

---

## Design canvases

Every refined screen keeps its direction canvas under `.design/<screen>/` — `.dc.html` artboards
plus `canvas.json`; seeded HTML payloads are gitignored.

- All committed, including `.design/now-playing/` (2A was picked from `I2A.dc.html`) after DRIFT-6
  (issue #34).
- **`.design/history/` (`Synthesis.dc.html`) is still missing** — it lives only in the canvas
  artifact and needs exporting (DRIFT-5, issue #33).
- **Seeded but undecided, with no plan doc and no spike**: `.design/icons/` (six in-app
  iconography directions) and `.design/logo/` (four in-app logo metaphors — *not* the launcher
  icon). Pick one and write a plan before either goes further.

---

## Recently closed

- **DRIFT-5 (issue #33)** — History shipped without the `FooScreen` / `FooScreenContent` split, an
  instrumented test, or its committed artboard. `HistoryTabScreenContent` was extracted
  (`HistoryTabScreen` is now a thin `MetadataUiState.Loaded` forwarder, like `SongsTabScreen`);
  `HistoryTabScreenContentTest` added (5 instrumented cases — empty state, default Songs facet,
  counted caps switch, facet switch + re-count, row-click index — compiled, **not device-run**,
  the S22 Ultra is secure-locked); `HistoryHeroGroundTest` gained 3 unit cases pinning the mosaic
  geometry, with `CELL_A_WIDTH_FRACTION` and friends made `internal` — lead-cell divide 0.600,
  A:BC width ratio 1.500, *not* the plan prose's "2×". `history-tab-plan.md` flipped to
  `status: implemented` with a What-shipped section; the stale `history-tab-refactor/` plan marked
  `status: superseded`. `Synthesis.dc.html` still to be committed.
- **DRIFT-4 (issue #32)** — the mini-player transport controls and the detail screens' pinned
  action block grew to 48dp touch targets, drawn glyphs unchanged. Play/pause and skip-next wrap
  40dp of art in a 48dp `.size` hit box; the mini-player band split went 50/3/27 → 48/3/29 to seat
  them; `BlockHeightPinned` and `BlockTopAboveSeam` went 40 → 48 (bottom still on the seam, so it
  still clears the first track row). `MiniPlayerBarTest` +2 touch-target cases,
  `DetailSeamConstantsTest` +2. `mini-player-plan.md` corrected: the minimum is 48dp, not the iOS
  44dp, and band + inset still falls a few dp short on 3-button nav — the residual a fixed 80dp bar
  forces on a disclosure target.

---

## Before screen refinement

The [[library-restyle-plan]] plan (Direction E) is **COMPLETE** — all seven waves landed
2026-08-23 to 2026-08-26 in 37 code commits (`be06af7`…`abc8dd3`). See [[library-restyle-design]].

What it shipped: a square flat library on a 16dp spine — corrected pivot, sync status line,
restyled song row with play count and rating, inline filter strip, sticky letter headers, squared
album and artist tiles. The alphabet rail, sort bar and docked search were all retired, and
sorting became locale-aware.
