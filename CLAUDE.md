# SyncPlayer

Local audio player for Android that syncs metadata (play counts, playlists, favorites) across
devices and across music players (MusicBee, YouTube Music) via a `SyncProvider` plugin architecture.

## Scope boundary

**SyncPlayer is a local player and a metadata hub — it does not stream.** Decided 2026-09-06
(issue #98): it replaces the local player (Samsung Music) and lives *alongside* YouTube Music,
which keeps its streaming and discovery role. `SyncProvider` syncs *metadata* with YouTube Music;
it never plays anything from it. Adding a streaming playback path is explicitly out of scope, not
a backlog item — reopening it needs its own phase plan.

## Read before you start

| If you are… | Read first |
|-------------|------------|
| Building a new feature | [[process]] — the implementation workflow |
| Refining a screen's visual design | [[screen-refinement-prompt]] — **mandatory**, not optional |
| Adding a dependency | [[dependencies]], and use the version catalog |
| Writing code | [[style-guide]] (project) and [[coding-guidelines]] (official Android/Compose) |
| Asking an architecture question | [[architecture]] |
| Picking up where the last session stopped | [[status]] |

## Project essentials

- **Package**: `com.jpishimwe.syncplayer`
- **Min SDK**: 34 | **Target SDK**: 36 | **Compile SDK**: 37
- **Language**: Kotlin 2.4.10 (bundled by AGP 9)
- **UI**: Jetpack Compose + Material 3
- **Architecture**: MVVM, single Activity
- **Build**: AGP 9.3.2, Gradle 9.5.0, Kotlin DSL

### Core tech stack

`gradle/libs.versions.toml` is the source of truth; this table is a convenience copy.

| Category   | Library                      | Version                 |
|------------|------------------------------|-------------------------|
| DI         | Hilt                         | 2.60.1                  |
| DB         | Room                         | 2.8.5                   |
| KSP        | KSP                          | 2.3.11                  |
| Images     | Coil                         | 3.6.0                   |
| Navigation | Navigation Compose           | 2.10.1                  |
| Playback   | Media3 (ExoPlayer + Session) | 1.11.0                  |
| Sync       | Firebase Auth + Firestore    | BOM 34.18.0             |
| Widgets    | Glance                       | 1.1.1                   |
| Lint       | ktlint (Gradle plugin)       | 14.2.0                  |
| Tests      | JUnit 5 + Turbine + MockK    | 5.11.4 / 1.2.1 / 1.14.9 |

See [[dependencies]] for the full stack and the AGP 9 compatibility notes.

## Build and verify

Windows shell — always `.\gradlew.bat`, never `./gradlew`.

```bash
.\gradlew.bat assembleDebug              # Build debug APK
.\gradlew.bat testDebugUnitTest          # Unit tests
.\gradlew.bat ktlintCheck                # Lint
.\gradlew.bat assembleDebugAndroidTest   # Compile instrumented tests
.\gradlew.bat connectedAndroidTest       # Run instrumented tests (needs an unlocked device)
.\gradlew.bat :app:generateReleaseBaselineProfile  # Regenerate the baseline profile (needs a device)
.\gradlew.bat --stop                     # Kill daemons (file locks)
```

The checked-in baseline profile lives at `app/src/release/generated/baselineProfiles/`; the
`:baselineprofile` module (Macrobenchmark) generates it and holds `StartupBenchmark`.

**The four offline gates** — run all of them before calling work complete:

```bash
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Gotchas:

- The `--tests` filter flag does not work in this setup. Run the whole unit suite.
- UI or animation changes are not verified until `assembleDebug` has passed. No test in the suite
  can see a restyle (icons never reach the semantics tree) — a device check is the only real gate.

## Project structure

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/               # Screens, composables, ViewModels
│   ├── theme/        # Color, Theme, Type, Dimens, MotionTokens, Modifiers
│   ├── components/   # Reusable UI components (LibraryTile, LetterHeader, MiniPlayer…)
│   ├── shared/       # Shared ViewModels (Library, Metadata) and detail components
│   ├── home/         # Home scaffold and its library tabs
│   ├── player/       # Now Playing and the queue sheet
│   ├── albumdetail/  # Album detail screen
│   ├── artistdetail/ # Artist detail screen
│   ├── playlists/    # Playlist list and detail
│   ├── settings/     # Settings screen
│   ├── navigation/   # NavGraph and routes
│   └── widget/       # Glance home screen widget
├── service/          # PlaybackService, AudioFocusHandler, MediaBrowseTree
├── util/             # Non-UI utilities (DurationFormatter, PermissionHandler)
├── data/             # Repositories, local DB, sync
│   ├── local/        # Room database, DAOs, entities
│   ├── m3u/          # M3U import/export
│   ├── remote/       # Remote data sources
│   └── sync/         # Firebase Auth, Firestore, conflict resolution, orchestrator
├── model/            # Data classes (Song, Album, Artist, PlaybackState)
└── di/               # Hilt modules

baselineprofile/      # :baselineprofile — Macrobenchmark module: profile generator + StartupBenchmark
```

## Conventions

### Naming

- Composables: `PascalCase` (e.g. `LibraryScreen`)
- ViewModels: `FeatureViewModel` (e.g. `LibraryViewModel`)
- Repositories: `FeatureRepository` (e.g. `SongRepository`)
- State: `FeatureUiState` (e.g. `LibraryUiState`)

### Patterns

- **State hoisting**: ViewModels own state, composables receive it
- **Testable composables**: every `FooScreen()` needs a `FooScreenContent()` for testing
- **StateFlow over LiveData**: always `StateFlow` for reactive state
- **Sealed interfaces**: for state variants and events

### File organization

- One top-level composable per file
- ViewModels in the same package as their screen
- Max 300 lines per file, split along a real seam (e.g. `QueueSheet` /
  `QueueSheetSections` / `QueueSheetHelpers`) when a UI file grows past it.
  **Exceptions** (decided file-by-file under #37 / DEBT-3, each with its own reasoning):
  - `data/PlayerRepositoryImpl.kt` — one cohesive state machine wrapping a single
    `MediaController` (listener callbacks, position ticking, queue mutation, state
    restore). No natural split seam the way a UI screen has; splitting it would add
    collaborator classes to the most bug-sensitive path in the app for line count alone.
  - `ui/home/HomeScreen.kt` — after extracting its pager/tab-dispatch (the one real visual
    seam) into `HomeScreenPager.kt`, still 372 lines of `HomeScreen`'s ViewModel
    event-lambda wiring and `HomeScreenContent`'s loading/error dispatch. Neither is a
    visual component; a further split would mean inventing a callback-bundle abstraction
    purely for the line count.

See [[style-guide]] for the complete standards.

### Commits

```
<type>(<scope>): <subject>

<body>
```

**Types**: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `build`
**Scopes**: `library`, `playback`, `playlists`, `metadata`, `sync`, `ui`, `db`, `nav`, `settings`

```
feat(library): add artist filtering to song list
fix(playback): prevent crash on missing audio file
docs(library): add album view feature plan
```

## Documentation

```
CLAUDE.md                 # This file — conventions and the status snapshot
docs/
├── Home.md               # Obsidian entry point: doc index + feature tracker
├── PLAN.md               # Phase-by-phase project overview
├── status.md             # Full current-status record (the detail behind the snapshot below)
├── process.md            # Implementation workflow
├── architecture.md       # MVVM pattern details
├── dependencies.md       # Tech stack & compatibility
├── style-guide.md        # Coding conventions (project-specific)
├── coding-guidelines.md  # Official Android/Compose/Kotlin guidelines
├── token-optimization.md # Working efficiently with Claude Code
├── icons.md              # Icon inventory
├── view-tree-audit.md    # NavGraph → screens → composables hierarchy
├── ui-audit.md           # UI audit notes
├── figma-design/         # Figma exports
└── features/<feature>/   # Plan before implementation, design after
.design/<screen>/         # Screen-refinement canvases: .dc.html artboards + canvas.json
```

Feature docs are `docs/features/<feature>/<feature>-plan.md` and `-design.md`. A long-running
programme may hold several differently-named plans in one directory — `screen-refinement/` holds
one plan per screen plus the shared `screen-refinement-prompt.md`.

### Obsidian doc format

Every doc except `CLAUDE.md` starts with YAML frontmatter.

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
status: planned      # planned | in-progress | complete | implemented | superseded
tags:
  - type/plan
  - status/planned
  - feature/<feature-name>
---
```

Cross-references:

- **`.md` files** → `[[wikilinks]]` (filename without extension). Obsidian resolves these; Claude
  reads by real path.
- **Non-`.md` files** (`.kt`, `.toml`, `.kts`) → backtick inline code, e.g. `` `app/build.gradle.kts` ``.
  Obsidian cannot open non-markdown files via wikilinks.

## Working agreement

### Start here

1. **Clarify first** — if the request is ambiguous, ask before proceeding.
2. **Read the relevant docs** — see the routing table at the top.
3. **Follow the process** — [[process]] for features, [[screen-refinement-prompt]] for screens.

### Key principles

- **Read before changing** — examine the existing code first.
- **Incremental builds** — build after each layer (deps → models → VM → UI → tests).
- **Explain as you go** — before each layer, briefly say what and why.
- **Stay focused** — no drive-by refactors; only the requested change.
- **Use the version catalog** — never hardcode dependency versions.

### When to stop and ask

- The request is ambiguous or has multiple valid interpretations.
- Multiple approaches exist — present the options with trade-offs.
- A design decision will significantly affect future features.
- Scope boundaries are unclear.

### Quality checklist

Before marking any work complete:

- [ ] `assembleDebug` succeeds
- [ ] `testDebugUnitTest` passes
- [ ] `ktlintCheck` passes
- [ ] `assembleDebugAndroidTest` compiles
- [ ] Naming conventions followed
- [ ] Testable composable pattern used
- [ ] No hardcoded strings
- [ ] Design doc written (if applicable)
- [ ] For a screen refinement: COMPARE against the drawing, on a device

---

## Current status

**Snapshot only. The full record — commits, open gates, per-spike test deltas, dropped directions
— is in [[status]]. Update that file, not this one.**

**Picking up mid-flight?** [[handoff-2026-09-21]] is the current temporary handoff. It carries the
tab-row motion spike (landed 2026-09-23, `b10af88`..`d3c106e`), the day's closed COMPARE passes,
and the device traps that cost time. It **replaces `handoff-2026-09-18.md`**, whose one surviving
item — the GitHub App — is carried forward as its item 1. **Corrected 2026-09-26: the App's
secrets exist; what blocks a release (and all CI) is GitHub billing** — see the release bullet
below.

- **Phase**: Post-Phase 7. Phase 8 (external integrations) is the next feature phase.
- **Focus**: **component-by-component** since 2026-09-20 — nine of ten screens have shipped a
  direction, so the remaining leverage is in the shared components. Screen refinement's loop
  (canvas → decide → spike in a worktree → COMPARE on device) still governs any **visible
  surface**, components included. See the component audit in [[status]].
- **Last landed**: pushed 2026-09-27 (`c68741b..6f935fb`) — a **merge pass** driven by three plans
  (`ada1c6b`):
  - **#131** (`0180ed1`) — play counting moved out of `PlayerRepositoryImpl`'s UI-bound tick into
    `service/PlayCountTracker.kt`, one writer ([[play-count-in-service-plan]]). **Code only — the
    issue stays open for device acceptance** (swipe-away, no-Activity start, restore, repeat-one).
  - **#97** (`03f2ba5`, closed) — **decided a naming defect, not a data one**: Faves is "rated at or
    above a threshold" *by design*, the threshold to become a setting. The fifth star is now
    `Rating.EXCELLENT` (value 5), and `Rating.FAVES_THRESHOLD` is the one place the threshold
    lives ([[faves-threshold-plan]]). No schema or sync change. The NP rating row at 4★/5★ is
    still owed a look on a release build.
  - **#93** (`8419c39`) — library hygiene **rebuilt on `main` as `feat/93-library-hygiene-v2`**,
    one `MIGRATION_11_12` → **schema v12**, with its review blockers fixed: **#146–#153 closed**,
    plus four unfiled findings (N1–N4). Sync reads raw rows only (`SongSyncDao`); the hygiene sync
    steps live in `HygieneSync`, the tile reads in `LibrarySummaryDao`
    ([[library-hygiene-blockers-plan]], [[library-hygiene-design]]).
  - `88df8b0` — **#122's `MiniPlayerBarTest` fix had never run**: `@JvmStatic @ClassRule` makes a
    private field, so JUnit rejected all 33 tests. Now `@JvmField`; 33/33 once on device. #122
    stays open until a few clean runs.
  - `6f935fb` — the billing correction below.

  Four gates green **locally**, **586 unit**. Before that: `2f8ae7e`, 2026-09-23 (#158's summary
  views → schema v11, the `MIGRATION_10_11` crash fix, #137, #122, Room 2.8.5), then the tab-row
  spike (`b10af88`..`d3c106e`).
- **The widget COMPARE is CLOSED** (pass 6, 2026-09-20, accepted 2026-09-21). The empty state was
  finally seen, via remove-and-re-add; W13's fix re-verified on a release build. One caveat stands
  in [[widget-plan]]: it was only captured at 218dp, under its own 250dp minimum, so STANDARD and
  TALL empty remain unseen — **not gating**.
- **The release is still not cut, and no CI has run since 2026-09-21 — GitHub billing.** Verified
  2026-09-26: every Actions job since 2026-09-21 (CI, CI Main, `bump.yml`, Dependabot branches)
  failed in 2–5s without starting — *"recent account payments have failed or your spending limit
  needs to be increased"*. **`APP_ID` and `APP_PRIVATE_KEY` do exist** (created 2026-09-21
  ~12:52; this file said they did not). `bump.yml` was dispatched 27s later (run 35602276126) and
  hit the billing wall, so the App's installation is still **unproven**. Last green CI Main:
  2026-09-18; on 2026-09-20 its `release-apk` and `instrumented-tests` jobs failed, cause not yet
  checked. So every "four gates green" since then is **local only**. Meanwhile **`v1.1.0-1` is
  still the Latest release** — the build with dead widget transports under R8; the fix has been on
  `main` since 2026-09-17. Next step: fix billing (an account action), then re-run `bump.yml` and
  look at the 2026-09-20 failures.
- Before that: the **Now Playing widget** refinement (Direction E, 2026-09-14) — the last surface
  still wearing the pre-restyle look, and **a branch cleanup on 2026-09-13**
  surfaced and merged three fixes that had been sitting complete and tested in unmerged
  worktrees since 2026-09-11/12: **G4/#134** (leaked
  player repository), **A10/#128** (queue rebuild on every track change), and **S1/#127's**
  minified-build CI gate — none of which this file had recorded as done. **A9/#128** (widget art
  decode) was also fixed 2026-09-13, in-session rather than recovered. Before that: **background
  sync** (#94, PR #132, 2026-09-11) — WorkManager carrying scan + sync; closed **A11** and **S9**
  and half of **S3**. #94 itself **stays open** on box 1 — see the defects list below.
- **Shipped**: album, artist and playlist detail; Now Playing (2A) and its song-change deck
  (D, #108); the mini player (DF1); the queue sheet (B); the History tab (Synthesis); the library
  grids (one `LibraryTile`, GRID-3); the album disc separator (C, #123); the Now Playing widget
  (E, then round 2's F2 — COMPARE closed 2026-09-21).
- **Next screen**: **parked.** Settings is now **#155** — it is not a restyle problem: two rows,
  one of them shown only when signed in, and the last stock-Material screen in the app. What it
  should *hold* is an open design question.
- **Daily-driver roadmap (#99)** — **second full review pass 2026-09-10**, which widened to the
  areas the first never opened (sync, the service, the widget, R8 output, the manifest, the DI
  graph) and added ~25 findings. **Read [[daily-driver-roadmap]] before picking anything up.**
  - **S1 (#127) — code-complete 2026-09-22; the issue stays open for a two-device test.** Keep
    rules landed 2026-09-11 (`531a651`); the minified-build CI gate (`checkFirestoreKeepRules`,
    parses the release R8 `mapping.txt`) merged 2026-09-13, wired into `ci-shared.yml` after
    `assembleRelease`. **Hardened `12afba1`** ([[s1-gate-hardening-plan]]): it carried a hardcoded
    list of four classes, so #93's fifth model and five new fields would have been gated by
    nothing — it now discovers `Firestore*` data classes and their properties from source, asserts
    the no-arg constructor, and fails on a model outside the package the keep rule covers.
    Verified against #93's own models. **What is left is the two-device round-trip**, which is
    manual acceptance, not code.
  - **A9 (#128) — fixed 2026-09-13.** The widget's full-res album art decode (previously on the
    composition thread on every track change) is now downsampled, cached, and pre-warmed off
    `Dispatchers.Main`. Confirmed by device measurement: jank returned to the widget-removed
    baseline (was ~33% legacy jank / 80 missed vsyncs placed, now ~14% / ~25, matching removed).
    **Did not reproduce #125's ~460ms drought** — #125 stays open pending a re-run of the original
    manual on-screen-skip gesture. See [[daily-driver-roadmap]].
  - **Phase A** #84–#90 landed but is **not closable**: p99 never re-measured, **A8** still unfixed
    and untracked, and A9–A13 added — **A11 fixed 2026-09-11** by #94. **Phase B is half** —
    #91/#92/#96 landed, **B6 (#94) shipped**, **#93 landed 2026-09-26** (schema v12; its UI is
    Phase 6), **#97 closed** (B4 — the separate-column direction dropped), B7–B12 added (#129).
    **S6** (rating's own clock) was kept out of #93 and takes the next migration, v13. **Phase C (#95)
    has not started. Phase D decided** (local-only, #98). **Phase E is now empty** — all eight
    issues closed. **Phase S**: **S1 code-complete**, **S9 closed**, S3 half-closed; S2/S4–S8 open, and
    **S4 now has a measured number — ~106s to push 1,330 songs.** **Phase G** (release engineering:
    lint has never gated anything, there is no crash reporting, backup is unspecified); **G4
    (#134) fixed 2026-09-13** — was blocking #131, see the defects list below.
- **Audit batch landed 2026-09-03**: #61, #53, #50, #51 and #45 fixed and merged, plus a settings
  pass carrying #43, #46, #54, #56, #57, #58 and parts of #70 / #71. Details in [[status]].
- **Open gates**: several COMPARE passes are still pending; `.design/history/Synthesis.dc.html` is
  still uncommitted; Now Playing has no landscape layout and `PermissionHandler` only gates
  `HomeScreen`, both newly surfaced. GRID-4 (#40) is closed. The #45 / #50 / #53 manual acceptance
  pass is **done** (2026-09-03). Residual from #91: the manual delete/move walkthrough and the
  Compose-**screen** instrumented re-run. **#94's box 1 is unverified** — "play counts reach the
  other device" needs #134 (done 2026-09-13) → **#131 (code landed 2026-09-26, device checks
  owed)** *and* a **two-device** test; only one device has ever been used, and the cross-device
  pull is exactly what S1 silently broke. **One two-device session now covers #127, #94 box 1,
  #131 and #93's sync** (hide / un-hide, a tag edit and clear, converging artist merges). #93 also
  still owes a release-build timing of the Albums/Artists grid queries and a check of the dev
  Firestore account for leftovers from the old `feat/93` / `quarantine/93` builds.
  **#133 is bisected and fixed on `main`** (`de14885`) — pre-existing, not a #94 regression; the
  cause was widget-update ordering. See [[status]].
- **Tests**: **586 unit** on `main`, all passing (2026-09-26, local) — +16 from #131, +5 from #97,
  +55 from #93. **Instrumented is 305**, and the whole suite was **device-run 2026-09-26** on the
  #93 branch: 271/272, the one failure `MiniPlayerBarTest`'s class rule (fixed `88df8b0`, then 33/33
  on its own). The full suite has not been re-run on merged `main`. **`connectedAndroidTest`
  uninstalls the app, and the test phone is the daily driver** — back its data up first (see
  memory; backups in `C:\Users\ishim\SyncPlayer-backups\`). Before: 510 (2026-09-23) — the +3 was
  `SyncPlayerDatabaseMigrationSqlTest`, pinning `MIGRATION_10_11`'s view SQL. Before it, 507: the +5 since `de14885` is `UpNextCountTest`
  (+8) less the three `MiniPlayerTest` cases the same fix retired; the +42 before that was the
  widget audit (+33) and passes 3–4 (+9). This file carried **433** for a long time: a floor set by
  #94 and never moved as work landed on it. Instrumented grew +27 with the reconciliation work,
  +3 from #123; the data-layer suite is device-run green (2026-09-08) but a locked keyguard
  blocked the Compose-**screen** re-run. **Instrumented is 262 and green on CI's AVD as of
  2026-09-17** (last green 2026-09-18; failed 2026-09-20, cause unchecked; no CI since 2026-09-21,
  billing) — it had been **red for eight consecutive runs** with the same 13 failures,
  unnoticed because this file quoted a *device* run (187/187, 2026-09-03) as the suite's
  health. Eleven were a #108 fixture regression (`nextQueueIndex` defaults to -1 and nothing
  set it, so the bar rendered its degraded no-NEXT-band form), two were #123 tests that had
  never been green on CI. See [[status]].
- **Known defects** — one left, plus the ones filed below:
  1. **A track change costs ~460ms of frames** (#125), in 2–3 stalls, playing or paused, with the
     main thread *asleep* rather than busy. Found under #108; `DECK_MAX_FRAME_STEP_MS` works
     around it rather than fixing it. **A9's widget-decode hypothesis tested and fixed 2026-09-13**
     — it was a real, repeatable contributor but did not reproduce the ~460ms drought itself; #125
     stays open pending a re-run of the original manual on-screen-skip gesture now that A9 is gone.
  - *Fixed 2026-09-26*: **Favourite colliding with five stars** (#97, closed) — resolved by
    deciding Faves *is* a rating threshold and renaming the fifth star, not by a new column; and
    **#93's seven review blockers** (#146–#153).
  - *Accepted limitations from #93* (recorded in [[library-hygiene-design]], none reachable until
    the Phase 6 hide UI): **N5** — reordering a playlist rewrites it from the visible list and would
    drop hidden members; after an album override two tiles can share one `albumId`; and sync still
    **pushes before it pulls**, so a device's first push overwrites the server's counts and ratings.
  - *Fixed*: **sync in a release build** (S1's keep rules, `531a651`, plus the minified-build CI
    gate merged 2026-09-13 and hardened `12afba1` — but **#127 is not closed**: the two-device
    round-trip has never run); **sync only running while the app is open** (#94
    — but its box 1 is unverified, see below); **A11**'s scan on every Home entry (#94); the
    **re-ID cause** of duplicate albums (#91, PR #121) — but see below, duplicates are back on the
    device and the cause may be a different one; disc-encoded track numbers (#96 + the 2026-09-07
    `disc`-in-`UPDATE` follow-up); the missing disc separator (#123); **A9's widget art decode**
    (#128, 2026-09-13 — downsampled, cached, moved off Main; verified back to the widget-removed
    jank baseline on device); **A leaked player tick that could double-count plays** (G4, #134,
    fixed 2026-09-13 — `PlayerRepository` was an unscoped binding *and* never released, so its
    500ms tick outlived its Activity; now released and scoped as a singleton. Was blocking #131,
    which is why #94's box 1 is still unverified: still needs a **two-device** test); **the
    full-queue rebuild on every track change** (A10, #128, fixed 2026-09-13 — `persistCurrentState`
    and `syncQueueState` no longer redo 1,376-entry work on a plain transition; a queue-persistence
    regression this uncovered was fixed in the same merge). Details in [[status]].
  - *Newly surfaced verifying #94 on device, 2026-09-11/12, all filed*: the **Now Playing widget
    stops following playback** (#133 — **bisected 2026-09-12 as pre-existing, then fixed
    2026-09-15 on the widget branch, `b5e0466`.** The cause was ordering, not a lost update:
    `updateWidget()` launched one coroutine per player callback, so the last to *finish* won
    rather than the last to *describe* the state — 8 skips produced ~15 concurrent
    recompositions. The null-RemoteViews line the earlier diagnosis rested on is a red herring:
    the host receives a real view straight after it. On `main` since 2026-09-17. See
    [[status]]); **G4** (#134, above); and **two files over the 300-line cap** with no
    recorded decision (#135 — `LibraryViewModel.kt` 349 is still over; `SyncOrchestrator.kt` is
    back to 294, split under #93). **`PlaybackService.kt` is 339**, also over with no recorded
    decision — #131 added 6 lines to an already-333-line file.
  - *Newly surfaced on device 2026-09-10, both now filed*:
    - **Three duplicate *The Ultimate Collection* albums** (#129), each "2 songs", one single-disc and the
      other two carrying discs `{3,4}` and `{2,3}`. The disc split points away from a #91 residual
      and towards a box set MediaStore assigned three `albumId`s to — in which case the real
      question is whether `albumId` is the right grouping key. **Still undiagnosed** — #93 landed
      grouping albums on `(album, albumArtist)` (Albums grid 465 → 436 on the device), so re-check
      whether the three survive that before diagnosing. B12 in [[daily-driver-roadmap]].
    - **The home pivot can desync from its pager** (#130) — repro: tap a tab label, then immediately tap
      the filter field. `CustomTabRow` relabels straight off the flow while the content waits on a
      suspending `animateScrollToPage`; interrupt that animation and nothing restarts it.
- **Deliberate limitations**: light theme is undesigned; **almost** no test can see a restyle —
  #123's disc header is the exception, being a `Text` that reaches semantics; the mini-player
  NEXT band is a ~29dp disclosure target. Details in [[status]].
- **Judge motion on a release build.** The same gesture script measures 26.6% janky frames on
  debug against 7.6% on release — Compose subcomposition is far slower in debug. A debug build
  cost a whole review cycle on #108. And `gfxinfo` counts frames the app *drew*, so it is blind to
  a defect that lives in the frames it did not.
