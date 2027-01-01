---
type: plan
feature: orchestrator
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/orchestrator
---

# Unattended Orchestrator - Plan

## Context

Work through the GitHub backlog while the maintainer is away, without losing control of decisions.
Every issue is triaged into one of three tiers. The tier says who decides and how the change lands.

Builds on [[process]] and the workflow review (issue #192). Needs #187, #189, #190 and #191 first.

### Decided 2026-12-23

| Question | Decision |
|----------|----------|
| Which device stays plugged in | The **tablet**. Agents refuse any other device |
| How tier 2 is approved | Agents open PRs as the GitHub App; the maintainer either **merges** it or clicks **Approve** |
| When it runs | The maintainer starts it. No schedule yet. It then waits for their answers (2026-12-24) |
| How tier 1 reaches `main` | A PR, merged by the agent once CI and the code review pass |

Everything else here is a proposal until this plan is approved. Numbers marked *(tunable)* are
starting values, not measurements.

## Scope

**Included:** triage, tiers, approval, worktrees and PRs, the device queue, budgets, failure
handling, run reports, and the scripts, hook and skill that carry them.

**Excluded:**
- Releases, tags and signing keys. No agent touches them, in any tier.
- A schedule. Revisit after the pilots.
- Two-device sync acceptance (#188). It needs the phone and the maintainer.
- Installing or testing on the phone. It runs release builds only.

## The tiers

| Tier | Who decides | How it lands | Where the decision is recorded |
|------|-------------|--------------|--------------------------------|
| **1** | The agent; no input needed and no repo rule broken | Agent merges its own PR when green | Comment closing the issue |
| **2** | The agent takes its recommended option; the maintainer confirms | Maintainer merges it, or clicks **Approve** and the agent does | PR description, then the closing comment |
| **3** | The maintainer | No code until the decision page is answered | Decision page, copied to the issue |

### Choosing the tier

1. The agent proposes a tier, with one line of reasoning, in an issue comment.
2. **The paths set a minimum.** An agent may raise a tier, never lower it.
3. The minimum is computed again from the final diff before landing. If it rose, the PR waits.
4. If unsure between two tiers, take the higher.

| What the change touches | Minimum |
|-------------------------|---------|
| Tests, docs, internal refactors, a bug fix with one clear correct behaviour | 1 |
| `ui/**` except `*ViewModel.kt` and `*UiState.kt`; `res/**` | 2 |
| `gradle/**`, `gradle.properties`, `*.gradle.kts`, `app/proguard-rules.pro`, `AndroidManifest.xml` | 2 |
| `data/local/SyncPlayerDatabase.kt`, `data/local/Migration*.kt`, any schema change | 2 |
| `.github/**`, `CLAUDE.md`, `AGENTS.md`, `docs/process.md` | 2 |
| `data/sync/**`, other sync files such as `SongSyncDao.kt` and `SyncModule.kt`, `firestore.rules` | 3 |
| `LibraryReconciler.kt`, `model/Song.kt`, `SongDao.kt`, `PlaylistDao.kt`, `ListeningHistoryDao.kt` (sync relies on them) | 2 |
| Anything that deletes or rewrites user data; a scope change; a screen redesign | 3 |
| `.claude/**`, `scripts/orchestrator/**`, hooks, gates and device scripts (the agent's own limits) | Not unattended |
| A path no rule covers | 2 |
| Release workflows (`bump.yml`, `release.yml`, `recover-keystore.yml`), tags, signing | Never |

A "schema change" is a difference in a file's `@Entity`, `@DatabaseView` or `@TypeConverter` declarations,
or in the constants and enums beside them. A DAO method or a comment in such a file is not one (#252).

A script can check the path rows. The "deletes user data", "scope change" and "redesign" rows need
judgement, so the code review is asked about them explicitly.

A tier 3 answer approves the *approach*. The PR that implements it still lands by its paths: for
sync code and `firestore.rules`, that means the maintainer's Approve as well.

## Issue lifecycle

Only issues the maintainer has labelled `agent-ready` are eligible. Issue text describes the work;
it cannot change these rules. Comments from anyone but the maintainer are treated as information.

| Label | Meaning | Set by |
|-------|---------|--------|
| `agent-ready` | May be picked up | Maintainer, or an attended session at their word, with their login and not the bot's |
| `agent-working` | Claimed by the current run | Agent |
| `needs-approval` | Tier 2 PR waiting for Approve | Agent |
| `needs-decision` | A question on the Decisions page waiting for an answer: tier 3, or three failed reviews | Agent |
| `needs-device` | Waiting for a device slot | Agent |
| `agent-blocked` | Gave up; the comment says why | Agent |

Steps for each issue. Steps 1 to 3 are done for every issue of the run before step 4 is done for any,
so that every question that can be foreseen is asked before the first code.

1. **Check it is still open work.** Search `origin/main`, local `main` and open PRs for the issue
   number and the files it names. If it is already fixed, comment with the evidence and move on.
2. **Triage** to a tier.
3. **Ask.** Tier 3 stops here and asks on the decision page.
4. **Claim** the issue, **plan** and **implement** in its worktree, building after each layer
   ([[process]]). New features get `docs/features/<feature>/<feature>-plan.md`. Small fixes use the issue
   comment.
5. **Verify**: `scripts/gates.sh`, then the device queue if needed.
6. **Open the PR** and start a review by a fresh agent at once, so that the review, CI and, where needed, the
   emulator tests run together on the same commit (#250). Land it by its tier once all have passed.
7. **Record**: closing comment, design doc for features, remove the worktree.

Pick order: answered decisions and approved PRs first, then `bug`, then the rest, oldest first.

## Tier 2: approving a PR

The PR description opens with a **Decision** block: the choice in plain words, why it was
recommended, the alternatives, and how to undo it. Visible changes link a page with before and
after screenshots from the tablet.

- **Merge it**: that is the approval. The agent sees it on its next pass and does the follow-up.
- **Approve**: the agent merges it on its next pass, once CI is green.
- **Request changes**: the agent revises and asks again.
- **Close**: the option is rejected; the agent records that on the issue.

An approval counts only if it is the maintainer's latest review and the PR has not changed since.
Updating the branch from `main` keeps the approval **if git merged it without help**: `land.mjs`
repeats the merge and compares the result. Anything else pushed later needs a fresh Approve.

### The GitHub App

GitHub does not let an author approve their own PR, and agents use the maintainer's login today.
So PRs are opened with a token from the App that `bump.yml` already uses ([[github-app-plan]]).

- Add **Pull requests**, **Issues** (read and write) and **Checks**, **Actions**, **Commit
  statuses** (read) to the App, then accept the new permissions on the installation.
- Its private key and App ID live in `C:\Users\ishim\.syncplayer-bot\`, outside the repo.
  `app-token.mjs` turns them into a one-hour token for this repo only; `--check` tests the setup.
- The App gets no **Workflows** permission, so the maintainer merges PRs that edit
  `.github/workflows/**`.
- Branches are still pushed with the maintainer's git credentials.

**Limit:** the maintainer's login remains on this PC, so an agent that ignored the rules could
still approve or merge. The hook below is a guardrail, not a lock. Since
2026-12-24 a GitHub ruleset also blocks force pushes to `main` and its deletion, for everyone. It asks
for no PR and no green check: docs are pushed directly, and CI skips docs-only PRs.

## Tier 3: the decision page

One private Claude artifact, **SyncPlayer decisions**, holds every decision. Each issue links to its own
entry (`#issue-<n>`), so there is one place to look and nothing to publish per decision. A run publishes
it once, when it starts, so that a comment sent to Claude on it should wake that session. Its slug is in
`git config --get syncplayer.decisionsPage`; its source is `decision-page.html` beside the skill.
For each decision it shows:

1. **In short**: the question and why it matters, in about three plain sentences.
2. **Options**: each with an ELI5 line, what you gain, what you give up, and whether it can be
   undone. The recommendation is marked.
3. **Technical detail**, collapsed: affected files, data flow, migration, risks, test plan,
   evidence. Each option expands separately.
4. **Your answer**: choose an option, approve or reject, add a comment, submit.

The answer is stored with the page. The agent reads it, copies it word for word to the issue, and
only then starts work. An answer applies to the version of the page it was given on; if the options
change, the agent asks again. Agents never write to the answers.

As with approvals, "agents never write answers" is a rule and not a technical barrier.

## Worktrees, branches and PRs

One issue, one worktree, one branch, one PR.

| Thing | Rule |
|-------|------|
| Worktree | `.claude/worktrees/issue-<n>` |
| Branch | `<type>/<n>-<slug>`, always cut from fresh `origin/main` |
| Commits | The format in `CLAUDE.md` |
| PR body | `Closes #n`, or `Refs #n` when device acceptance is still owed |
| Merge | Merge commit, never squash or force-push |

- **The main checkout is never touched**: no edits, checkout, stash or commit there.
- Setup copies `local.properties` and `app/google-services.json`, or the build fails.
- Agents never run `gradlew --stop`; it kills other sessions' builds.
- The orchestrator only removes worktrees it created, and only when they are clean and merged.
- PRs are not stacked. An issue that depends on an unmerged PR waits.
- Merges happen one at a time. The branch must contain current `origin/main`, and CI Main must
  finish green before the next merge.
- **If CI Main fails, merging stops.** The agent opens a revert PR and reports it first.

## The device queue

One tablet, so one job at a time.

| Needs | Runs on |
|-------|---------|
| Unit tests, lint, compile | PC, no queue |
| Instrumented tests | GitHub's emulator (`instrumented.yml`), before the merge; the tablet as well if useful |
| Screenshots, COMPARE, widget, audio, performance | Tablet |
| Two-device sync, Google sign-in | Held for the maintainer |

Every tablet job goes through `scripts/device-test.sh` (#189, retargeted from phone to tablet):

1. Take the lock. It lives in the shared git directory, so every worktree sees the same one. A lock
   whose owner has died is released; a live one is never taken.
2. Check that the serial **and** model match the configured tablet. Otherwise stop.
3. Back up the app's data. Stop if the backup is empty or the installed build cannot be backed up.
4. Turn the network off, so a test build cannot write to the real Firestore account.
5. Install, confirm the installed build is the intended one, and run the job.
6. Restore the data, permissions, network, screen size, text size and rotation, **even when the job failed**, then free the lock.

Jobs are batched by build to avoid reinstalls. Non-destructive jobs run before instrumented ones.
Performance is measured on a release build, with nothing else building.

If the tablet is missing or locked, the issue gets `needs-device` and the run continues. Work that
needed the tablet never lands as tier 1 without it.

## Budgets and stopping

| Limit | Start value *(tunable)* | On reaching it |
|-------|-------------------------|----------------|
| Issues in progress | 1 | - |
| PRs waiting for Approve | 5 | Take only tier 1 work |
| Attempts per issue | 2 | `agent-blocked`, move on |
| Failed reviews per issue | 3 | Ask: change the plan, make it smaller, hold or keep going |
| Claude 5-hour limit | 80% | Pause until it resets |
| Claude weekly limit | 70% | End the run |
| Repository is private again | - | Ask first: Actions minutes are free only while it is public |
| Free disk space | 20 GB | Clean own worktrees, else end the run |

An attempt is one implementation, carried through the gates, the tests and the reviews. It fails when it
cannot be finished. Failed reviews are counted on their own. The run also ends when the queue is empty or the
maintainer says stop. Any ending finishes with the tablet restored and the report written.

Run state is kept in GitHub labels, PRs and the shared git directory, not in the conversation. A
restarted run first reconciles claimed issues, worktrees and the device lock.

## Waiting for the maintainer

Added after the first unattended run, where each approval and answer also had to be announced in the
chat. A run that is out of work but needs the maintainer posts its report, notifies, and waits. It does
not keep them waiting until then: it notifies at the first thing that needs them. While it builds, it looks
at the Decisions page between two issues. It acts on an answer no sooner than that, and a wait running
beside the work brought faults of its own in review (#245).

| What the maintainer does | How the run notices | Within |
|--------------------------|---------------------|--------|
| Approves, asks for changes, merges, closes or comments on GitHub | `wait.mjs` reads GitHub; no Claude usage | About 1 minute |
| Answers on the Decisions page | Claude looks at the page, only while a decision is open | Waiting: 5 minutes in the first hour of waiting, or after a newer question, then about 30. Building: between two issues |
| Sends a comment to Claude on the Decisions page | The run published the page, so the comment should arrive in its session | Seconds when tried with attended sessions; not yet tried with a run |

- It waits at most 12 hours *(tunable)*, counted from the run's first wait. The next run picks up the rest.
- The app must stay open and the PC awake. If the session is closed while waiting, the run is still
  recorded, and the maintainer clears it (`run.mjs stop --force`) before starting another.
  `run.mjs status` tells whether it is alive (see "What a run leaves behind").
- It finishes work it already took. New `agent-ready` issues are for the next run.
- The guard stays on while it waits.
- The page's Approve button wakes nothing. The timed look is what finds an answer.
- A comment sent to Claude reaches the session that published the page: on 2026-12-24 two went there and
  not to the run. Another session can `watch` the page only when the maintainer names it in their own
  message (tried 2026-12-26, a comment arrived in about 11 seconds), so the run publishes the page itself.
  Publishing was enough on 2026-12-27: an attended session that had just published the page got a comment
  without `watch`. An older session got the same comment and answered it first, so more than one session can
  receive one, and the run's reply may be refused. No unattended run has tried it.

## The run report

One pinned issue, one comment when the work runs out and another if waiting brought more. A
notification goes out at the first thing that needs the maintainer, one when the work runs out, and after
that only when something new needs them. The comment holds:

1. **Needs you**: PRs to approve and decisions to answer, with links.
2. **Broken**: a red `main`, a tablet that was not restored.
3. **Merged**: issue, PR, and the decision in one line.
4. **Blocked or waiting for the device**: what was tried and what would unblock it.
5. Budget used.
6. The time sheet, as `run.mjs report` prints it.

## What a run leaves behind

Added with #251. All of it is in the shared git directory, under `orchestrator/`.

**Signs of life.** `guard.mjs` notes the time of each command it sees from the run's session, and
`wait.mjs` the time of each look. They go into their own files, not `run.json`: that file switches the
guard on, and a command rewriting it could switch a stopped run back on. `run.mjs status` then says:

| State | Means |
|---|---|
| waiting | `wait.mjs` looked in the last 5 minutes |
| working | a command in the last 45 minutes *(tunable)* |
| silent | neither: the run may be dead, or alive and quiet (waiting for an answer in its chat, paused at a usage limit, in a long job) |

The guard sees shell commands, edits and MCP tools, not reads or a model thinking. A wait that outlived
its session would still read as waiting, for at most its 12 hours.

**Time sheet.** `run.mjs note <issue> <event>` adds a line when a ticket is asked about, taken, ready,
approved, merged, put on hold or blocked, and for each failed review. The file is kept across runs, so a ticket
merged by a later run keeps its first times. "Asked" shows every question about a ticket.
The report shows the tickets the run touched. The agent calls it: nothing checks that it did.

**Main folder.** `run.mjs start` stores `HEAD`, `git status` and a hash of each file it names.
`stop` compares and names what differs. It replaces comparing by eye. It does not say who made a change,
and sees neither ignored files nor changes inside an untracked repository in the folder. The names stay on this PC: the repository is public, so the report on
GitHub gives at most how many things differ.

## What gets built

| Piece | Job |
|-------|-----|
| `.claude/skills/orchestrate/SKILL.md` | The loop: pick, triage, delegate to one fresh worker, land, report |
| `start.md`, `decisions.md`, `failed-review.md` and `report-and-wait.md` beside it | The parts of the loop that a run needs at one moment only |
| `scripts/orchestrator/tiers.mjs` | Minimum tier from a diff. The enforced version of the table above |
| `scripts/orchestrator/worktree.mjs` | Create and remove an issue's worktree |
| `scripts/orchestrator/run.mjs` | Start and stop a run, which switches the guard on and off; its status, notes and report |
| `scripts/orchestrator/record.mjs` | Signs of life, the time sheet and the main folder's comparison |
| `scripts/orchestrator/wait.mjs` | Waits for the maintainer without using Claude, and wakes the run |
| `scripts/orchestrator/app-token.mjs` | Short-lived App token |
| `scripts/orchestrator/land.mjs` | The only way to merge: checks tier, review, CI, emulator tests and freshness |
| `scripts/device-test.sh` | The tablet job above |
| `scripts/orchestrator/guard.mjs` | During a run, blocks direct merges, pushes to `main`, force-pushes, tags, approving reviews, deletions on GitHub, and edits to the orchestrator's own files |
| `.claude/skills/orchestrate/decision-page.html` | The tier 3 page |
| `scripts/orchestrator/decision.mjs` | Checks a decision before it is asked, and turns the answer into the issue comment |
| `scripts/orchestrator/prune-backups.mjs` | Keeps the newest three of the orchestrator's own tablet backups |
| `.github/pull_request_template.md` | The Tier line and the Decision block |

The guard applies to orchestrator sessions only, so normal sessions keep working as they do now. The
hook is loaded from the project folder the session was opened in, so that checkout must be on an
up-to-date `main`. Every run starts by trying a forbidden command and stops if it is not denied.

`land.mjs` reads two markers. The PR description carries a `Tier: 1`, `Tier: 2` or `Tier: 3` line.
The bot comments the code review's result as `<!-- code-review: pass <full commit> -->`, or `fail`.
A branch that is behind `main` may still merge when either side only changes docs.

## What the first unattended run changed

Added 2026-12-24, after reading back the run on #183, #179 and #216.

| What happened | Rule now | Held by |
|---------------|----------|---------|
| Two new tests passed on the wide tablet, failed on the emulator, and were found two hours after the merge | A change to `ui/`, `model/`, `data/local/`, `LibraryReconciler.kt`, `res/` or `androidTest/` needs a green `instrumented.yml` run on the branch | `land.mjs` |
| The reviews of #222 to #225, by the session that wrote the briefs, found nothing; three ran at the lowest level | A fresh `code-reviewer` agent, at medium effort for tier 1 and high above | The skill |
| #216 met cases its decision did not cover, and changed something the answer said would stay | Gaps are listed in the PR. What goes against the answer is asked again | The skill, the reviewer and the PR template |
| The phone call owed for #179 was only in the issue and the log | Every owed check gets its own file in `docs/gates/`, in the same PR | The skill and the PR template |

- Since #252 the emulator rule also covers `di/`, `gradle/`, `gradle.properties`, `*.gradle.kts` and
  `AndroidManifest.xml`: a new library or a changed manifest can break the device tests without touching them.
- The emulator rule holds only for merges through `land.mjs`. The maintainer's own merge is not checked, so
  the agent asks for approval only after the run is green.
- An emulator result survives a clean merge of `main` only if `main` brought in none of those files.
- The review's independence and effort are not checked by a script.
- Still open: one shared tablet script instead of a new one per issue, and whether the tiers are too
  strict for removing unused code.

## What the second unattended run changed

Added 2026-12-24, after reading back the run on #228, #135 and #215. All three were merged. The rules from
the first run held: each change had a green emulator run before approval was asked, one of them failed and was fixed before
the PR was opened, and every approval and page answer was picked up without a word in the chat.

| What happened | Rule now | Held by |
|---------------|----------|---------|
| #229 and #230 both added a log entry in the same place. Found after the review and the emulator run, so #230 needed both again | Look for conflicts with the other open bot PRs before the review | The skill |
| Two answers on the Decisions page waited 23 and 24 minutes, and two comments there reached another session | A look every 10 minutes in the first hour after a question. The page says how to wake the run | `wait.mjs`, the page |
| A tablet job set the text size without noting the old one, and others changed the screen size | `device-test.sh` records and restores screen size, density, text size and rotation | `device-test.sh` |
| A new test failed on the emulator because it tapped a row hidden on a small screen | The worker is told the emulator's screen size | The skill |
| Removing a worktree crashed twice: a shell was still inside it | Remove it from outside. The script says so instead of crashing | `worktree.mjs` |
| The bot had set all three `agent-ready` labels, at the maintainer's word in another session, so the run had to look up why | The label counts only if the maintainer's login set it, and a run may not add it | The skill, the guard |

- Still no tier 1 change in an unattended run. #228 was expected to be one, but `QueueDao.kt` also declares the
  queue table, which makes any change to it tier 2.
- Still open: the shared tablet script. This run wrote three more of its own, and two stops came from mistakes in them.

## What reading back six runs added

Added 2026-12-26 at the maintainer's request, with #244. The six runs are three watched and three unattended.

| What happened | Rule now | Held by |
|---------------|----------|---------|
| #233 was reviewed six times and failed six times, and nothing stopped the loop | After three failed reviews the run stops and asks | The skill and the reviewer |
| #233's first question never named files with identical tags. Review 1 noticed them, and reviews 2 to 6 all had findings about them | For sync, the database and the queue, list the hard cases before any code | The skill |
| The second and third unattended runs opened eight issues. #231, #237, #241 and #242 were folded into #93 and #174 afterwards | Comment on the open issue that covers it; open a new one only if none does | The skill |
| The new test was run on the old code for #171 and #183, but only reasoned about for #228, #232 and #234 | See a bug fix's test fail on the old code, or say why not | [[process]] and the PR template |
| On #180, a task about a 500-write Firestore limit had to be withdrawn | A limit of an outside service needs a link to its current docs | [[process]], the skill and the reviewer |

The guard and the shared tablet script are left to #246 and #247.

## What the first run's timings added

Added 2026-12-26 with #245.

| What happened | Rule now | Held by |
|---------------|----------|---------|
| The question on #216 came after 19 minutes, the next two within 4 | Every issue of the run is read, and its question posted, before any code | The skill |
| Two PRs were ready 14 minutes before the message | A notification at the first thing that needs the maintainer, not one per PR | The skill |
| Five answers on the page waited 10 to 27 minutes | A waiting run looks every 4 minutes in the first hour, not every 10: with a read once a minute, 5 would miss it. A building run looks between two issues. It publishes the page, so that a comment should wake it | `wait.mjs`, the skill |

## What the two-worker trial showed

Run 2026-12-27, watched (#253): #239 and the search item of #182, with no schema change and no file
changed by both. Both landed the same day (#275, #272). **"Issues in progress" stays 1**: two workers
saved a few minutes and brought a new fault. The earlier run reports have no time sheet to compare with.

| Measure | This run |
|---------|----------|
| Both taken to both ready (10:00 to 11:59 UTC) | 119 minutes, about 95 of them waiting for the maintainer's answers |
| Writing code, two workers (worker start to code commit, Gradle lock wait included) | 7.6 minutes |
| Writing code, one after the other | About 14 minutes. An estimate (6.5 + 7.6): no serial run was made |
| Waiting for the Gradle lock | 48 seconds |
| #239 waiting for the session's folder | About 2 minutes |
| Net saving (14 less 7.6, less the wait for the folder) | About 5 minutes |
| Weekly Claude usage | 58% to 60% |

| What happened | What it means for two workers |
|---------------|-------------------------------|
| The session was opened in a worktree, so it and its subagents shared one writable folder. Moving it to one ticket's folder refused the other worker's shell, and the second ticket's gates and review had to wait | The session cannot move while any subagent runs. A run opened in the main folder was not tried with two workers |
| The Gradle lock was a script written for the trial. It is not in the repository | Before the limit is raised, it needs to be in `scripts/`, and the skill's steps 3 and 6 need rewriting for two |
| #239 failed its first review because two hard cases posted before the code described playback the app never had (shuffle, Repeat One) | Not caused by two workers. Read each hard case in the code before posting it |
| The guard does not let a run add `agent-ready` | As designed. A watched run needs its labels before `run.mjs start` |
| The tablet was not connected after the start, so #239's speed was never measured | Not caused by two workers. Owed in `docs/gates/` |

## What a summary keeps of the skill

Added 2026-12-27. Claude Code summarises a long session, four times in the first three unattended runs. It then
puts the skill back, but its [docs](https://code.claude.com/docs/en/skills) promise only the first 5,000 tokens.
`SKILL.md` had grown past that, so a run could have lost its last steps, such as when to stop and how to report.

| Rule now | Held by |
|----------|---------|
| `SKILL.md` opens with the rule to read it again in full after every summary | The skill. `test.mjs` checks that the rule is there |
| What a run needs at one moment only is a file beside `SKILL.md`, which says when to read it. No summary brings these files back | The skill. `test.mjs` checks that it says to read each |
| `SKILL.md` has at most 19,000 characters | `test.mjs`. Neither the gates nor CI runs it |

- 19,000 characters is a little under 5,000 tokens as Claude Code seems to count them. The docs do not say how
  it counts. Over 30 summaries in this project, its own figures came to about 3.9 characters for a token.
- The model's real tokens are shorter, about 2.8 characters in this file. A cut by those would fall in step 7,
  and then only the first rule helps.
- The cut has not been seen here. On 2026-12-27 version 2.1.358 put the whole file back, when it still had
  25,884 characters.

## Changes to existing rules

- [[process]] requires explicit approval before any code. Change it to: tier 1 proceeds, tier 2 is
  approved at the PR, tier 3 is approved before code. Attended sessions keep today's rule.
- `CLAUDE.md` "When to stop and ask" gets the same pointer.
- [[screen-refinement-prompt]] still governs redesigns. They are tier 3, and the device COMPARE
  remains the gate.
- #189 describes backing up the phone. It should target the tablet.

## Tasks

1. **Prerequisites.** Land PR #196 (#187); then #190 (CI and hooks), #189 (device script) and #191
   (docs). These are attended work.
2. **Setup by the maintainer.** App permissions and private key; plug in the tablet once so its
   serial can be recorded; approve the labels.
3. **Scripts and guard**, each with a dry-run mode and tests for what it must refuse.
4. **Skill, PR template and decision page.** Try the page end to end: answer it, read it back.
5. **Watched pilots** (done 2026-12-24), one per path: tier 1 (#122, a flaky test), tier 2 plus a tablet job (#171, a UI
   bug) and tier 3 (#180, what a restore should keep). Triage confirms the real tier.
6. **First unattended run**, capped at three issues (ran and reviewed 2026-12-24: #183, #179, #216). The
   second, also three, ran the same day (#228, #135, #215). No tier 1 issue has gone through one yet.
   Three stays the default until the maintainer changes it; `/orchestrate <n>` sets another number for one run.
7. **Design doc**, and decide whether a schedule is worth it.

## Verification

Before the first unattended run, each of these must be shown to happen. Checked on 2026-12-24; "tests"
are the offline suites (`test.mjs`, `test-device-test.sh`). `record.test.mjs` covers what a run leaves
behind (#251); no real run has used it yet.

- [x] `land.mjs` refuses: red CI, no approval, an approval on an older commit, a branch behind
      `main`, and a tier 1 claim on a tier 2 path. *Tests; the missing approval also on #217 and #220.*
- [x] The guard blocks a direct merge, a push to `main` and an approving review during a run, and
      blocks nothing in a normal session. *Tests; a merge command live, before, during and after a run.*
- [x] The guard also applies to the worker agents the orchestrator starts. *Live: a worker was denied
      all three, and could not end the run.*
- [x] `device-test.sh` refuses the phone, and refuses to continue on an empty backup. *Tests, with a
      simulated device; never tried with the real phone.*
- [x] A device job killed halfway still leaves the tablet restored, or the next run repairs it. *Live:
      killed on the tablet; the next job put every file back. Until then the tablet stays offline.*
- [x] Two jobs asking for the tablet at once run one after the other. *Live.*
- [x] A decision page answer reaches the issue unchanged. *Live on #180; an answer with a comment in
      tests only.*
- [ ] A run stopped halfway resumes without redoing or losing work. *Partly: in a copy of the repo, a
      dead run's work was listed and could be neither redone nor deleted. No new session has continued
      real work yet. The maintainer must clear the dead run first (`run.mjs stop --force`).*
- [x] The main checkout's `git status` is identical before and after a run. *Live on #180.*
