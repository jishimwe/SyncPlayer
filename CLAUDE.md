# SyncPlayer

Local audio player for Android that syncs metadata (play counts, playlists, favorites) across devices
through Firebase. Syncing with other music players (MusicBee, YouTube Music) is Phase 8: the
`SyncProvider` plugin interface it needs is planned, and none of it is in the code yet.

## Scope boundary

**SyncPlayer is a local player and a metadata hub — it does not stream.** Decided 2026-09-06
(issue #98): it replaces the local player (Samsung Music) and lives *alongside* YouTube Music,
which keeps its streaming and discovery role. The planned YouTube Music sync covers *metadata* only;
it never plays anything from it. Adding a streaming playback path is explicitly out of scope, not
a backlog item — reopening it needs its own phase plan.

## Read before you start

| If you are… | Read first |
|-------------|------------|
| Building or fixing anything | `docs/process.md` — the eight stages, and who decides what |
| Picking up work | `docs/status.md`, then `docs/features/daily-driver/daily-driver-roadmap.md` |
| Changing how a screen or component looks | `docs/features/screen-refinement/screen-refinement-prompt.md` — **mandatory**, not optional |
| Adding or updating a dependency | `docs/dependencies.md`, and use the version catalog |
| Writing code | `docs/style-guide.md` (project) and `docs/coding-guidelines.md` (official Android/Compose) |
| Asking an architecture question | `docs/architecture.md` |
| Chasing a crash, or a bug that only a release has | `docs/debugging.md` |

## Project essentials

- **Package**: `com.jpishimwe.syncplayer`
- **SDK**: min 34, target 36, compile 37.1
- **Architecture**: MVVM, single Activity, Jetpack Compose + Material 3
- **Stack**: Kotlin, Hilt, Room, KSP, Media3 (ExoPlayer + Session), Navigation Compose, Coil 3, Firebase
  Auth + Firestore, WorkManager, Glance. Tests use JUnit Jupiter, Turbine and MockK; lint is ktlint.
- **Versions** live only in `gradle/libs.versions.toml`. AGP 9, its bundled Kotlin, Gradle and
  compileSdk move together; Hilt must be 2.59+ and KSP 2.3.4+.

## Build and verify

Windows: `.\gradlew.bat` in PowerShell, `./gradlew.bat` in the Bash tool (Bash drops the backslash and
finds nothing). Never `./gradlew`.

```powershell
.\gradlew.bat assembleDebug              # Build debug APK
.\gradlew.bat testDebugUnitTest          # Unit tests
.\gradlew.bat testDebugUnitTest --tests "*DurationFormatter*"   # One class, while iterating
.\gradlew.bat ktlintCheck                # Lint
.\gradlew.bat assembleDebugAndroidTest   # Compile instrumented tests
bash scripts/device-test.sh run          # Run instrumented tests on the tablet, then restore it
.\gradlew.bat :app:generateReleaseBaselineProfile  # Regenerate the baseline profile (needs a device)
bash scripts/retrace.sh <tag|local> trace.txt      # Make a release stack trace readable
.\gradlew.bat --stop                     # Kill daemons (file locks); not while another session builds
android preview render app --fqn=<name> --output=build/previews   # @Preview to PNG; `android preview list app` names them
```

**The four offline gates** must pass before any work is called complete:

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

- Prefer **`/gates`** (`bash scripts/gates.sh`): the same four in one run, then a short verdict with the
  failing tasks and tests and the unit count. Quote counts from its run. Full log: `build/gates.log`.
- Run it on a **committed** tree, or the pre-push hook does not count it.
- `--tests` works on `testDebugUnitTest` only; the combined `test` task rejects it. A filtered run is
  never a gate: the gate is the whole suite.
- **No test in the suite can see a restyle** (icons never reach the semantics tree). A UI or animation
  change needs a passing `assembleDebug`, then a COMPARE against its drawing on a device. A preview
  render is an early look, not that COMPARE.

**Local guards** (#190). Enable the git hook once per clone:
`git config core.hooksPath scripts/git-hooks`. It refuses to push `main` unless a green gates run
covers the same code, docs aside. A Claude Code hook also asks before a commit puts code directly on
`main`. `bash scripts/hooks/test-hooks.sh` tests both.

## Devices and releases

- **Device jobs go through `bash scripts/device-test.sh run`** (#189), never `connectedAndroidTest`
  directly, which uninstalls the app. The script uses the **tablet** only, backs its data up to
  `%USERPROFILE%\SyncPlayer-backups\`, keeps it offline during the job, and restores it.
- **The phone is the daily driver** and only gets release builds.
- **Judge motion on a release build**: debug measures 26.6% janky frames against 7.6% on release.
- **Releases**: `bump.yml` only tags a commit with a green CI Main **and** a green `instrumented.yml`
  run, so dispatch the latter on `main` first. Its `skip_instrumented` input is for urgent hotfixes (#187).

## Project structure

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/               # One package per feature (home, player, playlists, settings…), plus:
│   ├── theme/        # Color, Theme, Type, Dimens, MotionTokens, Modifiers
│   ├── components/   # Reusable UI components, including the mini player and queue sheet
│   ├── shared/       # ViewModels used by several screens, and detail-screen components
│   ├── navigation/   # NavGraph and routes
│   └── widget/       # Glance home screen widget
├── service/          # PlaybackService, MediaBrowseTree (Android Auto)
├── data/             # Repositories; local/ (Room), sync/ (Firebase), m3u/, remote/ (artist images)
├── model/            # Data classes (Song, Album, Artist, PlaybackState)
├── util/             # Non-UI utilities
└── di/               # Hilt modules

app/src/release/generated/baselineProfiles/   # The checked-in baseline profile
baselineprofile/      # Macrobenchmark module: generates that profile, holds the benchmarks
scripts/              # facts.sh, gates.sh, pages.mjs, device-test.sh, retrace.sh, check-release-apk.sh, git-hooks/, hooks/ (Claude Code), orchestrator/
```

## Conventions

`docs/style-guide.md` has the complete standards.

### Naming

- Composables: `PascalCase` (e.g. `HomeScreen`)
- ViewModels: `FeatureViewModel` (e.g. `LibraryViewModel`)
- Repositories: `FeatureRepository` (e.g. `SongRepository`)
- State: `FeatureUiState` (e.g. `LibraryUiState`)

### Patterns

- **State hoisting**: ViewModels own state, composables receive it
- **Testable composables**: every `FooScreen()` needs a `FooScreenContent()` for testing
- **StateFlow over LiveData**: always `StateFlow` for reactive state
- **Sealed interfaces**: for state variants and events
- **No hardcoded strings**: user-facing text goes in `strings.xml`

### File organization

- One screen or component per file. Its `Content` variant and its sections may share a file
- ViewModels in the same package as their screen
- Max 300 lines per file, split along a real seam (e.g. `QueueSheet` / `QueueSheetSections` /
  `QueueSheetHelpers`). Four files are exempt, for reasons given in the style guide:
  `data/PlayerRepositoryImpl.kt`, `ui/components/PlayerControls.kt`, `ui/navigation/NavGraph.kt` and
  `ui/components/MiniPlayerSections.kt`

### Commits

```
<type>(<scope>): <subject>

<body>
```

**Types**: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `build`
**Scopes**: `library`, `playback`, `playlists`, `metadata`, `sync`, `ui`, `db`, `nav`, `settings`

For example: `fix(playback): prevent crash on missing audio file`.

Use `Closes #n` when the change finishes an issue, and `Refs #n` when device acceptance is still owed.

## Documentation

`docs/Home.md` is the index. What goes where:

- `docs/status.md`: what is true now and what is next. Under 150 lines.
- `docs/log/YYYY-MM/DD-ticket-short-name.md`: what landed, one new file per entry (`24-215-song-details.md`;
  leave the ticket out if there is none). It starts with a bold `**YYYY-MM-DD — title.**`. Do not copy the
  `<!-- order: N -->` line of the entries moved out of `2026-12.md`.
- `docs/gates/ticket-short-name.md`: one check still owed on `main`. First line: what is waiting; then a
  blank line and what to do, on which device. Leave the ticket out if there is none. Delete the file when it
  passes.
- `node scripts/pages.mjs` builds `docs/built/YYYY-MM.md` and `docs/built/open-gates.md` from those files.
  The built pages are not committed: never edit them. Run it after adding a file, because it refuses a bad
  name or an empty file, and no check on GitHub does.
- `docs/features/<feature>/`: `<feature>-plan.md` before implementation, `<feature>-design.md` after. A
  long-running programme may hold several plans in one directory; `screen-refinement/` has one per screen.
- `.design/<screen>/`: screen-refinement canvases (`.dc.html` artboards + `canvas.json`).

Every `.md` file in `docs/` starts with YAML frontmatter, except the log entries and gate files, which are
parts of a page. The plan and design templates are in
`docs/process.md`; `status` is `planned`, `in-progress`, `complete`, `implemented` or `superseded`. Any
other doc uses:

```yaml
---
type: guide          # or: reference, overview, home
tags:
  - type/guide
---
```

Inside `docs/`, link `.md` files with `[[wikilinks]]` (filename without extension) for Obsidian, and put
other files (`.kt`, `.toml`, `.kts`) in backticks, because Obsidian cannot open them. This file uses real
paths, so that Claude can open them without searching.

## Working agreement

- **Clarify first**: if the request is ambiguous, ask before proceeding.
- **Follow the process**: `docs/process.md`. `/land` covers the PR, the merge and the clean-up.
- **Read before changing**: examine the existing code first.
- **Incremental builds**: build after each layer (deps → models → VM → UI → tests).
- **Explain as you go**: before each layer, briefly say what and why.
- **Stay focused**: no drive-by refactors; only the requested change.
- **Use the version catalog**: never hardcode dependency versions.

### When to stop and ask

With the maintainer present, ask in these cases. In an unattended run, the tiers in `docs/process.md`
say what may go ahead and what must wait.

- The request is ambiguous or has multiple valid interpretations.
- Multiple approaches exist — present the options with trade-offs.
- A design decision will significantly affect future features.
- Scope boundaries are unclear.

### Before calling work complete

- [ ] All four gates pass
- [ ] Naming conventions and the testable composable pattern followed, no hardcoded strings
- [ ] Design doc written (if applicable)
- [ ] For any visible change: COMPARE against the drawing, on a device

## Current state

`docs/status.md` holds it. **Live numbers are computed, not written here**: a `SessionStart` hook runs
`scripts/facts.sh --offline` (branch, worktrees, schema version, test counts, files over the line cap)
into every session, and `bash scripts/facts.sh` adds GitHub (last CI Main, latest release, open issues a
code commit already names). Never hand-copy a count or a library version into this file: every copy has drifted.
