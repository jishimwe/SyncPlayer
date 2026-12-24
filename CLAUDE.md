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
| Building or fixing anything | [[process]] — the eight stages, and who decides what |
| Refining a screen's visual design | [[screen-refinement-prompt]] — **mandatory**, not optional |
| Adding a dependency | [[dependencies]], and use the version catalog |
| Writing code | [[style-guide]] (project) and [[coding-guidelines]] (official Android/Compose) |
| Asking an architecture question | [[architecture]] |
| Picking up where the last session stopped | [[status]] |

## Project essentials

- **Package**: `com.jpishimwe.syncplayer`
- **Min SDK**: 34 | **Target SDK**: 36 | **Compile SDK**: 37.1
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
bash scripts/device-test.sh run          # Run instrumented tests on the tablet, then restore it
.\gradlew.bat :app:generateReleaseBaselineProfile  # Regenerate the baseline profile (needs a device)
.\gradlew.bat --stop                     # Kill daemons (file locks)
```

The checked-in baseline profile lives at `app/src/release/generated/baselineProfiles/`; the
`:baselineprofile` module (Macrobenchmark) generates it and holds `StartupBenchmark`.

**The four offline gates** — run all of them before calling work complete:

```bash
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Prefer **`/gates`** (`bash scripts/gates.sh`): the same four in one invocation with `--continue`,
then a short verdict — failing tasks, failing tests, the unit count read from this run's XML and
its delta since the last green run. The full log lands in `build/gates.log`.

**Local guards** (#190). Enable the git hook once per clone:
`git config core.hooksPath scripts/git-hooks`. It refuses to push `main` unless a green gates run
covers the same code, docs aside; run the gates on a **committed** tree or the run does not count.
A Claude Code hook also asks before a commit puts code directly on `main`.
`bash scripts/hooks/test-hooks.sh` tests both.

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
├── service/          # PlaybackService, MediaBrowseTree
├── util/             # Non-UI utilities (DurationFormatter, PermissionHandler)
├── data/             # Repositories, local DB, sync
│   ├── local/        # Room database, DAOs, entities
│   ├── m3u/          # M3U import/export
│   ├── remote/       # Remote data sources
│   └── sync/         # Firebase Auth, Firestore, conflict resolution, orchestrator
├── model/            # Data classes (Song, Album, Artist, PlaybackState)
└── di/               # Hilt modules

baselineprofile/      # :baselineprofile — Macrobenchmark module: profile generator + StartupBenchmark
scripts/              # facts.sh, gates.sh, git-hooks/ (pre-push), hooks/ (Claude Code), orchestrator/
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
  - `ui/components/PlayerControls.kt` — one composable drawing one transport row. Its four
    private helpers (`ToggleControl`, `FlatControl`, `ControlIcon`, `PlayPauseBlock`) each draw a
    piece of that row and are called from nowhere else, so there is no second component to split
    toward.
  - `ui/navigation/NavGraph.kt` — what is left after the destinations, the player sheet panel, the
    status line, the tab row and the Now Playing intent effect were carved out. It wires them
    together through shared local state (tab pager, sheet and its drag channel, overlay inset,
    select mode, playlist picker); splitting the wiring means passing that state across files.
  - `ui/components/MiniPlayerSections.kt` — already the sections half of the mini player's
    composable / sections / helpers split, with one composable per part of the bar (cover, now
    band, seam, next band). The only cut left is a file per part.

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

Use `Closes #n` when the change finishes an issue, and `Refs #n` when device acceptance is still owed.

## Documentation

```
CLAUDE.md                 # This file — conventions and the status snapshot
docs/
├── Home.md               # Obsidian entry point: doc index + feature tracker
├── PLAN.md               # Phase-by-phase project overview
├── status.md             # What is true now, open gates, what is next (under 150 lines)
├── log/YYYY-MM.md        # What landed, month by month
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
3. **Follow the process** — [[process]] for everything, plus [[screen-refinement-prompt]] for
   screens. `/land` covers the PR, the merge and the clean-up.

### Key principles

- **Read before changing** — examine the existing code first.
- **Incremental builds** — build after each layer (deps → models → VM → UI → tests).
- **Explain as you go** — before each layer, briefly say what and why.
- **Stay focused** — no drive-by refactors; only the requested change.
- **Use the version catalog** — never hardcode dependency versions.

### When to stop and ask

With the maintainer present, ask in these cases. In an unattended run, the tiers in [[process]] say
what may go ahead and what must wait.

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

**Live numbers are computed, not written here.** A `SessionStart` hook runs
`scripts/facts.sh --offline` (branch, worktrees, schema version, test counts, files over the line
cap) into every session; `bash scripts/facts.sh` adds GitHub (last CI Main, latest release, open
issues a code commit already names). Never hand-copy a count into this file — it drifted every
time (586 written, 625 real). The current state is [[status]], and the history is in
`docs/log/`; the last long snapshot that lived here is at the end of [[2026-09]].

- **Phase**: Post-Phase 7. Phase 8 (external integrations) is next. Focus since 2026-09-20 is
  **component-by-component**; screen refinement's loop still governs any visible surface.
- **Sync passed its first two-device session** on 2026-12-23 (v1.2.1-1, [[two-device-runbook]]): a
  fresh device no longer zeroes the cloud, and history does not double. Its one failure, a play counted
  twice after a restart, is fixed (#207). #93's sync waits for #154. Read [[daily-driver-roadmap]]
  before picking anything up.
- **Release**: `bash scripts/facts.sh` names the latest. `bump.yml` only tags a commit with a green
  CI Main **and** a green `instrumented.yml` run, so dispatch the latter on `main` first; its
  `skip_instrumented` input is for urgent hotfixes (#187).
- **Next screen**: parked — Settings is #155, an open question of what it should hold.
- **Known defect**: a track change costs ~460ms of frames (#125). Others are filed; see [[status]].

Standing rules that outlive any snapshot:

- **Run `/gates`** (`scripts/gates.sh`) before calling work done, and quote counts from its run.
- **Device jobs go through `bash scripts/device-test.sh run`** (#189), never `connectedAndroidTest`
  directly, which uninstalls the app. The script uses the **tablet** only, backs its data up to
  `C:\Users\ishim\SyncPlayer-backups\`, keeps it offline during the job, and restores it. The
  phone is the daily driver and only gets release builds.
- **Judge motion on a release build** — debug measures 26.6% janky frames against 7.6% on release.
- **Almost no test can see a restyle** — a device COMPARE is the gate for any visible change.
