# AGENTS.md — SyncPlayer

Rules for any coding agent working in this repo. Read this file first, in full, before your
first tool call.

SyncPlayer is a local audio player for Android that syncs metadata (play counts, playlists,
favourites) across devices through Firebase. Syncing with other music players is planned (Phase 8): the
`SyncProvider` plugin interface it needs is not in the code yet.
It is a local player and a metadata hub — **it does not stream, and adding a streaming playback
path is out of scope**, not a backlog item.

- **Package**: `com.jpishimwe.syncplayer`
- **Min SDK 34 / Target 36 / Compile 37.1**, Kotlin 2.4.10, AGP 9.3.2, Gradle 9.5.0
- Jetpack Compose + Material 3, MVVM, single Activity, Hilt, Room, Media3, Firebase

---

## 1. Build and verify

This is **Windows**. Use `.\gradlew.bat` in PowerShell and `./gradlew.bat` in Git Bash, where the backslash
form fails. Never `./gradlew`.

The four offline gates. All four must pass before you report any work complete:

```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Rules about verification:

- **A filtered run is never a gate.** `testDebugUnitTest --tests "*FooTest*"` is fine while you iterate (the
  combined `test` task rejects `--tests`), but run the whole unit suite before you report.
- **Do not report success from a partial build.** Paste the real Gradle output back. If a gate
  did not run, say that it did not run.
- `.\gradlew.bat ktlintFormat` auto-fixes most lint failures. Run it before `ktlintCheck`.
- `.\gradlew.bat --stop` kills daemons if you hit a file lock.
- Build after **each layer** (deps → models → repo/DI → ViewModel → UI → tests). Never write every
  file and build once at the end.
- A UI or animation change is **not verified** by any test in this suite — icons and restyles never
  reach the semantics tree. `assembleDebug` passing is the floor, not proof. Say so rather than
  claiming a visual change works.

---

## 2. Scope discipline

The single most important rule in this file: **do only the task you were given.**

- **No drive-by refactors.** No renames, no reformatting, no "while I was here" cleanups, no
  tidying of code you did not have to change.
- **Never delete debug logs** (`Log.d`, `Log.e`, …). They are runtime evidence, not noise.
- **Never delete commented-out code.** It was left deliberately. Ask what it means.
- **Do not clean code that is not working yet.** Clean only after it builds, passes, and is
  confirmed correct. Do not tidy the crime scene mid-investigation.
- **Do not add features that were not in the spec**, however obvious the improvement seems.
- If you believe the spec is wrong, **say so and stop** — do not implement your own better idea.
- Before rewriting any existing file, state line by line what you are changing and why, *before*
  you write it.

If your task has a plan doc, that doc's **Do not touch** section is binding. Anything not named in
its Scope is out of scope.

## 3. Work from the spec; documentation is not yours to write

**Your task has a plan doc. Find it and read it before doing anything else.** It lives in
`docs/features/<feature>/`, and the task you were given names it. If you cannot find it, **stop and
ask for the path** — do not write your own. A plan you wrote yourself is not a spec; it is a guess
wearing a spec's clothes, and it will be missing the constraints that matter.

If you believe the spec is incomplete or wrong, say so and stop. Do not silently supersede it.

**Your own plan artifact is fine — and expected.** Agent tools generate an internal implementation
plan or task list to work through and to show the user for approval. Keep doing that. Two rules:

- It must **restate** the plan doc, not re-derive the problem from scratch. If your task list
  disagrees with the plan doc, the plan doc wins and you should be asking a question.
- It stays in your tool's own artifact store. **It never becomes a file in this repo.**

**Do not create or edit any `.md` file in the repo**, including `CLAUDE.md`, `README.md`,
`docs/status.md`, `docs/features/**`, or a design doc — unless your spec explicitly names that
markdown file as a deliverable. Plans and design docs are written separately, often at the same
time you are working, and editing them causes merge conflicts that bury the actual diff.

Write **code and tests only**: `.kt`, `.kts`, `.pro`, `.toml`, `.xml`, and CI YAML when the spec
says so.

## 3a. Check you are in the right directory

Tasks are often handed off in a **git worktree** — a separate checkout beside the main one, with
its own branch. The plan doc and this file may exist only there.

Before starting, confirm the checkout you are in is the one the task meant:

```
git rev-parse --abbrev-ref HEAD     # the branch named in your task?
git status --short                  # a large diff you did not create means WRONG DIRECTORY
```

A working tree full of unrelated modified files is not yours to build on. **Stop and ask.**

---

## 4. Code conventions

Full detail in `docs/style-guide.md` (project) and `docs/coding-guidelines.md` (official
Android/Compose). The rules that get broken most often:

**Naming**

- Composables `PascalCase` (`LibraryScreen`); ViewModels `FeatureViewModel`; repositories
  `FeatureRepository`; state `FeatureUiState`.

**Structure**

- One screen or component per file; its `Content` variant and its sections may share a file. ViewModels
  live in the same package as their screen.
- **Max 300 lines per file.** Split along a real seam, not arbitrarily. Four files are exempt by
  prior decision — `data/PlayerRepositoryImpl.kt`, `ui/components/PlayerControls.kt`,
  `ui/navigation/NavGraph.kt`, `ui/components/MiniPlayerSections.kt` — do not split those.
- Every `FooScreen()` needs a `FooScreenContent()` taking hoisted state, so it can be tested.

**Patterns**

- ViewModels own state; composables receive it. `StateFlow`, never `LiveData`.
- Sealed interfaces for state variants and events. One `onEvent` entry point per ViewModel.
- No XML layouts. No Fragments.
- **No hardcoded user-facing strings** — everything goes in `strings.xml`.
- No Context-dependent code (CredentialManager, ActivityResultLauncher) inside ViewModels — keep
  it in composables and pass results back as events.
- Room: never `fallbackToDestructiveMigration`. Write an explicit `Migration`.

**Dependencies**

- `gradle/libs.versions.toml` is the only place a version may appear. **Never hardcode a version**
  in a `build.gradle.kts`.
- Adding a new dependency needs its compatibility with AGP 9 / Kotlin 2.4.10 verified first. This
  toolchain is unusually strict: Hilt must be ≥ 2.59, KSP ≥ 2.3.4, and versions move together.
  See `docs/dependencies.md`.

---

## 5. Project layout

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/            # Screens, composables, ViewModels
│   ├── theme/ components/ shared/
│   ├── home/ player/ albumdetail/ artistdetail/ playlists/ settings/
│   ├── songdetails/ rating/ selection/ permission/
│   ├── navigation/   # NavGraph and routes
│   └── widget/       # Glance home screen widget
├── service/       # PlaybackService, MediaBrowseTree
├── util/          # Non-UI utilities
├── data/          # Repositories, local/ (Room), m3u/, remote/, sync/
├── model/         # Song, Album, Artist, PlaybackState
└── di/            # Hilt modules

baselineprofile/   # Macrobenchmark module: profile generator + StartupBenchmark
```

Reference docs: `docs/architecture.md`, `docs/style-guide.md`, `docs/dependencies.md`,
`docs/process.md`. Do not edit them.

---

## 6. Commits

```
<type>(<scope>): <subject>

<body>
```

**Types**: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `build`
**Scopes**: `library`, `playback`, `playlists`, `metadata`, `sync`, `ui`, `db`, `nav`, `settings`

Commit only code that compiles. Do not commit unless you were asked to.

---

## 7. When to stop and ask

Stop and ask rather than guessing when:

- The spec is ambiguous or admits two readings that produce different code.
- The spec appears to be wrong, or contradicts what you find in the code.
- Doing the task properly requires changing a file the spec did not mention.
- A gate fails for a reason that looks unrelated to your change.

Stopping with a clear question is a good outcome. Guessing and reporting success is not.
