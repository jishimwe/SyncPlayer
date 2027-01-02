---
type: guide
tags:
  - type/guide
---

# Implementation Process

How a change goes from an idea or an issue to `main`. Eight stages, each with one line that says when
it is done. A screen redesign also follows [[screen-refinement-prompt]], which is mandatory.

**Plan → Branch → Build → Gates → Device → Merge → CI → Record**

## Who decides

Every change has a tier. The files it touches set the **minimum**, and it can only be raised. The
full table is in [[orchestrator-plan]].

| Tier | Typical work | Who decides | When |
|------|--------------|-------------|------|
| **1** | Refactors, tests, docs, a bug fix with one clear correct behaviour | The agent | Noted in the comment closing the issue |
| **2** | Visible UI, dependencies, build, CI, database schema | The maintainer | At the PR: merging or approving it |
| **3** | Sync, Firestore rules, deleting user data, scope changes, redesigns | The maintainer | Before any code, on a decision page |

**Attended session** (the maintainer is there): ask instead of assuming, one question at a time, and
wait for approval of a plan before coding. **Unattended run**: tier 1 goes ahead, tier 2 stops at the
PR, tier 3 stops at the decision page. Releases, tags and signing keys are never unattended.

Stop and ask, in either mode, when the request can be read in more than one way, when the scope is
unclear, or when a choice will shape later features.

---

## 1. Plan

- Check the work is still needed: open issues often lag. Search `git log origin/main`, local `main`
  and open PRs for the issue number and the files it names.
- Read the existing code before proposing anything.
- A new feature or significant change gets `docs/features/<feature>/<feature>-plan.md` (template
  below). A small fix needs only the issue.
- Resolve open questions **one at a time**, with options grounded in the code and a recommendation.
- New or updated dependency: check the latest stable version, its group and artifact name, and that
  it works with the AGP and Kotlin versions in `gradle/libs.versions.toml`. See [[dependencies]].
- Name anything only the maintainer can do, such as console setup or keys.
- A limit of an outside service, such as Firestore or GitHub, needs a link to its current docs, in
  questions, PRs and reviews. A comment in our code is no proof.

**Done when** the decisions are made by whoever the tier says, and written down.

## 2. Branch

- One issue, one branch, one worktree, one PR. Branch from fresh `origin/main`, named
  `<type>/<issue>-<slug>`.
- A fresh worktree cannot build until `local.properties` and `app/google-services.json` are copied in
  from the main checkout. Both are gitignored.
- Other sessions share this repo. Never use bare `git stash`, and never run `gradlew --stop` while
  another session may be building.

**Done when** `git status` is clean on a branch cut from the current `origin/main`.

## 3. Build

Work in layers, and run `.\gradlew.bat assembleDebug` after each. Never write every file before the
first build. Say briefly what each layer does and why.

1. **Dependencies and build config**, always through the version catalog
2. **Models and data**: entities, DAOs, migrations, repositories
3. **Dependency injection and ViewModel**: `StateFlow` state, sealed events
4. **UI**: `FooScreen()` plus a testable `FooScreenContent()`
5. **Tests**: ViewModel state changes, repositories, critical UI flows

Follow [[style-guide]] and [[architecture]]. Change only what was asked.

For a bug fix, run the new test on the old code and see it fail. If that isn't possible, the PR says so
under "Tested".

**Done when** the change is complete, has tests, and every layer compiled.

## 4. Gates

Commit, then run `bash scripts/gates.sh` (or `/gates`). The commit comes first because a run over
uncommitted code proves nothing about the commit, and the pre-push hook ignores it. The gate is the whole
suite: `testDebugUnitTest --tests "*FooTest*"` is fine while iterating, but a filtered run never counts.

**Done when** the script reports all four gates passed on the commit you will push. Quote its count;
never write one from memory.

## 5. Device

Needed for anything a unit test cannot see: UI, motion, playback, widget, sync, migrations.

- **The tablet only.** Use `bash scripts/device-test.sh run`, which backs the app up and restores it.
  Never call `connectedAndroidTest` directly: it uninstalls the app. The phone is the daily driver.
- A visible change needs a COMPARE against its drawing. No test can see a restyle.
- Judge motion and performance on a **release** build.
- Check which build is installed before measuring anything.

