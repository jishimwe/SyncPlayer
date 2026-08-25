---
type: reference
feature: library-restyle
status: active
tags:
  - type/reference
  - status/active
  - feature/library-restyle
---

# Wave 4 — session handoff prompt

> Paste the block in §The prompt into a fresh session. Everything below it is context for whoever
> is holding the session, not for the model.
>
> **This page deliberately contains almost no facts about the code.** [[wave-0-prompt]] embedded
> five "verified facts" and three were wrong by the time it was used; the plan is the single source
> of truth, and it is kept corrected. What this page carries is the things the plan does *not*:
> the environment, the git hazards, and the working method that Waves 1–3 arrived at.

## The prompt

```
Continue the library-restyle feature in this repo. Wave 4 is next.

Read docs/features/library-restyle/library-restyle-plan.md first — it is the
specification and it is kept accurate. Read, in this order:

  1. The "Plan health" block at the top of ## Tasks — it tells you which waves
     have been design-reviewed and which have not.
  2. ## Approach → ### Decisions and ### Visual specification. These are global
     rules that apply to every screen. You will need them explicitly; see the
     warning below about how they get missed.
  3. ### Wave 4 — Grids (tasks 24, 25, 25a, 26).
  4. Skim Wave 2's and Wave 3's task write-ups. Not for their content, but
     because several Wave 4 sub-tasks depend on components and decisions those
     waves produced, and the write-ups say which.

DO NOT START IMPLEMENTING.

Wave 4 has never been design-reviewed. Waves 1, 2 and 3 all show the same
pattern: where a wave was reviewed BEFORE implementation, implementation was
close to mechanical; where it was reviewed DURING implementation (task 16,
task 19), it cost corrections mid-flight and the plan had to be rewritten
around what was found. Wave 4's tasks are one-liners of the same kind that
turned out, on inspection, to name components that do not exist, to describe
behaviour the platform does not have, and to leave design decisions unstated.

So your first job is the design review, not the code. For tasks 24, 25 and
25a, check every claim against the actual source and ask of each instruction:
is this implementable and well-designed AS WRITTEN? Specifically hunt for:

  - Symbols cited by their file name rather than their real name, or that live
    in a different file than the task says. This has happened three times in
    this plan already.
  - Instructions derived by grepping a VALUE rather than a ROLE — e.g. "fix the
    36dp buttons" where one of the matches was not a button.
  - Design decisions the task assumes are settled but which §Visual
    specification does not actually make.
  - Things a task deletes without noticing it is deleting a signal, not just
    decoration.
  - Cross-task ordering: task 25a deletes a component whose callers other tasks
    remove. Grep for callers before trusting any deletion.

Then write the findings into the plan as an expanded spec — sub-tasks 24a,
24b, 25a… — in the same voice and shape as the Wave 2 and Wave 3 task
write-ups already in that file. Mark genuine design decisions with ⚑ and ASK
ME about them rather than deciding alone; the ⚑ points in earlier waves were
all decided by a human, and the plan records them as ⛑ DECIDED.

Commit that spec on its own before writing any implementation code.

## Standing decisions Wave 4 must honour

These were decided in earlier waves and are binding. The plan has the detail
and the reasoning; do not re-derive or re-open them.

  - Semantic accent is LocalExtendedColorScheme.current.accentColor.color,
    NEVER brandAccent. And §Visual specification names the five places accent
    may appear and says "nowhere else" — Wave 3 shipped a defect by adding the
    accent where a task told it to without also removing it where the rule
    forbids it. Task 24 and 25 restyle rows/tiles that are very likely to have
    the same problem. Check explicitly.
  - LibraryStrip mounts as a sibling in a Column ABOVE the list, never as an
    overlay feeding its height into contentPadding. See task 16f for why —
    it is a real Compose behaviour, not a preference.
  - Letter grouping uses List<T>.letterRuns in util/LetterKey.kt, never
    groupBy. See task 16g for why. String.toLetterKey() is the empty-safe form.
  - Reuse Song.matchesFilter (util/SongFilter.kt) for any in-memory filtering;
    it deliberately mirrors SongDao.searchSongs and there is a test pinning
    that parity.
  - A screen holding its own unfiltered list needs no COUNT(*) query for the
    strip's "n of N" — see task 19d. Do not follow 14c's DAO approach there.
  - Any screen that gains the strip needs its empty_* string split in two: an
    empty collection and a filter that matched nothing are different messages.
  - Row geometry is 64dp with 40dp artwork (SongItem defines the shared row).
  - User-visible counts are plurals resources, not format strings — "1 Songs"
    shipped once already.

## Environment

  - Windows. Use .\gradlew.bat, and PowerShell for shell work.
  - Verify with:
      .\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
    All four must pass before any commit.
  - Unit tests are at 249 passing / 0 failures. That number must not drop.
    Count them with:
      grep -ho 'tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*" errors="[0-9]*"' app/build/test-results/testDebugUnitTest/*.xml | awk -F'"' '{t+=$2;f+=$6;e+=$8} END {print t,f,e}'
  - A device may or may not be attached. Check with `adb devices` first; if it
    is empty but the hardware is plugged in, `adb reconnect offline` then wait —
    that is what it took on 2026-08-25.
      * With a device: run `.\gradlew.bat --offline connectedDebugAndroidTest`.
        The suite is at 101 passing / 0 failures.
      * Without one: instrumented tests must still COMPILE
        (assembleDebugAndroidTest), and you must not report anything as
        visually verified.
  - The device used on 2026-08-25 was a Galaxy Tab S11 Ultra: a 1056dp-wide
    viewport, while the plan is designed against ~640dp. Logic verifies fine
    there; proportions do not. For anything density-sensitive, override with
    `adb shell wm size 1080x2400` + `wm density 420`, and reset afterwards with
    `wm size reset` + `wm density reset`.
  - Prefer putting logic in pure, non-composable functions and unit-testing it.
    That is the only coverage that actually runs here — it is why letterRuns
    and matchesFilter live in util/.

## Git

  - The working tree has unrelated dirty files that must NEVER be committed:
    .idea/*, .obsidian/*, settings.gradle.kts, gradle/gradle-daemon-jvm.properties,
    docs/features/android-auto/*, and a STAGED DELETION of Untitled.base sitting
    in the index.
  - Therefore never run bare `git commit`, `git commit -a`, or `git add -A`.
    Always commit with an explicit pathspec:
      git commit -m "<message>" -- <path> <path>
    New files need `git add <path>` first — a pathspec commit cannot pick up
    untracked files.
  - Commit code and plan updates separately, one commit per task, as Waves 2
    and 3 did.
  - Message style: conventional-commit subject, then prose paragraphs on WHY,
    wrapped ~72 chars, ASCII -- rather than em dashes. State build/ktlint/test
    results and that instrumented tests are UNRUN. End every message with:
      Co-Authored-By: Claude Opus 5 <noreply@anthropic.com>
      Claude-Session: <this session's URL>
  - Work on main, as every prior wave commit has.
```

