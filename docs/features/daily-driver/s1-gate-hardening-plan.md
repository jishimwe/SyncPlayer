---
type: plan
feature: daily-driver
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/daily-driver
---

# S1 second half — make `checkFirestoreKeepRules` discover its own subjects — plan (issue #127)

**Written**: 2026-09-22, against `b2a4c14` on `main`. The originating analysis is
[[s1-firestore-keep-plan]] and [[daily-driver-roadmap]] § S1; issue #127.

> **This is a handoff spec.** It is written to be executed by someone — or some agent — with no
> access to the conversation that produced it. Everything needed is in this document. If something
> here is ambiguous or looks wrong, **stop and ask**; do not fill the gap with your own judgement.
> Read `AGENTS.md` at the repo root before your first tool call.

---

## Context

#127's headline fix **already landed**. Do not re-do it:

- `app/proguard-rules.pro:70-76` keeps `com.jpishimwe.syncplayer.data.sync.Firestore**` and its
  no-arg constructor (`531a651`).
- `-keepattributes SourceFile,LineNumberTable` is uncommented (`app/proguard-rules.pro:17`).
- `checkFirestoreKeepRules` exists (`app/build.gradle.kts:206`), depends on `assembleRelease`,
  parses the release `mapping.txt`, and runs in CI — `.github/workflows/ci-shared.yml:74` and
  `.github/workflows/release.yml:62`.

A fresh local `mapping.txt` confirms the fix holds today:

```
com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata -> com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata:
    32:32:void <init>():0:0 -> <init>
    0:2:int getPlayCount():9:9 -> getPlayCount
```

**What is left is the gate, not the fix.** It has three defects, and one of them has a deadline.

### D1 — the gate hardcodes its subjects, and #93 is about to walk past it

`checkFirestoreKeepRules` carries a literal `mapOf` of four class names and their field lists
(`app/build.gradle.kts:218-235`). Branch `feat/93-library-hygiene` (commit `89ffc6b`, checked out
at `C:/Users/ishim/AndroidStudioProjects/SyncPlayer-93-hygiene`) adds to `FirestoreModels.kt`:

- a **fifth document class**, `FirestoreArtistAlias(variant, canonical, lastModified, deletedAt)`;
- **five new fields** on `FirestoreSongMetadata`: `hiddenAt`, `overrideTitle`, `overrideArtist`,
  `overrideAlbumArtist`, `overrideAlbum`.

`git diff --stat main...feat/93-library-hygiene -- app/build.gradle.kts app/proguard-rules.pro`
is **empty**. The `Firestore**` wildcard keep rule does cover the new class, so the *fix* holds —
but the gate would report green having verified nothing whatsoever about any of it. That is the
same "a gate that silently measures zero classes" failure its own sibling
`checkWidgetCallbackKeepRules` was written to avoid, by discovering its subjects from source.

**This is why the work is scheduled now: it must land on `main` before #93 merges**, so that #93
arrives into a gate that already covers it and no one has to remember to widen a list.

### D2 — the no-arg constructor is never asserted

#127 names two failure shapes, and the second is a *stripped constructor*: Firestore's
`CustomClassMapper` needs `<init>()`, Kotlin synthesises it only because every parameter has a
default, and R8 may drop it as unreachable. `checkWidgetCallbackKeepRules` asserts exactly this for
its own callbacks. `checkFirestoreKeepRules` does not check it at all.

### D3 — the field assertion is vacuously green

R8 omits **unrenamed** members from `mapping.txt`. `FirestoreSongMetadata`'s section contains
`<init>` and four getters and **no field lines at all**. So

```kotlin
val fLine = members.find { !it.contains("(") && … }
if (fLine != null) { /* compare */ }
```

never fires in the happy path. The check is *correct* — a renamed field does appear, and is caught
— but nothing about the fields is positively verified, and a reader of the task reasonably believes
otherwise. The getter assertion is the only one carrying weight today.

---

## Do not touch

