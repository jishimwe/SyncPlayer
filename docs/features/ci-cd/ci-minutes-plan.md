---
type: plan
feature: ci-cd
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/ci-cd
---

# CI Minutes Budget - Plan

Make CI fit inside GitHub Free's **2,000 Actions minutes a month** without losing a gate that has
caught a real bug. Extends [[ci-cd-plan]]; does not replace it.

**The repository is public now, so minutes are no longer the limit.** The section below says what
changed. The rest is the plan as written for a private repository, and applies again if it goes back.

## Since the repository is public (#250, 2027-01-01)

Checked in GitHub's docs on 2027-01-01:

- Standard GitHub-hosted runners are
  [free and unlimited on public repositories](https://docs.github.com/en/actions/reference/runners/github-hosted-runners),
  and do not use up the included amount
  ([billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions)). `ubuntu-latest`
  has 4 CPUs and 16 GB there, against 2 and 8 for a private repository.
- For a private repository, GitHub Free now includes $12 of compute a month instead of 2,000 minutes. At
  $0.006 a minute for standard Linux, that is the same 2,000 minutes, so the numbers below still hold.
- GitHub Free runs at most [20 jobs at once](https://docs.github.com/en/actions/reference/limits).
- The cache is still limited to 10 GB per repository, and it is full (10.7 GB on 2027-01-01). The
  billing page does not say whether the 500 MB for artifacts counts for a public repository, so the
  short retention stays.

What follows from it: **time to a result counts, minutes do not.**

- **CI Shared is three jobs side by side**: `build` (the builds and the unit tests), `lint` (ktlint,
  and lintDebug on `main`) and `r8`. A fourth, `build-and-test`, is green only if all three are. Its full
  name, `build-and-test / build-and-test`, is the one `land.mjs` requires.
- **The R8 check still skips a PR without a risky path** (D1): running it would make such a PR's CI
  longer, and `main` runs it anyway.
- **The device tests start with the PR** when it touches a file they cover, the same list as
  `ON_DEVICE` in `land.mjs`. This replaces D2. The dispatch on `main` before a release stays, because
  `bump.yml` wants a green run on the released commit itself. The path filter looks at the whole PR, so
  every push to such a PR runs them again, a merge of `main` included.
- **Drafts and documents-only PRs still start nothing.**
- **Only `main` writes caches, and `lint` never does**, to keep the 10 GB for the jobs that gain most.
- **A PR from a fork** gets no secrets. It builds with the placeholder in
  `.github/actions/google-services/`. Anywhere else an empty secret stops the run at once.

### Times, before and after

| Run | Before | After |
|-----|-------:|------:|
| CI Main | 9.7 min (median of the last 30 green runs; 7.1 to 15.6) | 5.3 and 5.8 min (two runs, dispatched on the branch) |
| CI on a PR with a risky path | 8.5 min (run 53145425321) | 5.2 and 6.1 min (runs 53199643416 and 53198541956) |

The R8 job decides the length: 5.6 of the 5.8 minutes. `lint` took 4.6 and `build` 3.5. A run on
`main` also saves the Gradle cache, which took 38 to 62 s in the old job, so expect 6 to 7 minutes there.

## Why: what happened in September

`jishimwe/SyncPlayer` was **private**, so every GitHub-hosted minute was metered against the plan's
2,000. From 1 to 21 September the repo used **~1,991 billed minutes**. That figure was rebuilt from
per-job durations, each rounded up to the minute, which is how GitHub bills. From 2026-09-21 on,
every job was refused in 2–5s with *"recent account payments have failed or your spending limit
needs to be increased"*. That is GitHub's message for an exhausted quota under a $0 spending limit
as well as for a failed payment. **Quota exhaustion is the likely cause, not a proven one.**
1,991 is within 1% of 2,000, and the reconstruction can be a little low (runner-side overhead,
jobs it could not see). If the billing cycle does not start on the 1st, the 239 minutes from 28–31
August also count, and the total clears 2,000 comfortably. The billing page
(github.com/settings/billing) is the authority, and the first thing to read in Phase 0. The `gh`
token lacks the `user` scope the billing API needs.

| Workflow | 1–21 Sep (billed min) |
|----------|----------------------:|
| CI Main | 1,362 |
| CI | 572 |
| Dependabot Updates | 36 |
| TMP Emulator Verify | 11 |
| Release | 9 |
| Bump Version & Tag | 1 |
| **Total** | **1,991** |

The window is 1–21 September only. An earlier draft quoted CI Main 1,552 and CI 631 alongside a
2,011 total: those two came from a 28 Aug–21 Sep window, and the total counted ~20 minutes of
sub-15-second failed jobs as a full minute each. Refused jobs are not billed. The table excludes
them.

### October so far (checked 2026-10-11)

- **Jobs run again.** On 2026-10-05, Dependabot's weekly run rebased four PRs, which triggered
  8 CI runs (push + pull_request each). All 8 *started* and ran ~2 minutes, unlike September's
  2–5-second refusals. A refusal that lifts at the turn of the month fits a monthly quota, not a
  payment failure, unless a payment method was fixed in between.
- **All 8 failed, and not on billing.** Dependabot-triggered runs cannot read the repo's Actions
  secrets, only *Dependabot* secrets, and this repo has none (`gh secret list --app dependabot`
  is empty). So `GOOGLE_SERVICES_JSON` is empty, `app/google-services.json` decodes to garbage,
  and `:app:processDebugGoogleServices` fails with *"Malformed root json"* (run 37291036307).
  **No Dependabot CI run has ever been green.** A red Dependabot PR has said nothing about the
  bump. Cost on 2026-10-05: ~20 min.
- **`main`'s newest code has never had CI.** The #129 merge (`75b4341`, 2026-09-29) got one CI
  Main run, refused in 4s on September's wall. Everything since 2026-09-18 is verified locally
  only. The first CI Main run after this plan lands is therefore *also* #129's first, so a red
  result there may be #129's, not this plan's.
- **`ubuntu-latest` moves to Ubuntu 26 from 2026-10-19** (run annotation; runner-images
  issue 14748). Expect timings, and possibly the emulator job, to shift. Re-read the step timings
  after the first run on the new image before trusting the budget below. Same annotations: the
  `setup-java@v4` and `setup-gradle@v4` Node 20 deprecation warnings. Not blocking; out of scope.

### Where a run's minutes go (last green runs, warm Gradle cache)

| Event | Billed min | Breakdown |
|-------|-----------:|-----------|
| Push to `main` | **~42** | `build-and-test` 20 + `instrumented-tests` 12 (30 when it hangs to timeout) + `release-apk` 10 |
| Push to a branch with an open PR | **~40** | `ci.yml` fires on `push` **and** `pull_request`, so the same commit builds twice |
| Dependabot PR opened or rebased | **~5, always red** | Same double trigger, but each run **fails in ~2 min** on the missing secret (see "October so far"). An earlier draft said ~40, extrapolated from a full run instead of measured. Once the Dependabot secret exists (D6), each run is a full one: ~18 under this plan |
| Push to a branch, no PR | ~20 | Every branch push builds |
| Release tag | 9 | Signed `assembleRelease` + `bundleRelease` |

Inside the 20-minute `build-and-test` job (run 35439336380):

| Step | Min | Note |
|------|----:|------|
| Setup + cache restore/save | ~1.5 | Cache is saved from `main` only (`setup-gradle` default) |
| `ktlintCheck` | ~1 | |
| `assembleDebug` | ~2.7 | |
| `:baselineprofile:assembleBenchmarkRelease` | ~0.2 | |
| `testDebugUnitTest` | ~0.5 | |
| `lintDebug` | **~2.5** | **Cannot fail**: `abortOnError = false` in `app/build.gradle.kts` |
| `checkFirestoreKeepRules` | **~10** | `dependsOn("assembleRelease")`, a full R8 build |
| `checkWidgetCallbackKeepRules` | ~0.1 | Reuses the same R8 output |

Two things stand out. CI Main runs the R8 build **twice** on separate runners: once for the
keep-rule check, then again from scratch in `release-apk`. And the job's `timeout-minutes: 20` is
already at the edge, so a cold cache could time out and waste the whole run.

Storage is metered too (500 MB on Free): **250 MB is in use, 237 MB of it `release-apk`
artifacts** kept for 90 days. The Gradle cache is currently empty (evicted after 7 days unused), so
the first run will be cold.

## Decisions (resolved 2026-10-02)

| # | Question | Decision |
|---|----------|----------|
| D1 | Where does the R8 keep-rule gate run? | **Always on `main` and Release; on PRs only when a risky path changes** (list below) |
| D2 | Where do instrumented tests run? | **On demand (`workflow_dispatch`), plus once before every release.** Not on push. *Since #250 also on a PR that touches what they cover* |
| D3 | `lintDebug`? | **`main` only, report-only.** Off PRs. Making lint a real gate stays Phase G's job ([[daily-driver-roadmap]]) |
| D4 | Go public, or a self-hosted runner? | **Neither for now.** Revisit if a month goes over ~1,200 min |
| D5 | Dependabot security updates? | **Alerts on; security updates on, grouped** with `applies-to: security-updates`, so each batch is one PR (~18). Enable both only after the group is on `main` (Phase 1, step 9) |
| D6 | Give Dependabot runs `GOOGLE_SERVICES_JSON`? | **Yes. Done 2026-10-11.** Without it no Dependabot PR (grouped, security or otherwise) can ever pass CI, which makes D5 and the grouped config pointless. The file is Firebase *client* config and ships inside every APK. The secret is visible only to Dependabot-triggered runs (Phase 0, step 3) |

### D1's risky paths

A PR runs the R8 gate if its diff against the base touches any of these:

```
app/proguard-rules.pro
app/src/main/java/com/jpishimwe/syncplayer/data/sync/     # FirestoreModels.kt and its accessors
app/src/main/java/com/jpishimwe/syncplayer/ui/widget/     # Glance ActionCallbacks
app/src/main/java/com/jpishimwe/syncplayer/util/Logger.kt # logD: its text must not reach a release (#206)
app/src/main/java/com/jpishimwe/syncplayer/data/remote/ArtistImageService.kt   # holds a log text the APK check looks for
scripts/check-release-apk.sh                              # the APK check itself
gradle/                                                   # version catalog + wrapper: every Dependabot bump
*.gradle.kts, gradle.properties                           # build config, R8 options
.github/                                                  # CI changes exercise the full path
```

**The check is per PR, not per push.** It diffs the whole PR against its base, so once a PR
touches a risky path, *every* later push to it pays the ~18-minute R8 path, even a one-line UI
fix. Keep risky changes (a version bump, a keep-rule edit) on their own small PR rather than
inside a feature branch, or the feature's every re-run inherits the cost.

**Known gap:** `checkWidgetCallbackKeepRules` scans the whole source tree for `ActionCallback`
subclasses, so a new callback created *outside* `ui/widget/` would not trigger the gate on its PR.
`main` still catches it on merge. The filter can widen if that ever happens.

## Target budget

| Event | Today | After |
|-------|------:|------:|
| PR, ordinary change | ~40 per push | **~7** per push to a ready PR, **0** while it is a draft |
| PR, risky path | ~40 | **~18** |
| Dependabot PR | ~5, always red | **~18, and able to pass** (needs D6) |
| Push to `main` | ~42 | **~21** (R8 + lint + APK upload, no second R8, no emulator) |
| Docs / `.design` / `.obsidian` / `.idea` only | 0 on main, ~20 on branches | **0** for a push to `main` or a PR that is docs-only *in total*. **Not 0** for a docs-only push to a ready PR that already contains code (Phase 4, rung 3) |
| Instrumented, on demand | (on every main push) | ~12 per dispatch |
| Release | 9 | 9, + ~12 for the pre-release instrumented dispatch |

A heavy month (15 ready PRs, half of them risky, 20 code pushes to `main`, 2 Dependabot PRs with
a rebase each, 1 release) comes to about **15×12 + 20×21 + 4×18 + 21 ≈ 690 min**, a third of
the quota. September's pace was ~2,900.

## Phases

### Phase 0: stop the bleeding (before anything is pushed)

October's only usage so far is ~20 min from the 2026-10-05 Dependabot runs. The steps below keep
the quota near full until the new workflows land.

1. **Check the billing page** (github.com/settings/billing). It should show:
   - October's usage at ~20 included minutes.
   - The spending limit at $0. That is the safety net: an overrun becomes refused jobs rather
     than a charge.
   - No failed payment.
   - **The billing-cycle start date**, which settles whether September really crossed 2,000.
2. **Close the 9 open Dependabot PRs.** **Done 2026-10-11** (#141–#145, #156, #157, #166, #167),
   each with a comment pointing here, the day before Dependabot's Monday run would have rebased
   them again.
   - AGP 9.4.1 (#156), the Gradle 9.8.0 wrapper (#167) and Kotlin 2.4.20 via the compose plugin
     (#145) are toolchain bumps that need the cascade in [[toolchain-upgrade-2026-09]]. Phase 1's
     ignore list keeps them from coming back. They become one deliberate local branch, not a
     Dependabot merge.
   - **Watch:** closing a Dependabot PR normally makes Dependabot ignore *that version* of that
     dependency. When the first grouped PR opens, check that it still carries firebase-bom,
     media3, coil, androidx, googleid and KSP. Any closed version it leaves out can be brought
     back with `@dependabot unignore <dependency-name>` on the grouped PR. It will also come back
     by itself at its next release.
3. **Give Dependabot the secret (D6).** **Done 2026-10-11**: the local file parsed as valid JSON and round-tripped through base64, then `gh secret list --app dependabot` showed it. Without it, every Dependabot run fails
   in ~2 min whatever else this plan does. Do it before Phase 1 merges, because that merge makes
   Dependabot re-plan and open PRs.
   - Secrets cannot be read back, so encode the local file. The workflows `base64 -d` the secret,
     so it holds the file base64-encoded:
     `base64 -w0 app/google-services.json | gh secret set GOOGLE_SERVICES_JSON --app dependabot`.
   - The Actions secret dates from 2026-04-03. If the local file has changed since then, the two
     secrets will differ. That is harmless for a build check.
4. **Do not push `main` or any PR branch** until Phase 1 is on its PR. Pushing a branch without a
   PR still costs ~20 under today's `ci.yml`.

### Phase 1: trigger hygiene (no lost coverage)

**Landed on `build/ci-minutes` 2026-10-11** (`7b00a80`). Step 6's labels and step 8's repo settings
were applied to the repo directly the same day. Step 9's settings switch waits for the merge.

All on one branch, `build/ci-minutes`.

5. **`ci.yml`**: trigger on `pull_request` only (types `opened`, `synchronize`, `reopened`,
   `ready_for_review`) plus `workflow_dispatch`. Drop the `push` trigger. Skip drafts with
   `if: github.event.pull_request.draft == false || github.event_name == 'workflow_dispatch'`.
   Add the same `paths-ignore` as CI Main (`**/*.md`, `docs/**`, `.obsidian/**`, `.idea/**`).
   Keep `concurrency: cancel-in-progress`.
   - A run that is cancelled still bills the minutes it used. Push again mid-run only if you mean to
     replace it.
6. **`dependabot.yml`**:
   - `interval: monthly` for both ecosystems.
   - One group per ecosystem (`patterns: ['*']`) instead of six Gradle groups.
   - `open-pull-requests-limit: 1`.
   - **Ignore the toolchain, all update types**, so the catch-all group stays mergeable. A group
     with `patterns: ['*']` and no exclusions would pull in AGP and the Gradle wrapper. Both need
     the cascade in [[toolchain-upgrade-2026-09]], so the group PR would fail, and with a limit of 1
     it would hold the only slot while every routine bump waited behind it. The names below are the
     ones Dependabot used on #156, #167 and #145:

     ```yaml
     ignore:
       # Toolchain: AGP, the Gradle wrapper and Kotlin move together (AGP pins kotlin-stdlib).
       # Bumped by hand on a deliberate branch; see toolchain-upgrade-2026-09.
       - dependency-name: com.android.application   # catalog `agp`
       - dependency-name: com.android.test          # catalog `agp`
       - dependency-name: gradle-wrapper
       - dependency-name: org.jetbrains.kotlin.plugin.compose   # the only `kotlin` ref user
       - dependency-name: org.jetbrains.kotlin:*                # guard: future stdlib/library pins
     ```

     The Kotlin entries replace today's `org.jetbrains.kotlin:kotlin-*` rule and its stale "AGP 9
     bundles Kotlin 2.2.10" comment. That rule only blocked major and minor bumps of library
     coordinates, which is how the **plugin** `org.jetbrains.kotlin.plugin.compose` patch bump
     (#145) got through. It is the catalog's only `version.ref = "kotlin"`, so merging it moves
     `kotlin` itself.
     **Do not shorten these to `org.jetbrains.kotlin*`.** `*` matches any characters, so that
     pattern also matches `org.jetbrains.kotlinx:kotlinx-coroutines-*` and would silently freeze
     coroutines. Neither entry above can match `kotlinx`: in both, `kotlin` is followed by a literal
     `.` or `:`. Re-check after the first grouped PR opens; coroutines bumps should still appear in
     it. If a new `org.jetbrains.kotlin.*` plugin is ever added to the catalog on the `kotlin` ref
     (e.g. `plugin.serialization`), add its id here too.
   - **Ignore, not a parked group.** A separate toolchain group that is never merged would cost
     ~18 min each time it opened or rebased, and it would compete for the one PR slot. Ignoring
     costs nothing. What it loses is the notification, so the routine gets a manual check instead
     (Phase 4, step 18).
   - **KSP stays in the group.** It versions independently, and 2.3.11 runs on Kotlin 2.4.10. If
     a KSP bump ever needs a newer Kotlin, the group PR fails on it. Move `com.google.devtools.ksp`
     into the ignore list then, not before.
   - **Labels.** **Created 2026-10-11.** The config asks for `dependencies`, `gradle` and `github-actions`, but the repo
     has none of them. Dependabot said so on every PR ("The following labels could not be found").
     Create them once (`gh label create dependencies`, etc.) or drop `labels:` from the config.
     Creating them is free and keeps the PR list filterable.
   - Merging this to `main` makes Dependabot re-plan, so expect it to open up to two PRs straight
     away. Each costs ~18, and **can only go green if D6's secret already exists**.
7. **Step-level timeouts in `ci-shared.yml`**, so a hang costs one step, not the whole job:
   - ktlint 5, `assembleDebug` 10, baseline-profile module 5, unit tests 5, lint 6, Firestore R8
     gate 15, widget keep-rule check 5.
   - Job `timeout-minutes` **30** (this plan first said 25). The first run on this branch starts
     with an empty Gradle cache and still carries lint and R8, which are ~20 warm, and a
     job-level timeout wastes the whole run. The step limits catch hangs. Tighten the job limit
     in Phase 3, once lint is off PRs and the cold-start time has been measured.
   - `assembleDebug` gets 10, not 8, for the same cold-cache reason.
8. **`[skip ci]`** (or `[ci skip]`, `[no ci]`, `[skip actions]`, `[actions skip]`) in the head
   commit message skips `push` and `pull_request` workflows natively. Document it in the routine
   below; no workflow change is needed.
   - **It must never reach `main`'s head commit by accident.** The R8 gate on `main` is the
     backstop for D1's known gap, and a skipped CI Main is silent. Three merge paths carry a
     branch's `[skip ci]` onto `main`:
     - **A squash merge.** The repo's squash message is `COMMIT_MESSAGES` (checked 2026-10-04),
       which concatenates every branch commit's message, so one `[skip ci]` commit anywhere on the
       branch lands in the squash.
     - **A rebase merge** (enabled), where the branch's last commit becomes `main`'s head.
     - **A local fast-forward merge**, the same way.
   - **Fix (a repo setting, reversible). Done 2026-10-11:** set the squash commit to **PR title** + **PR
     description**:
     `gh api -X PATCH repos/jishimwe/SyncPlayer -f squash_merge_commit_title=PR_TITLE -f squash_merge_commit_message=PR_BODY`.
     Also **disable rebase merging** (`-F allow_rebase_merge=false`); `main`'s history is merge
     commits anyway.
   - **Routine rule:** merge locally with `--no-ff` only, as `main` already does (`Merge fix/…`).
     Before `git push origin main`, check the head:
     `git log -1 --format=%B main | grep -iE '\[(skip ci|ci skip|no ci|skip actions|actions skip)\]'`.
     Any match means CI Main will not run. Amend the merge message, unless the push really is
     docs-only.
9. **Dependabot security updates (D5).** Checked 2026-10-04: **automated security fixes are off,
   and Dependabot alerts are off too.** Nothing bypasses `open-pull-requests-limit: 1` today.
   But if security updates are switched on, they bypass all of the above:
   - They have their own limit of 10 open PRs.
   - They are not grouped unless a group says `applies-to: security-updates`.
   - Every one is a `gradle/` change, so each costs ~18.

   **Decided (D5, 2026-10-05):**
   - **Turn on alerts.** They cost no Actions minutes, and right now nothing would tell anyone
     about a vulnerable dependency.
   - **Turn on security updates, grouped**, so they arrive as one PR.
   - **Order matters.** Add the group to `dependabot.yml` and merge it to `main` *first*. Switch
     both settings on only after that (Settings → Code security, or
     `gh api -X PUT repos/jishimwe/SyncPlayer/vulnerability-alerts` then
     `gh api -X PUT repos/jishimwe/SyncPlayer/automated-security-fixes`). Enabling them earlier
     could open up to 10 ungrouped PRs at ~18 each against the existing backlog of advisories.

     The group to add:

     ```yaml
     groups:
       security:
         applies-to: security-updates
         patterns: ['*']
     ```

     Confirm against GitHub's docs, when enabling, whether the toolchain `ignore` entries also
     suppress *security* PRs for AGP/Kotlin. If they do, the monthly manual toolchain check (Phase
     4, step 18) has to include a glance at the alerts list.

### Phase 2: stop doing work twice

**Steps 10–11 landed on `build/ci-minutes` 2026-10-11. Step 12 waits for a go-ahead.**

10. **Delete the `release-apk` job from `ci-main.yml`.** `build-and-test` already produces the
   R8 APK. Add an input `upload-release-apk` to `ci-shared.yml` and upload
   `app/build/outputs/apk/release/*.apk` from there, `retention-days: 7`.
   - This APK is debug-signed (CI has no release key), so it cannot update an installed release.
     Its only use is checking a minified build on a device, and a week covers that.
11. **Artifact retention**: `unit-test-results`, `lint-report` and `ktlint-reports` drop from 30 days
    to 7. `instrumented-test-results` keeps 30: it runs about once per release, so a month is the
    interval between looks.
   Failures are read within days or not at all.
12. **Free the 237 MB of old `release-apk` artifacts.** This is destructive but harmless: they are
    debug-signed CI builds, and the signed releases live on the Releases page. **Confirm before
    running.**

### Phase 3: put the expensive gates where D1–D3 decided

**Landed on `build/ci-minutes` 2026-10-11.** Checked locally before pushing:
- `actionlint` 1.7.12 is clean on all six workflows (shellcheck not installed).
- The risky-path step, extracted and run against real diffs, gives the right answer in all four
  cases: this branch runs (it touches `.github/`), `refactor/list-row` skips (UI and docs only),
  a manual dispatch with no base runs, and `always` runs.
- The regex matches all 11 risky sample paths and none of 7 near-misses: `data/syncx/`,
  `docs/gradle/`, `app/gradle/`, `*.bak` copies, `service/`.
- The inputs are `r8_gate`, `lint` and `upload_release_apk`, with underscores, not hyphens.
- Checkout uses `fetch-depth: ${{ inputs.r8_gate != 'if-risky' && 1 || 0 }}`. Written that way
  round because `0` is falsy, so the obvious `== 'if-risky' && 0 || 1` would always give 1.

13. **`ci-shared.yml` inputs**:
    - `r8-gate`: `always` | `if-risky` (default `always`)
    - `lint`: boolean (default `false`)
    - `upload-release-apk`: boolean (default `false`)

    `ci-main.yml` passes `always` / `true` / `true`; `ci.yml` passes `if-risky` / `false` / `false`.
14. **The risky-path check is one step in the same job, not a second workflow.** A separate
    path-filtered workflow would pay setup and compilation again (~1.5 min) and needs a third-party
    filter action. The step runs `git diff --name-only "origin/$BASE_REF...HEAD"` and matches D1's
    list.
    - Checkout needs `fetch-depth: 0`, or a `git fetch` of the base ref. For a `pull_request` event
      the base is `github.base_ref`.
    - The R8 steps get `if: steps.risky.outputs.run == 'true'`.
    - The step writes which file triggered the gate (or "skipped: no risky path") to
      `$GITHUB_STEP_SUMMARY`, so a skipped gate is visible rather than silent.
15. **Instrumented tests move to their own `instrumented.yml`**, `workflow_dispatch` only, with
    `timeout-minutes: 20` (from 30). The job body is unchanged. CI Main loses it entirely.
16. **Lint** runs only when `lint: true`, which only `ci-main.yml` passes.

### Phase 4: routine and visibility

17. **The validation ladder.** Each rung costs more than the one before; climb only when the rung
    below is green.

    | Rung | What | Cost |
    |------|------|-----:|
    | 1 | The four local gates (`assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`) | 0 |
    | 2 | Push the branch; open the PR **as a draft** | 0 |
    | 3 | Mark it ready once rung 1 is green on the final commit | ~7 / ~18 |
    | 4 | Merge, batching where you can: one push to `main` = one run | ~21 |
    | 5 | Before a release: dispatch `instrumented.yml` on `main`, then `bump.yml`, which refuses a commit without a green CI Main and instrumented run (#187) | ~12 + 9 |

    **Docs-only commits are not free at rung 3.** For `pull_request` events, `paths-ignore` (and
    the R8 step's risky-path check) is evaluated against the **whole PR diff** against its base,
    not against the latest push. Once a ready PR contains any code, *every* push to it runs CI,
    a docs-only commit included: ~7, or ~18 if the PR touches a risky path anywhere. Only a PR
    that is docs-only *in total* is free. Pushes to `main` (rung 4) are different: `push` events
    filter on the pushed commits, so docs-only pushes to `main` stay free.

    So every push to a ready PR is a paid run:
    - Finish fix-ups locally and push them as one batch.
    - Or flip the PR back to draft (`gh pr ready --undo`) while iterating, then mark it ready once.
    - Or put `[skip ci]` in the head commit message of a docs-only fix-up. Skip instructions
      suppress `pull_request` runs as well as `push` runs when they are in the PR's head commit.
      The PR's checks stay on the previous commit, which costs nothing here: a private repo on Free
      has no required status checks.
18. **Month-to-date check.** Run `gh auth refresh -h github.com -s user` once. After that,
    `gh api "/users/jishimwe/settings/billing/usage?year=YYYY&month=M"` gives usage without the web
    page. Look before a release or a burst of merges, and on the first of the month. Write it up
    as a script only if it gets used.

    **Manual toolchain check, same monthly moment.** Dependabot no longer reports AGP, the Gradle
    wrapper or Kotlin (Phase 1, step 6). When the monthly grouped PR arrives, glance at the AGP
    release notes. A new AGP stable is the trigger for a deliberate toolchain branch: AGP, plus
    whatever Kotlin, wrapper and compileSdk it forces, per [[toolchain-upgrade-2026-09]]. It is
    built and gated locally first, then opened as its own small PR (a risky path, ~18 per run).
19. **Fix the docs that blame payment**: `CLAUDE.md`'s release bullet, [[status]], and
    [[handoff-2026-09-21]] item 1. The App secrets still exist and `bump.yml`'s App install is
    still unproven. That is unchanged. The blocker is most likely quota. Write it as whatever
    the billing page confirmed in Phase 0, step 1, not as this plan's inference.

### Phase 5 (optional): make the R8 build itself cheaper

Measure first; do not ship a guess. Private-repo `ubuntu-latest` runners are smaller than public
ones (check `nproc` / `free -g` in the run log). `org.gradle.jvmargs=-Xmx2048m` may be starving
R8.

20. One dispatched CI Main run with `-Dorg.gradle.jvmargs="-Xmx4g -XX:+UseParallelGC"` on the
    Gradle command line costs ~20 min. Keep it only if the R8 step drops meaningfully (target
    under 6 min). Gradle's local build cache (`org.gradle.caching=true`) is a second candidate,
    mostly for PR compile time. Measure it the same way, separately.

## Validation of this plan's own changes

The plan has to be landed without burning what it saves. Expected total: **~40 min, about 2% of
the month.**

| Step | Exercises | Cost |
|------|-----------|-----:|
| Phase 1–3 on `build/ci-minutes`, pushed, PR opened as **draft** | Draft skip. **A CI run does appear**: the workflow still triggers, and its `build-and-test` job shows as **skipped**, 0 billed. A job that *starts* means the `if:` is wrong. No run at all means the trigger is wrong | 0 |
| Mark ready | PR path; `.github/` is risky, so the **R8 gate runs**; summary names the trigger. **This is also the first CI run of `main`'s #129 code** (see "October so far"). If a build or test step goes red, triage it as #129 before blaming the workflows | ~18–22 (cold cache) |
| Merge **without** `[skip ci]` | CI Main: R8 + lint + APK upload, **no** `release-apk`, **no** emulator. **Also warms the Gradle cache**, which only `main` writes, so later PRs start warm | ~21–25 |
| After the merge: Dependabot re-plans (step 6) | Grouped Gradle PR (and an Actions one). With D6's secret set, `Decode google-services.json` yields real JSON and the run reaches the build steps. **A ~2-min red run on "Malformed root json" means the Dependabot secret is missing or not base64.** Also check the PR still carries the versions closed in Phase 0, step 2 | ~18 each |
| After the merge: enable alerts, then security updates (D5) | Grouped security PR. If any advisories are open, **exactly one** Dependabot security PR should appear, not several. A second one means the group is not applying | ~18 if a PR opens, else 0 |
| Next ordinary feature PR (e.g. `refactor/list-row`) | Non-risky path: **R8 skipped**, summary says so | ~7 |
| Next release | `instrumented.yml` dispatch path | ~12 |

What to confirm on each run (with `gh run view <id>`, never `gh run watch`'s exit code; see the
memory note on it):
- Job list and conclusion.
- The step summary's R8 line.
- Artifact names and retention.
- Billed duration against the table above. Read the per-step timings again if a run comes in more
  than ~30% over.

**Rollback:** every change is in `.github/`. Reverting the merge restores today's pipeline. That
revert is itself a `.github/` change, so push it with `[skip ci]` and dispatch CI Main once if a
check is wanted.

## Out of scope

- Making lint gate anything (Phase G).
- Toolchain bumps (#156 AGP 9.4.1, #167 Gradle 9.8.0): a deliberate local branch.
- Making the repo public, or a self-hosted runner (D4).
- The 2026-09-20 CI Main `release-apk` / `instrumented-tests` failures. `release-apk` goes away;
  the instrumented failure is the first thing to look at on the first `instrumented.yml` dispatch.
