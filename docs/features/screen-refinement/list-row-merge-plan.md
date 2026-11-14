---
type: plan
feature: screen-refinement
status: complete
tags:
  - type/plan
  - status/complete
  - feature/screen-refinement
---

# List rows — the merge pass (`refactor/list-row` → `main`)

> Written 2026-10-13 against `refactor/list-row` at `2120f13` plus the uncommitted split, and
> `origin/main` at `8fbabcd`. Everything left between step 2 ([[list-row-plan]] §Spike and COMPARE
> results) and the branch being on `main`. Plan only: nothing here has been run yet.

## Context

- The branch is 7 commits ahead of **local** `main` (`75b4341`), and a fast-forward of it.
  **`origin/main` is one commit further on**: `8fbabcd`, the merge of `build/ci-minutes` (#169).
  That commit only touches `.github/**` and `docs/features/ci-cd/ci-minutes-plan.md`, so it does
  not overlap with the branch. But the branch still carries the **old** workflows. `ci.yml` there
  still builds on every branch push, and a `workflow_dispatch` runs the workflow file of the ref
  it is dispatched on.
- Four gates green locally, **646 unit**. In the working tree, uncommitted: a pure-move split.
  `QueueSheet` 168 + `QueueSheetContent` 180 + `QueueSheetHeader` 128, `QueueSheetSections` 240 +
  `QueueUpNextList` 144, and `PlaylistDetailScreen` 149 + `PlaylistDetailScreenContent` 202.
  This was seen on the S22 Ultra.
- **CI works again.** The last CI Main run was green on 2026-10-11 (`38143909331`, `8fbabcd`).
  Since #169, `CI Main` is a single job (R8 gate, lint and the APK upload), and it runs on a push
  to `main` that touches code. `CI` runs on non-draft PRs or on dispatch. Emulator tests are in
  `instrumented.yml`, which runs on dispatch only. The `release-apk` job, one of the two that
  failed on 2026-09-20, no longer exists. The instrumented failure from that day was never
  diagnosed, and per [[ci-minutes-plan]] it is the first thing to look at on the first
  `instrumented.yml` dispatch.

## The Back bug: one Back closes the whole queue sheet in select mode

**Root cause (from source, material3 1.4.0 / activity-compose 1.13.0 in the Gradle cache).**
`ModalBottomSheet` is a `ComponentDialog` (`ModalBottomSheetDialogWrapper`) in **its own window,
with its own back dispatcher**. In its `init` it registers the callback that dismisses the sheet.
`QueueSheet.kt:76` composes `BackHandler(enabled = selection.isActive)` **outside** the
`ModalBottomSheet { }` content lambda. There, the handler resolves its dispatcher from the
Activity's view tree, so it registers on the **Activity's** dispatcher. While the sheet is open,
the sheet's window has focus, so Back goes to the dialog's dispatcher. That dispatcher holds only
the sheet's own callback, and the callback hides the sheet and calls `onDismiss`. The selection
handler is never consulted.

**It predates the split.** At `2120f13`, `QueueSheet.kt:100` has the same `BackHandler` and
`:118` has the same `ModalBottomSheet(`, so the handler sits outside the sheet there too. The
split moved code verbatim. No worktree build is needed to prove this. The red-first test below
proves the mechanism on either side.

**Why `shouldDismissOnBackPress` is not the fix.** In 1.4.0 the wrapper reads it once, into the
callback's `isEnabled` at `init`, and `updateParameters` never updates it. Toggling it with the
selection does nothing. Wrapping `onDismissRequest` is too late, because `hide()` has already
started by then.

**Fix.**
- **A (try first):** move the `BackHandler` **inside** the `ModalBottomSheet` content lambda.
  There, `LocalView` is the dialog's layout, and the view-tree owner is the `ComponentDialog`.
  The handler registers on the dialog's dispatcher after the sheet's own callback, and the last
  callback registered wins. Both hosts get the fix: `PlayerSheetPanel`'s mini-bar queue and Now
  Playing's queue.
- **A′ (only if the test stays red):** something above may *provide*
  `LocalNavigationEventDispatcherOwner`, and a provided value would follow the handler into the
  subcomposition. If so, look up the owner explicitly inside the content with
  `LocalView.current.findViewTreeOnBackPressedDispatcherOwner()`, and add an
  `OnBackPressedCallback(selection.isActive)` to it in a `DisposableEffect`.

**The other six select-mode screens are not this class.** Songs, Faves and History use
`HomeScreenPager.kt:90`. Album, artist and playlist use `SongSelectionScaffold`
(`SongSelection.kt:114`). All of them draw in the Activity window, and so does their handler.
Two neighbouring risks still need a device look (rows D10–D11 below):
- Handler order after the app goes to the background and comes back (Home key, then return).
- A second window opened from select mode. The playlist picker is itself a `ModalBottomSheet`:
  Back should close the picker, and the selection should survive.

**Regression test.** Add `app/src/androidTest/java/com/jpishimwe/syncplayer/ui/components/QueueSheetSelectionBackTest.kt`:
- Use `createComposeRule()` and a three-item queue.
- Long-press a row, then assert that the "1 selected" header exists.
- Call `Espresso.pressBackUnconditionally()` and assert that the header is gone and `onDismiss`
  was not called. Press Back again and assert that `onDismiss` was called.
- A control case does the same on `SongSelectionScaffold`.
- **Use Espresso's key press, not `activity.onBackPressedDispatcher.onBackPressed()`.** The
  latter calls the Activity's dispatcher, which is exactly the wrong one. That test would pass
  against the bug.
- Write the test before the fix, see it fail, then apply the fix.

## Steps

Each step lists who does it: **[auto]** = Claude, **[you]** = needs your hands or eyes,
**[decide]** = your call.

1. **[auto] Fetch and inventory.** Run `git fetch origin` (local refs only) and
   `git status --short`. Confirm that `origin/main` is `8fbabcd` and that HEAD is
   `refactor/list-row` (see the memory note: verify the branch right before committing).
2. **[auto] Commit the split (C1).** Stage only the seven paths listed under C1. Gates were green
   on this tree, and step 4 re-runs them anyway.
3. **[auto] Back fix with a red-first test (C2).** Write the test, run it red, apply fix A (or A′
   if needed), and run it green. You choose where it runs (Q2). Device runs of
   `connectedAndroidTest` follow the device rules below.
4. **[auto] Four gates.**
   `.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`.
   Expect 646 unit tests; C2 adds instrumented tests only.
5. **[you + auto] Device pass on the phone.** Steps:
   - Install without wiping: `.\gradlew.bat installDebug`. That keeps data, and only
     `connectedAndroidTest` wipes it.
   - Use adb as the memory notes require: `dangerouslyDisableSandbox`, one command per call, the
     literal path `C:\Users\ishim\AppData\Local\Android\Sdk\platform-tools\adb.exe -s R3CT304C54R`.
     Never suppress `am start` output.
   - Work through the table below and record each row's result.
6. **[you] Close or accept the COMPARE gap.** Claude reads the "List Rows" canvas
   (`https://claude.ai/artifact/LtRhd3ehJY5m1pKRAXKPkD`) with `Artifact read`. It sets the
   **R1** and **Interactions** boards side by side with fresh `cap-*.png` screencaps, and you
   judge them. That is a side-by-side check, not a pixel overlay, because the boards are HTML and
   not device-scaled images. If the artifact cannot be read, record the gap as **accepted**: the
   plan's numbers were measured at 3.5 px/dp and they match.
7. **[auto, where you choose — Q2] Instrumented suite.** It has never run since the step-2
   rewrite (`SongItemTest`, C2's test, and `MiniPlayerBarTest`'s rule). The options:
   - **CI's AVD.** Run `gh workflow run instrumented.yml --ref refactor/list-row`. This needs
     step 9 first.
   - **The tablet.** Run `$env:ANDROID_SERIAL='<tablet serial>'; .\gradlew.bat connectedAndroidTest`.
     Unplug the phone or pin the serial first, because `connectedAndroidTest` runs on **every**
     connected device.
   - **The phone, only after a backup.** Follow the backup and restore steps in memory
     (`C:\Users\ishim\SyncPlayer-backups\<date>-pre-merge`), then reinstall and re-grant
     `READ_MEDIA_AUDIO` and `POST_NOTIFICATIONS`.
8. **[auto] Docs commits (C3–C5).** See below.
9. **[decide — Q1] CI on the branch before merging.** If yes:
   - Run `git merge origin/main` into the branch with the message `Merge main (#169) into
     refactor/list-row`. There is precedent: `524aa51`. Do not rebase, because the docs cite the
     branch's SHAs.
   - Run the four gates again.
   - You push the branch, and either open a PR and mark it ready, or run
     `gh workflow run ci.yml --ref refactor/list-row`. Add `instrumented.yml` too if step 7 picks
     CI.
   - Budget: about 20 min for CI and about 12 min for the instrumented run, out of 2,000/month.
   - Confirm each result with `gh run view <id>`, because `gh run watch` lies about its exit code.

   If no: merge, and let CI Main on `main` be the CI gate (step 11).
10. **[auto] Merge.** Steps:
    - `git checkout main`, then `git merge --ff-only origin/main` to bring it to `8fbabcd`.
    - `git merge --no-ff refactor/list-row`. This follows the house style (`75b4341`, `78f3c44`).
      A fast-forward is possible only onto the stale local `main`. See Q3.
    - Run the four gates on `main`.
    - Uncommitted files ride along through the checkout untouched. Neither side changes them.
11. **[you push → auto verify] Post-merge.** Steps:
    - You push `main`. CI Main runs on its own, because the merge touches code.
    - Dispatch `instrumented.yml --ref main` if it did not run on the branch. This is also the
      first look at the 2026-09-20 instrumented failure.
    - On the phone: reinstall from `main` with `installDebug`, then smoke-test D1, D2 and D9.
    - Then: comment on #135 that the three files are split and that `HomeScreen` is under the
      cap, and delete `refactor/list-row` locally and on the remote. Both are GitHub or
      remote writes, so they are yours to approve.
12. **#165 is unblocked.** See the last section.

### Device rows (step 5)

Do this on a **throwaway playlist only**. Remove edits synced playlists, so:
- Create `zz merge test` with 4 songs, run D3 and D4 on it, then delete it.
- The create and the delete sync too, which is harmless. No real playlist is touched.

| # | Check | Expect |
|---|-------|--------|
| D1 | Queue sheet (mini-bar **and** Now Playing): long-press, then one Back | selection clears, sheet stays; second Back closes it |
| D2 | Playlist detail after the split: rows, ⋮ menu, drag, select mode | as before the split |
| D3 | `zz merge test`: ⋮ → Remove from playlist | one song gone, list order intact |
| D4 | `zz merge test`: select 2 → Remove | both gone; select mode exits |
| D5 | Queue select → Remove (include the current track once) | gone; current removal skips |
| D6 | Queue select → Add to playlist → `zz merge test` | added; picker Back returns to the selection |
| D7 | Queue header Clear → dialog Cancel, then Clear for real (re-queue afterwards) | dialog styled, Cancel keeps the queue |
| D8 | Songs sorted by play count | `4×` figures under "Played", duration under "Never played" |
| D9 | History tab: long-press → bar → Play next | select mode works, pager locked |
| D10 | Artist detail → albums | year figure (latest `Song.year`), blank for 0 |
| D11 | Each of the six screens: select, Home key, return, Back; then select → Add to playlist → Back | Back clears the selection every time, never pops the screen |
| D12 | An `<unknown>` artist row | *Unknown artist*, italic, dim |
| D13 | Home select-mode header inset (screencap at entry and after 500ms) | record the offset. **Not gating**: logged as already known |

## Commits

**On `refactor/list-row`.** Stage explicit paths only, never `git add -A`.

| # | Message | Files |
|---|---------|-------|
| C1 | `refactor(ui): split the queue sheet and playlist detail under the 300-line cap` | `ui/components/QueueSheet.kt`, `QueueSheetContent.kt`, `QueueSheetHeader.kt`, `QueueSheetSections.kt`, `QueueUpNextList.kt`; `ui/playlists/PlaylistDetailScreen.kt`, `PlaylistDetailScreenContent.kt` |
| C2 | `fix(ui): Back in the queue's select mode clears the selection, not the sheet` | `QueueSheet.kt`, `androidTest/.../ui/components/QueueSheetSelectionBackTest.kt` |
| C3 | `docs(ui): record the list-row merge pass` | `docs/features/screen-refinement/list-row-plan.md`, `docs/status.md`, this file; `.design/list-rows/cap-*.png` if Q4 says so |
| C4 | `docs(nav): re-check the #165 plan against refactor/list-row (C9, Q7)` | `docs/features/widget/widget-open-app-plan.md` (already written) |
| C5 | `docs: drop CLAUDE.md's stale HomeScreen line-cap exception` | `CLAUDE.md` |

Every message ends with the `Co-Authored-By` line. The merge commit is:
`Merge refactor/list-row: one list row, one figure, select mode on every song list`. Its body
should give the gates, the unit and instrumented counts, and the device rows.

**Never committed in this pass; left exactly as they are:**
- `.idea/deploymentTargetSelector.xml`, `.idea/gradle.xml`, `.obsidian/workspace.json`
- `docs/features/external-integrations/ytm-extension-plan.md`, `ytm-sync-plan.md`
- `docs/audit-2026-10-07.md`
- `.github/workflows/recover-keystore.yml`. **A workflow: it must not ride along by accident.**
- `gradle/gradle-daemon-jvm.properties`
- `.design/list-rows/_*.png` (8.8 MB of scratch)

## Doc updates (C3)

- **[[list-row-plan]]:** Update these parts:
  - Fill in "Not verified" with D1–D13's results.
  - Replace "Left for the merge pass" with a pointer to C1.
  - Add a §Merge pass covering the Back bug, its cause and C2.
  - Record the COMPARE outcome from step 6.
  - Keep `status: implemented`.
- **[[status]] §List rows step 2:** Update these parts:
  - Retitle it "merged to `main`" with the date and the merge SHA.
  - Update the counts: unit, and instrumented with its run location.
  - Strike the over-the-cap item, and say which device rows ran.
  - **Per CLAUDE.md's own rule, the snapshot there is not edited.**
- **This file:** set `status: complete`.
- **CLAUDE.md (C5, recommended in this pass).** Its `ui/home/HomeScreen.kt` exception claims
  372 lines, but the file is **216 on both `main` and the branch**. The exception is false, and
  this pass is about the cap. The fix removes one bullet and is not a snapshot edit. The other
  over-cap files (#135/#136) stay out of scope.
- **No separate design doc.** [[list-row-plan]]'s results sections are the record, as on the
  other screen-refinement plans that have no `-design.md`.

## How this unblocks #165

[[widget-open-app-plan]] already assumes the branch is on `main`. Its C9 and test case 5 are
marked "once `refactor/list-row` is on `main`", and the NavGraph anchors it re-checked are the
branch's. After step 11:

1. **Layer 0 repro on `main`.** This includes R14 (widget tap during select mode), which can now
   run on a `main` build.
2. **F1–F5** as planned. Note F2.3's `sheetShown` invariant: it is
   `isExpanded && currentSong != null && !selectionMode.active`.
3. **Q7-B, the exit request.** Add `exitRequest` to `SelectionModeHost`
   (`ui/selection/SelectionState.kt:79`). The intent effect fires it before it expands. Do the
   wiring once, beside the Back fix:
   - **Two shared places.** `SongSelectionScaffold` covers album, artist and playlist, and
     `HomeScreenPager` covers Songs, Faves and History. Each observes the request and calls
     `selection.clear()`.
   - **The queue sheet is the seventh.** It does not report to the host ("needs no flag"), and
     F5 dismisses the mini-bar sheet anyway. #165 has to decide whether F5's dismissal is enough
     there or the sheet observes the request too.
   - **Seven screens, three call sites.**
4. **Until then, `main` carries C9.** A widget or notification tap during select mode expands an
   invisible sheet. It is reachable only in select mode, but **no release should be cut from
   `main` before #165 lands** (Q5).

## Open questions

1. **Q1 — Run CI on the branch before merging?** This needs a merge of `origin/main` into the
   branch and **a push of `refactor/list-row`** (and a PR, if you want one). The alternative is
   to merge locally and let CI Main on the push to `main` be the gate. Recommendation: push and
   dispatch. It is the only pre-merge look at R8 and the emulator.
2. **Q2 — Where does the instrumented suite run?** The options are CI's AVD (needs Q1 = yes), the
   tablet (is it safe to wipe?), or the phone after a backup. Recommendation: CI, then the tablet.
3. **Q3 — `--no-ff` merge or fast-forward?** The house style is a merge commit, and a
   fast-forward is impossible onto `origin/main` anyway without rebasing. Recommendation:
   `--no-ff`.
4. **Q4 — Commit `.design/list-rows/cap-*.png` (15 MB)?** [[list-row-plan]] cites the folder,
   and other `.design/` folders hold PNGs. Recommendation: commit `cap-*.png`, and leave the
   `_*.png` files untracked.
5. **Q5 — Does #165's C9 gate the next release?** Recommendation: yes. Cut no release from `main`
   until the exit request is in.
6. **Q6 — Who pushes `main` and when?** Also: do you approve the #135 comment and the remote
   branch delete in step 11?