Binding. Everything in this list is deliberate as it stands:

- **`app/proguard-rules.pro`.** The wildcard already covers `FirestoreArtistAlias` and anything
  else named `Firestore*` in that package. Your job is to *verify* the rules, not to edit them.
  (You will edit the file temporarily to prove the gate goes red — see Tasks 4 and 5 — and you
  will restore it exactly.)
- **`checkWidgetCallbackKeepRules`** (`app/build.gradle.kts:312`). It is your template. Read it in
  full before writing a line. Do not change it, do not merge the two tasks, do not factor out a
  shared helper between them — they assert different things about different reflection mechanisms
  and their failure messages are written for different readers.
- **Do not extract the tasks into a separate `.gradle.kts` script plugin.** A `.gradle.kts` with
  top-level functions applied via `apply(from = …)` fails `lintVitalAnalyzeRelease` in this
  project. `app/build.gradle.kts` is 400 lines and stays one file; the 300-line source cap in
  `CLAUDE.md` does not apply to it.
- **`testBuildType` stays unset** (defaults to `debug`). Setting it to `release` would silently
  move `assembleDebugAndroidTest` / `connectedAndroidTest` off debug and break an existing gate.
- **`FirestoreModelsKt` and `isDeleted`.** `isDeleted` is a top-level extension property on a file
  facade, resolved at compile time, never reflectively. R8 removing the facade outright is correct
  and harmless. Your discovery must **not** pick it up and must not assert anything about it.
- **`FirestorePlaylist.deletedAt` stays `Long?`.** Its nullability is documented as deliberate.
- **`baselineProfile { dexLayoutOptimization = false }`.** A prior R8 miscompile workaround.
- **A JVM round-trip test through `CustomClassMapper` is out of scope.** It would run against
  unminified classes, so it gates a *model* mistake, not an R8 one. It is a reasonable separate
  piece of work; it is not this one. Do not add it.
- **No `.md` file is a deliverable.** Do not edit `CLAUDE.md`, `docs/status.md`,
  `daily-driver-roadmap.md`, or this plan. Docs reconciliation and the design doc are handled
  separately, not by you.
- **Do not merge, do not push, do not touch `origin`, do not close the issue.** Stop at a local
  commit on your branch and report. See Landing.
- **Never run `.\gradlew.bat --stop`.** Four worktrees are live on this machine and parallel
  sessions share the daemon. If you hit a file lock, say so and stop.
- **Do not touch `feat/93-library-hygiene` or its worktree.** Read from it if you like; change
  nothing in it.

---

## Approach

One task, rewritten: `checkFirestoreKeepRules` in `app/build.gradle.kts`. It keeps its name, its
`verification` group, its `dependsOn("assembleRelease")`, and its `inputs.file(mappingFile)`. It
gains `inputs.dir(sourceDir)` for `src/main/java`, exactly as the widget gate has.

### 1. Discover the subjects from source

Walk `app/src/main/java` for `.kt` files, same shape as the widget gate's walk. In each file, find
every **`data class` whose name starts with `Firestore`**, and record its package, its name, and
the **names of its constructor properties**.

Two parsing traps, both real in the current file, both of which a naive implementation gets wrong:

- **A constructor parameter list contains parentheses.**
  `val songs: List<FirestorePlaylistSong> = emptyList(),` means you cannot take the text up to the
  first `)`. Walk the string from the `(` that opens the parameter list and count paren depth; the
  list ends at the `)` that returns depth to zero.
- **A parameter list contains commas inside type arguments.** Split the captured text on commas
  **at depth zero only** (counting `(`/`)` and `<`/`>`), not on every comma. `Map<String, Int>`
  does not exist in the file today and #93 does not add one; write it correctly anyway.

For each depth-zero segment, take the identifier after `val ` or `var ` and before `:`. That name
is all you need — never parse the type.

**Two guards, both mandatory:**

