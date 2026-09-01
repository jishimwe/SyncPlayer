# SyncPlayer

Local audio player for Android that syncs metadata (play counts, playlists, favorites) across devices and across music players (MusicBee, YouTube Music) via a plugin architecture.

## Quick Reference

**Before starting work, read the relevant docs:**
- 🏗️ **New feature?** → Read [[process]] first
- 📦 **Adding dependencies?** → Read [[dependencies]] first
- 💻 **Writing code?** → Reference [[style-guide]] and [[coding-guidelines]]
- 🏛️ **Architecture questions?** → Read [[architecture]]

## Project Essentials

- **Package**: `com.jpishimwe.syncplayer`
- **Min SDK**: 34 | **Target SDK**: 36
- **Language**: Kotlin 2.2.10 (bundled by AGP 9)
- **UI**: Jetpack Compose + Material 3
- **Architecture**: MVVM, single Activity
- **Build**: AGP 9.0.1, Gradle 9.1.0, Kotlin DSL

## Core Tech Stack

| Category   | Library                      | Version                 |
|------------|------------------------------|-------------------------|
| DI         | Hilt                         | 2.59                    |
| DB         | Room                         | 2.7.1                   |
| KSP        | KSP                          | 2.3.5                   |
| Images     | Coil                         | 3.1.0                   |
| Navigation | Navigation Compose           | 2.9.0                   |
| Playback   | Media3 (ExoPlayer + Session) | 1.9.2                   |
| Sync       | Firebase Auth + Firestore    | BOM 34.10.0             |
| Widgets    | Glance                       | 1.1.1                   |
| Tests      | JUnit 5 + Turbine + MockK    | 5.11.4 / 1.2.1 / 1.14.9 |

**See `docs/dependencies.md` for full stack details and AGP 9 compatibility notes.**

## Build Commands

This is a Kotlin/Android music player project. When making UI or animation changes, always verify with a clean build (`./gradlew assembleDebug`) before reporting success.

```bash
.\gradlew.bat assembleDebug        # Build debug APK
.\gradlew.bat test                 # Unit tests
.\gradlew.bat connectedAndroidTest # Instrumented tests
.\gradlew.bat --stop               # Kill daemons (file locks)
```

## Project Structure

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/             # Screens, composables, ViewModels
│   ├── theme/      # Color, Theme, Type (pure theme definitions)
│   ├── effect/     # Visual effects (BlurredBackground, GlassEffect, Modifiers)
│   ├── components/ # Reusable UI components
│   ├── shared/     # Shared ViewModels (Library, Metadata) and detail components
│   ├── albumdetail/  # Album detail screen
│   ├── artistdetail/ # Artist detail screen
│   ├── widget/     # Glance home screen widget
│   └── <feature>/  # Feature packages (home, player, playlists, settings, navigation)
├── service/        # PlaybackService, AudioFocusHandler, MediaBrowseTree
├── util/           # Non-UI utilities (DurationFormatter, PermissionHandler)
├── data/           # Repositories, local DB, sync
│   ├── local/      # Room database, DAOs, entities
│   └── sync/       # Firebase Auth, Firestore, conflict resolution, orchestrator
├── model/          # Data classes (Song, Album, Artist, PlaybackState)
└── di/             # Hilt modules
```

## Quick Guidelines

### Naming
- Composables: `PascalCase` (e.g., `LibraryScreen`)
- ViewModels: `FeatureViewModel` (e.g., `LibraryViewModel`)
- Repositories: `FeatureRepository` (e.g., `SongRepository`)
- State: `FeatureUiState` (e.g., `LibraryUiState`)

### Patterns
- **State hoisting**: ViewModels own state, composables receive it
- **Testable composables**: Every `FooScreen()` needs `FooScreenContent()` for testing
- **StateFlow over LiveData**: Always use `StateFlow` for reactive state
- **Sealed interfaces**: For state variants and events

### File Organization
- One top-level composable per file
- ViewModels in same package as screen
- Max 300 lines per file

**See `docs/style-guide.md` for complete coding standards.**

## Commit Format

```
<type>(<scope>): <subject>

<body>
```

**Types**: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `build`  
**Scopes**: `library`, `playback`, `playlists`, `metadata`, `sync`, `ui`, `db`, `nav`, `settings`

**Examples:**
```
feat(library): add artist filtering to song list
fix(playback): prevent crash on missing audio file
docs(library): add album view feature plan
```

## Documentation Structure

```
CLAUDE.md              # This file
docs/
├── process.md         # Implementation workflow
├── architecture.md    # MVVM pattern details
├── dependencies.md    # Tech stack & compatibility
├── style-guide.md     # Coding conventions (project-specific)
├── coding-guidelines.md # Official Android/Compose/Kotlin guidelines
└── features/
    └── <feature-name>/
        ├── <feature-name>-plan.md    # Before implementation
        └── <feature-name>-design.md  # After implementation