**Done when** the result is recorded, or the PR says plainly what is still owed and the same PR adds a
file for it in `docs/gates/`.

## 6. Merge

- Push the branch and open a PR. Its description opens with a **Decision** block: the choice in plain
  words, why, the alternatives, and how to undo it. Then what was tested, and what was not.
- `Closes #n` when the merge finishes the issue. `Refs #n` when device acceptance is still owed.
- Have a fresh `code-reviewer` agent review the diff before asking anyone to merge. Whoever wrote or
  directed the change does not review it. Effort: medium for tier 1, high for tiers 2 and 3.
- If the change touches `ui/`, `model/`, `data/local/`, `di/`, `LibraryReconciler.kt`, `res/`, `androidTest/`,
  `gradle/`, `gradle.properties`, a `*.gradle.kts` or an `AndroidManifest.xml`, `instrumented.yml` must be green
  on the branch first. It starts by itself with the PR, next to CI.
  CI only compiles the device tests, and the tablet's wide screen hides failures.
- Choices that a decision left open are listed in the PR. Anything that goes against the decision is not
  built; it goes back to the maintainer.
- Tier 1 needs green CI. Tier 2 and 3 also need the maintainer to merge or approve it.
- Merge commits only. Never force-push `main`, and never push to it directly.

**Done when** the PR is merged by the rule for its tier.

## 7. CI

CI Main runs after the merge. Read the result with `gh run view <id>`; the exit code of
`gh run watch` is not reliable. A red `main` comes before any other work: fix it or revert.

**Done when** CI Main is green on the merge commit. Docs-only merges do not run CI.

## 8. Record

- Comment on the issue: what landed, the decision taken, and anything still owed.
- A feature gets `<feature>-design.md`, describing what was **actually** built.
- Add a short entry as a new file, `docs/log/YYYY-MM/DD-ticket-short-name.md`. Update [[status]] if Now or
  Next changed; every check still owed is a file in `docs/gates/`. Run `node scripts/pages.mjs`, which
  refuses a file it cannot use. File defects as issues, not as prose.
- Delete the merged branch and its worktree. `/land` walks through stages 6 to 8.

**Done when** someone who missed the work could pick up from the issue, [[status]] and `docs/gates/` alone.

---

## Anti-patterns

- Writing all files before the first build, or skipping `assembleDebug` between layers
- Unrelated refactors, or features that are not in the approved plan
- Hardcoding dependency versions
- Copying code from old projects without adapting it
- Ignoring build warnings, or committing code that does not compile
- `fallbackToDestructiveMigration`. Write an explicit `Migration`
- Context-dependent code (CredentialManager, ActivityResultLauncher) in a ViewModel. Keep it in the
  composable and pass the result back as an event
- Removing debug logs. They are runtime evidence, so ask first
- Removing commented-out code. It was left on purpose; ask what it means
- Cleaning code that is not working yet. Get it built, tested and confirmed first
- Rewriting a file without first saying what changes and why
- Silencing a failing gate by disabling a test or suppressing a rule
- Reporting a size, colour or shape read from source. Measure the screen

## Plan template

```markdown
---
type: plan
feature: <feature-name>
status: planned
tags:
  - type/plan
  - status/planned
  - feature/<feature-name>
---

# <Feature Name> - Plan

## Context
[Why this is needed and what problem it solves]

## Scope
**Included:** [what is being built]
**Excluded:** [what is not]

## Approach
[What will be done, and why this over the alternatives]

## Tasks
1. [Concrete step]

## Dependencies
[New or updated libraries with verified versions, or delete this section]

## Open questions
[Anything undecided, or delete this section]

## Verification
[Gates, device checks, and how to see it working]
```

## Design template

```markdown
---
type: design
feature: <feature-name>
status: complete
tags:
  - type/design
  - status/complete
  - feature/<feature-name>
---

# <Feature Name> - Design

## Overview
[One paragraph: what was built]

## What was built
- `path/to/File.kt`: [brief description]

## Design decisions
- **Decision**: [what was chosen, why, and the trade-off]

## Known gaps
[Anything incomplete or deferred, with its issue number, or delete this section]
```