- **Empty discovery is a failure, not a pass.** If the walk finds zero `Firestore*` data classes,
  throw. A gate that silently verifies nothing is the exact bug this task exists to catch, and the
  widget gate already states this in a comment worth matching in tone.
- **A model outside `com.jpishimwe.syncplayer.data.sync` is a failure.** The keep rule is
  package-scoped (`…data.sync.Firestore**`), so a `Firestore*` document class declared anywhere
  else is *unprotected by construction* and R8 will rename it. Fail naming the class and its
  package, and say that either the class moves into `data.sync` or the keep rule widens — do not
  guess which.

### 2. Assert against the mapping file, per discovered class

Keep the existing single-pass parse of `mapping.txt` (header lines are unindented, contain `" -> "`
and end with `:`; member lines are indented). For each discovered class:

1. **Present** — absent from `mapping.txt` means R8 removed it outright, which is the *worse*
   failure and the reason presence is asserted before identity.
2. **Maps to itself** — `…FirestoreX -> …FirestoreX`.
3. **`<init>()` survived** — a member line containing `<init>()`. This is D2. Constructors are
   never renamed, so presence is the whole question. The real line reads
   `32:32:void <init>():0:0 -> <init>`; matching `<init>()` as a substring is enough, and is what
   the widget gate does.
4. **Per discovered property, the getter is present and unrenamed.** Derive the getter name as
   `get` + the property name with its first character uppercased — **except** a property whose name
   already starts with `is` followed by an uppercase letter, whose getter is the property name
   itself. No such property exists today and #93 adds none; handle it so the gate does not
   false-fail the day one appears.
5. **Per discovered property, the field — if it appears — is unrenamed.** Keep this check and
   **add a comment stating why it cannot be made positive**: R8 omits unrenamed members, so a kept
   class lists no fields at all and this assertion only ever fires on the failure path. That
   comment is D3's deliverable. Do not convert it into a presence assertion — that would fail on a
   correctly-kept class.

### 3. Report what was checked

On failure, follow the widget gate's message shape and include the subject count:
`"Firestore keep rules verification failed (checked N):"` followed by one `  - ` line per error.
The count is what makes a shrinking gate visible in a log.

---

## Tasks

Build after each step. Do not write everything and verify once at the end. `assembleRelease` is
slow — expect the first run to dominate, and later runs to be up-to-date unless sources changed.

1. **Baseline.** Run `.\gradlew.bat :app:checkFirestoreKeepRules` unchanged on `main`. It must be
   **green**. Paste the output. If it is red, stop and report — the premise of this plan is that
   the fix is in and only the gate is weak.

2. **Prove D1 on the current gate.** Add a throwaway model to
   `app/src/main/java/com/jpishimwe/syncplayer/data/sync/FirestoreModels.kt`:

   ```kotlin
   data class FirestoreProbe(val probeField: String = "")
   ```

   Re-run the task. It must still be **green** — that is the defect: a new document class went
   completely unverified. Paste it. **Leave the probe in place**; you need it through task 5.

3. **Rewrite the task** per Approach. Run it. It must be **green**, and must now be checking
   **five** classes including `FirestoreProbe`. Paste the output. Make the count visible even on
   success if that is the only way to show it — a one-line `logger.lifecycle` is acceptable.

4. **Prove the new gate goes red on a rename.** Comment out both keep-rule stanzas in
   `app/proguard-rules.pro` (lines 70-76). Re-run. It must be **red**, naming all five classes as
   renamed. Paste it. Restore the file exactly, re-run, confirm green again. **A gate that has
   never been observed failing is not a gate.**

5. **Prove D2's assertion is real.** Replace the `-keep class … { *; }` stanza with a members-free
   form — `-keep class com.jpishimwe.syncplayer.data.sync.Firestore**` — and remove the
   `-keepclassmembers … <init>()` stanza. R8 then keeps the names and is free to strip the members.
   Re-run. It must be **red** on stripped constructors and/or renamed getters. Paste it. Restore
   the file exactly and confirm green.

   *If it comes back green*, R8 kept the members anyway for reachability reasons. Do not paper over
   it: say so explicitly in your report, paste the mapping section you inspected, and state that
   the constructor assertion is therefore unproven. Do not invent a different experiment.