```

### Obsidian Doc Format

All docs (except `CLAUDE.md`) must start with YAML frontmatter. Use the correct `type` for each file:

**Guide / reference docs** (`docs/*.md`):
```yaml
---
type: guide          # or: reference, overview, home
tags:
  - type/guide
---
```

**Feature plan / design docs** (`docs/features/<name>/*.md`):
```yaml
---
type: plan           # or: design
feature: <feature-name>
status: planned      # planned | in-progress | complete | implemented
tags:
  - type/plan
  - status/planned
  - feature/<feature-name>
---
```

Cross-references inside docs:
- **`.md` files** → use `[[wikilinks]]` (filename without extension). Obsidian resolves these; Claude reads by real path.
- **Non-`.md` files** (`.kt`, `.toml`, `.kts`, etc.) → use backtick inline code (e.g., `` `app/build.gradle.kts` ``). Obsidian cannot open non-markdown files via wikilinks.

## AI Instructions

### Start Here

1. **Clarify first**: If request is ambiguous, ask questions before proceeding
2. **Read relevant docs**: Check the list at the top for what to read
3. **Follow the process**: See `docs/process.md` for step-by-step workflow

### Key Principles

- **Read before changing**: Always examine existing code first
- **Incremental builds**: Build after each layer (deps → models → VM → UI → tests)
- **Explain as you go**: Before each layer, briefly explain what and why
- **Stay focused**: No drive-by refactors, only requested changes
- **Use version catalog**: Never hardcode dependency versions

### When to Stop and Ask

- Request is ambiguous or has multiple valid interpretations
- Multiple approaches exist (present options with trade-offs)
- Design decision will significantly affect future features
- Unsure about scope boundaries

### Quality Checklist

Before marking any work complete:
- ✅ `assembleDebug` succeeds
- ✅ `test` passes
- ✅ Follows naming conventions
- ✅ Testable composable pattern used
- ✅ No hardcoded strings
- ✅ Design doc complete (if applicable)

## Current Status

- **Phase**: Post-Phase 7 (phases 1–7, UI redesign, Android Auto, widget, CI/CD all complete)
- **Focus**: **Screen refinement**, the successor the library restyle handed off. Prototype each
  screen in a design canvas, decide, spike it in a worktree, then compare the build against the
  drawing — the workflow is in [[screen-refinement-prompt]] and it is not optional.
  **Album, Artist AND Playlist detail are all spiked, accepted, and merged to `main`.** Album +
  Artist are Direction I+H ([[album-detail-plan]], [[artist-detail-plan]], `f336879`…`6285d02`).
  **Playlist detail is Direction 2 "Living Collage"** ([[playlist-detail-plan]]) — rebased onto
  main and fast-forwarded 2026-08-28, 13 code commits (`04709f4`…`e14617c`); the
  `spike/playlist-detail-collage`, `spike/album-detail-*` and `spike/artist-detail-ih` branches
  and worktrees are all gone. **Now Playing is Direction 2A "cover as ground"**
  ([[now-playing-plan]]) — fast-forwarded onto main 2026-08-30, 3 code commits
  (`4703459`…`33905f3`); `spike/now-playing-2a` and its worktree are gone. Its instrumented suite
  was NOT device-run — that gate is open. **The mini player is Direction DF1 "the line between now
  and next"** ([[mini-player-plan]]) — F's now/next two-band strip with D's full-bleed cover, the
  seek bar the swatch-filled 3dp rule between the bands; fast-forwarded onto main 2026-08-30, 4
  code commits (`4f1d25f`…`40dadfd`) plus docs `1638349`, `spike/mini-player-df1` and its worktree
  gone. `MiniPlayerBarTest` 31/31 device-run; full instrumented suite not. It moves the
  mini-player progress indicator OFF the semantic accent onto the cover's Palette swatch — a
  deliberate override of the standing decision that sanctions accent there, to match 2A. **The
  Library grids are one `LibraryTile` (GRID-3, [[library-grids-plan]], superseded)** -- unified
  for artists AND albums: a square, uncropped cover with overflow top-end / play bottom-end, and
  the name + subtitle in a caption **below** the art on the list background. Direction G ("name
  as ground", type over a per-cover contrast-computed scrim) was spiked first and **dropped at
  device COMPARE** — unreadable over busy/bright covers, and its own artboard put both controls
  at the top corners while the shipped prose put play at the bottom, which is what actually
  collided with the two-line name. `scrimAlphaForContrast` removed with it (kept:
  `relativeLuminance` / `contrastRatio` / `seamFillForContrast` in `ContrastUtils.kt`, still used
  by the mini-player seam). Fluid `GridCells.Fixed(2)` geometry (12dp gutters, per-column 16dp
  outer margin) fixes the right-spine defect; `OverlayIconButton` squared AND its scrim darkened
  with a white glyph (was `onSurfaceVariant` grey on a 0.45 veil — read as a rendering artifact on
  real covers); `CircularArtistImage`, `ArtistItem` and `AlbumGridItem` retired. Landed on main
  2026-09-01 in three commits after a first Gemini-agent pass was reset for not compiling and
  rewriting `MiniPlayer.kt`/`HistoryTabScreen.kt` well beyond scope, then reworked once more after
  device COMPARE rejected Direction G. **All four offline gates green (324 unit); device COMPARE
  now run on both tabs — Artists and Albums confirmed square, uncropped, readable, controls
  visible.** Still open: no `library-grids-design.md` yet, the plan's `status: implemented` flip,
  and the grid→detail shared-element transition (`ArtistItem`/`AlbumGridItem` threaded
  `sharedTransitionScope`/`animatedVisibilityScope`; `LibraryTile` has no such hooks, so both tab
  screens now pass those params nowhere — a real regression, not yet decided on). **The Queue
  sheet is Direction B
  "opaque sectioned sheet"** ([[queue-redesign-plan]]) —
  fast-forwarded onto main 2026-08-31, 3 commits (`16137a6` plan+canvas, `d0563e4` rebuild,
  `e71b435` COMPARE fix); `spike/queue-redesign-b` and its worktree gone. The translucent
  `frostedGlassSurface` sheet — the last frosted surface in the app — becomes an opaque
  cover-sampled panel with HISTORY / now-playing / UP-NEXT bands; `syncQueueState()` already
  carries played items so the split is pure UI. Adds `SongItem.playingTitleUsesAccent` (default
  true; the queue passes false to keep accent off the player, matching 2A/DF1). Component
  COMPARE device-run, full instrumented suite not. **The History tab is Direction "Synthesis"
  (event-flip hero + counted switch)** ([[history-tab-plan]]) — the same I+H fixed-hero/travelling-seam
  structure as the detail screens, carried to the library tab; shipped on `main` 2026-08-29 in
  `9074c71` (rebuild) + `61626b4` (two on-device fixes), plan flipped to `implemented` and
  `HistoryTabScreenContent` + `HistoryTabScreenContentTest` added 2026-08-31 (DRIFT-5, issue #33).
  Its COMPARE-against-the-drawing pass was never device-run — that gate is open, and
  `.design/history/Synthesis.dc.html` still needs committing. **Settings is next.** **The
  shared-primitive extraction backlog is being worked down:** `ContrastUtils.kt` extracted from
  `MiniPlayer.kt` (`relativeLuminance`, `contrastRatio`, `seamFillForContrast`) and added
  `scrimAlphaForContrast`. `rememberCoverSwatch` is shared by Now Playing, the mini player, the
  queue sheet, and now the library grids. **DEBT-2 (issue #36) is merged to `main`,
  3 code commits (`546b22f`…`52b90fe`) plus docs `23523c5`** — a shared
  `ui/components/LetterHeader` that owns the 16dp spine (both library grids reworked to carry
  their tile margin per-column so a full-span header no longer double-insets), the seam constants
  (fractions, block/corner dims, scrim alpha) moved into `DetailSeam.kt` and pinned by
  `DetailSeamConstantsTest`, and the four `*GroundFallback` copies unified into
  `ui/shared/EmptyNameGround` (History passes `survivingBandFraction = null` since it has no seam
  over its hero). **Not device-verified yet** — grid COMPARE on the two library tabs and the four
  coverless grounds still to run. Remaining known duplication: `rotationYFor` in
  `HistoryHeroGround.kt` / `PlaylistCollageGround.kt`.
- **Before that**: the [[library-restyle-plan]] plan (Direction E) is COMPLETE — all seven waves
  landed 2026-08-23–26 in 37 code commits (`be06af7`…`abc8dd3`). See [[library-restyle-design]].
  Phase 8 (external integrations) is still the next feature phase.
- **Recent**: DRIFT-5 (issue #33) — History shipped without the `FooScreen`/`FooScreenContent`
  split, an instrumented test, or its committed artboard. `HistoryTabScreenContent` extracted
  (`HistoryTabScreen` is now a thin `MetadataUiState.Loaded` forwarder like `SongsTabScreen`);
  `HistoryTabScreenContentTest` added (instrumented, 5 cases — empty state, default Songs facet,
  counted caps switch, facet switch + re-count, row-click index — compiled, **not device-run**,
  the S22 Ultra is secure-locked); `HistoryHeroGroundTest` +3 unit cases pinning the mosaic
  geometry (`CELL_A_WIDTH_FRACTION` etc. made `internal` — lead-cell divide 0.600, A:BC width
  ratio 1.500, not the plan prose's "2×"). `screen-refinement/history-tab-plan.md` flipped to
  `status: implemented` with a What-shipped section; the stale `history-tab-refactor/` plan
  marked `status: superseded`. `Synthesis.dc.html` under `.design/history/` still to be committed
  (pending export from the canvas artifact). Before it, DRIFT-4 (issue #32) — the mini-player
  transport controls and the detail screens'
  pinned action block grew to 48dp touch targets (drawn glyphs unchanged): play/pause and
  skip-next wrap 40dp of art in a 48dp `.size` hit box, the mini-player band split went
  50/3/27 → 48/3/29 to seat them, and `BlockHeightPinned` / `BlockTopAboveSeam` went 40 → 48
  (bottom still on the seam, so it still clears the first track row). `MiniPlayerBarTest` +2
  touch-target cases, `DetailSeamConstantsTest` +2. `mini-player-plan.md` corrected: the minimum
  is 48dp not the iOS 44dp, and band+inset still falls a few dp short on 3-button nav — the
  residual the 80dp bar forces on a disclosure target. Before it, Queue sheet rebuilt as
  Direction B — opaque cover-sampled panel (glass gone),
  `QUEUE` / `N UP NEXT · M MIN` header with `CLEAR` text action, collapsed `HISTORY` band that
  expands, accent-free now-playing row on `skin.cell` with a 3dp swatch seek-rule, reorderable
  `UP NEXT`; `QueueSheet.kt` split into `QueueSheet` / `QueueSheetSections` / `QueueSheetHelpers`.
  Before it, mini player rebuilt as the DF1 now/next strip (full-bleed 80dp cover, 48dp NOW /
  3dp swatch seam / 29dp NEXT band that opens the queue, no skip-previous, missing-art now falls
  back to the disc); before it, square flat library on a 16dp spine — corrected pivot, sync
  status line, restyled song row with play count and rating, inline filter strip, sticky letter
  headers, squared album + artist tiles (`LibraryTile`, GRID-3, issue #29, resolved);
  alphabet rail, sort bar and docked search all retired;
  locale-aware sorting
- **Tests**: **324 unit passing** (the 318→324 gain was `ContrastUtilsTest` — the
  `relativeLuminance` / `contrastRatio` / `seamFillForContrast` cases moved out of
  `MiniPlayer.kt`; `scrimAlphaForContrast` and its 4 cases were added for Direction G's scrim
  then removed with it. `LibraryTileTest` (8 instrumented cases, device-run on the S22 Ultra —
  square cover, caption, playing/paused/none, play control). The untracked
  `HistoryTabScreenContentTest` compiles under `assembleDebugAndroidTest` but hangs
  `waitForIdle()` on `HistoryHeroGround`'s animation and wedges the instrumented run, so it is
  deliberately un-tracked, not part of any gate). Earlier: the 315→318 gain was three DRIFT-5 assertions in
  `HistoryHeroGroundTest` pinning the hero-mosaic cell fractions against `Synthesis.dc.html` —
  lead-cell width divide at 0.600, A:BC width ratio 1.500, the two stacked cells summing to the
  full hero height; the 313→315 gain before it was two DRIFT-4 assertions in
  `DetailSeamConstantsTest` — the pinned action block clears 48dp in every state, and its bottom
  still lands on the seam; the 310→313 before it was `DetailSeamConstantsTest`'s original
  three assertions pinning the shared seam fractions and `GROUND_SURVIVING_BAND_FRACTION`; the
  307→310 before it was `SongMediaItemTest` — the DEF-2 `toMediaItem`/`toSong` round trip; the
  297→307 before that was `QueueSheetHelpersTest` — `upNextTotalMillis` /
  `upNextHasUnknownDuration` / `queueMinutes`), verified with
  `assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest` (DEBT-2 on its branch,
  earlier gains post-merge on `main`). The
  instrumented suite is **not** fully device-run post-merge; component runs only —
  `MiniPlayerBarTest` **31/31** on a Galaxy S22 Ultra for the mini-player spike (its 2 DRIFT-4
  touch-target cases, taking it to 33, are not yet device-run), and a 3-state component COMPARE
  for the queue redesign. The playlist spike added `PlaylistCollageTest` (+
  `visibleGroundFraction` / `eligibleCells` / `collageParallax` / `rotationYFor`),
  `PlaylistCollageSchedulerTest`, and the 7-case `PlaylistDetailScreenContentTest`. The Now
  Playing 2A spike rewrote `NowPlayingScreenContentTest` to 22 cases; the mini-player spike added
  `MiniPlayerBarTest` (31 cases, all dimensional/behavioural, + 2 for DRIFT-4's 48dp transport
  hit targets) plus pure `relativeLuminance` / `contrastRatio` / `seamFillForContrast` helpers.
  DRIFT-5 added `HistoryTabScreenContentTest` (5 instrumented cases, `ui/home/tabs/`) — compiled
  under `assembleDebugAndroidTest`, not yet device-run.
- **Known defects, none fixed, each wanting its own commit**: duplicate albums (same album listed
  twice with disagreeing counts — the worst, it makes the library look broken);
  `MediaStoreScanner.kt:100` stores MediaStore's disc-encoded `TRACK` value raw
  (`disc * 1000 + track`), which needs a disc field and a rescan; and `Rating.FAVORITE` and five
  stars are the same enum value, so a favourite cannot be rated anything else (left untouched by
  the Now Playing 2A spike, which removed the heart — see [[now-playing-plan]]). **The
  empty-Playlist-renders-nothing defect is now fixed** (Living Collage spike, Wave B2), **the mini
  player's missing-art gap is now fixed** — it falls back to `Icons.Default.Album` like the song
  rows (DF1 spike) — **the Queue-sheet opacity defect is now fixed** (Direction B rebuild): the
  sheet is an opaque cover-sampled panel, no `frostedGlassSurface`. **Artist detail's dead
  album-row navigation is now fixed** (DEF-1, issue #24): `NavGraph.kt` now passes a real
  `onNavigateToAlbumDetail` to `ArtistDetailScreen`, and the parameter's no-op default was
  removed so a future omission is a compile error. **Every queue row reading `0:00` is now
  fixed** (DEF-2, issue #25): `Song.toMediaItem()` wrote only four `MediaMetadata` fields, so
  the `MediaController` round trip in `syncQueueState()` zeroed `duration`, `albumArtist`,
  `trackNumber`, `year`, `albumId`, `contentUri` and `dateAdded`; it now sets the
  metadata-backed fields and carries `albumId` / `dateAdded` / `contentUri` through
  `MediaMetadata` extras, guarded by `SongMediaItemTest` (unit, metadata-backed fields) and
  `SongMediaItemInstrumentedTest` (2/2 on a Galaxy S22 Ultra / Android 16, the extras-backed
  fields). This is
  **not** the `MediaStoreScanner` disc-`TRACK` bug above — that one is about track numbers and
  still stands; the earlier note pinning the queue's `0:00` on it was wrong.
- **Note**: Three limitations are deliberate and documented — **light theme is undesigned** (excluded
  from scope); **no test in the suite can see a restyle**: icons never reach the semantics tree,
  so an inverted play/pause glyph shipped and survived undetected (a screenshot harness is proposed
  in [[library-restyle-design]], not built); and **the mini-player NEXT band is a ~29dp disclosure
  target** — the most it can take inside a fixed 80dp bar that also seats a 48dp NOW band and the
  3dp seam. It relies on the navigation-bar inset carrying its `onClick` to reach 48dp, which holds
  on gesture nav but falls a few dp short on 3-button nav (DRIFT-4, issue #32). Proportions are
  verified on one 450dp phone against a ~640dp design.
- **Design canvases**: every refined screen keeps its direction canvas under `.design/<screen>/`
  (`.dc.html` artboards + `canvas.json`, seeded HTML payloads gitignored) — all committed, now
  including `.design/now-playing/` (2A was picked from `I2A.dc.html`) after DRIFT-6 (issue #34).
  **`.design/history/` (`Synthesis.dc.html`) is still missing** — it lives only in the canvas
  artifact and needs exporting (DRIFT-5, issue #33).
  Two canvases are seeded but **undecided, with no plan doc and no spike**: `.design/icons/` (six
  in-app iconography directions) and `.design/logo/` (four in-app logo metaphors — not the
  launcher icon). Pick one and write a plan before either goes further.

---

**📚 Remember**: This file is just the overview. Read the specific docs before starting work!