## Why the prompt is shaped this way

Wave 4 is the last wave that changes pixels, and it is the only remaining one whose tasks were
never given a second read. Waves 2 and 3 each produced defects that a review caught cheaply and
that implementation would have caught expensively:

| Found by | Cost |
|---|---|
| Wave 1 spec pass (`346ed05`), before code | Tasks 8–12 rewritten; implementation then landed as written |
| Wave 2 review, before code | Five findings, incl. a component that did not exist |
| Wave 2 *during* code (tasks 16, 18) | Two spec instructions were wrong; the plan needed rewriting mid-wave |
| Wave 3 tasks 20/21 review, before code | Two non-existent symbols, one damaging instruction, four unstated decisions |
| Wave 3 task 19, *during* code | Six corrections, with the file already open |

The prompt therefore spends its first paragraph forbidding implementation, which is the single
highest-value instruction on the page.

## Open items Wave 4 inherits

Not blockers, but they will come up:

- **`AlphabeticalIndexSidebar` deletion (25a) is the wave's one irreversible step.** Its callers are
  removed by tasks 16 (done), 24 and 25. Grep before deleting.
- **`SortFilterBar`'s last two callers** are the Albums and Artists screens. It dies with them.
- **`displaySmall` is down to three consumers**; tasks 24 and 25 remove two more, after which
  `CustomTabRow` is the only one left and the role can finally be retargeted. Wave 5 wants to know.
- **The case-sensitive sort comparators** are still unfixed and now affect more screens. The
  recommendation is a `java.text.Collator`, in its own commit, not folded into a restyle.
- **Waves 1–3 are now verified on a device (2026-08-25)** — 101 instrumented tests passed on first
  ever run, and tasks 18 and 23's manual checklists are worked through. Two Wave 3 items remain
  open, both needing library state the test device lacked: the 2×2 collage at 20dp cells (needs a
  playlist of four or more), and Paused-vs-Default on a playlist row. **Light theme is still
  unobserved** on every wave.
- **Everything so far was verified at 1056dp, not the ~640dp the plan designs for.** The §Context
  measurements — 180dp of chrome in a 640dp viewport, tab labels sliced mid-word — cannot reproduce
  on a tablet and are not closed. Task 26's manual pass should use a phone-sized `wm` override.