6. **Prove the off-package guard.** Move `FirestoreProbe` into
   `app/src/main/java/com/jpishimwe/syncplayer/model/` (adjusting its `package` line). Re-run. It
   must be **red**, naming the class and its package. Paste it. Then **delete `FirestoreProbe`
   entirely** and confirm `FirestoreModels.kt` matches `main` — `git diff` on that file must be
   empty before you commit.

7. **Run the four offline gates**, plus the task itself:

   ```
   .\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
   .\gradlew.bat :app:checkFirestoreKeepRules :app:checkWidgetCallbackKeepRules
   ```

   `checkWidgetCallbackKeepRules` is in that list because you share a `mapping.txt` with it and a
   regression there would be yours to notice.

8. **Commit on the branch and stop.** See Landing.

---

## Verification

Copy-pasteable, with the expected result. The local shell is **Windows** — `.\gradlew.bat`, never
`./gradlew`. The `./gradlew` form in the CI YAML is for Ubuntu and is correct there; do not "fix"
it.

```
.\gradlew.bat :app:checkFirestoreKeepRules
```

→ **BUILD SUCCESSFUL**, having checked **four** classes on a clean tree (five while the probe is
in).

```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

→ all four succeed. The unit suite is **507 tests** on `main` at `b2a4c14`. This task adds no unit
tests, so report **507**; if you get a different number, say the number you actually got and stop
— do not assume it is fine.

Then, by hand, confirm in `app/build/outputs/mapping/release/mapping.txt` that the section still
reads:

```
com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata -> com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata:
    32:32:void <init>():0:0 -> <init>
    0:2:int getPlayCount():9:9 -> getPlayCount
```

**Not in scope to verify**, and do not attempt it: an end-to-end two-device sync. That needs two
signed-in devices and a real Firestore project. It is the user's manual acceptance step and it
remains open after this lands.

---

## Landing

- Branch **`fix/127-gate-hardening`**, cut from `main` at `b2a4c14`.
- **Verify the branch immediately before committing** (`git rev-parse --abbrev-ref HEAD`). Parallel
  sessions move `HEAD` in this repo and a commit has landed on `main` despite a `checkout -b`.
- One commit. Suggested message:

  ```
  build(sync): discover the Firestore keep-rule gate's own subjects (#127)

  checkFirestoreKeepRules carried a hardcoded list of four document classes and
  their fields, so a fifth model or a new field was verified by nothing. #93 adds
  both. Discover Firestore* data classes and their constructor properties from
  source instead, assert the no-arg constructor CustomClassMapper needs, and fail
  on a model declared outside the package the keep rule covers.
  ```

- **Then stop.** Do not merge, do not push, do not open a PR, do not close #127. Report back with:
  the pasted output from tasks 1-7, the count of classes the gate now checks, the unit test number,
  and `git diff --stat main...HEAD`.

---

## Handoff notes

- **Four worktrees are live** (`git worktree list`), one of them `feat/93-library-hygiene`. Never
  run `.\gradlew.bat --stop`; parallel sessions share the daemon.
- **A fresh worktree cannot build** until `local.properties` and `google-services.json` — both
  gitignored — are copied in. If you create one, copy them; if `assembleRelease` fails on a missing
  Google services file, that is why.
- **`assembleRelease` works locally**; it is slow, not blocked. A `mapping.txt` from 2026-09-19 is
  already in `app/build/outputs/mapping/release/`, so a stale file can make a broken gate look
  green. Confirm the task actually re-ran R8 rather than reading yesterday's output.
- **The consumer is #93.** Once this is on `main`, `feat/93-library-hygiene` needs no gate edit at
  all — `FirestoreArtistAlias` and the five new `FirestoreSongMetadata` fields are picked up by
  discovery. That is the whole point; do not pre-add them to any list.
