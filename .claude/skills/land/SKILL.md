---
name: land
description: Take a finished branch from committed code to merged, checked on CI, recorded and cleaned up. Use when a change is complete and should go to main. Does not cut releases.
---

# Land

Stages 6 to 8 of `docs/process.md`. Stop at the first step that fails, and say which one.

1. **Check the ground.**
   - `git branch --show-current` and `git status --short`: right branch, nothing uncommitted.
   - `git fetch origin`, then merge `origin/main` into the branch if it is behind.
   - `bash scripts/facts.sh`: the last CI Main must be green. If `main` is red, fix that first.
   - Add the log entry as a new file, `docs/log/YYYY-MM/DD-ticket-short-name.md`. Update `docs/status.md` if
     Now or Next changed; every check owed after the merge gets its own file in `docs/gates/`. `CLAUDE.md`,
     Documentation, has the format of both. Run `node scripts/pages.mjs`; it must succeed. Commit.
2. **Gates.** Run the `gates` skill on the committed branch. Every gate must pass.
3. **Review.** Have a fresh `code-reviewer` agent review the branch, with the Agent tool's
   `effort` at `medium` for tier 1 and `high` above it. Give it the issue and any decision, not your own view. Fix the real problems. If
   anything changed, go back to step 2.
4. **Open the PR** as `syncplayer-bot`, so the maintainer is able to approve it. Run the token script
   first and stop if it fails; an empty `GH_TOKEN` makes `gh` fall back to the maintainer's login.

   ```bash
   token=$(node scripts/orchestrator/app-token.mjs) || exit 1
   GH_TOKEN=$token gh pr create --base main --title "…" --body-file <file>
   ```

   The description opens with a **Decision** block (`docs/process.md`, stage 6). Use `Closes #n`, or
   `Refs #n` if device acceptance is still owed. Say what was not tested.
5. **Wait for CI**, then confirm with `gh pr checks <n>`. If the change touches `ui/`, `model/`,
   `data/local/`, `di/`, `LibraryReconciler.kt`, `res/`, `androidTest/`, `gradle/`, `gradle.properties`,
   a `*.gradle.kts` or an `AndroidManifest.xml`, also run `gh workflow run instrumented.yml --ref <branch>` and wait until it is green:
   CI only compiles the device tests.
6. **Merge, by who is allowed to.** The maintainer merging the PR is their approval. Merge it
   yourself only if they told you to, or their latest review is an Approve on the PR's current commit:

   ```bash
   token=$(node scripts/orchestrator/app-token.mjs) || exit 1
   GH_TOKEN=$token gh pr merge <n> --merge --match-head-commit <sha>
   ```

   The bot cannot merge changes to `.github/workflows/**`; the maintainer merges those.
7. **Confirm CI Main** on the merge commit with `gh run view <id>`, not the exit code of
   `gh run watch`. Docs-only merges have no run. If it is red, say so at once and propose a revert.
8. **Record.** Comment on the issue: what landed, the decision, what is owed. Check that it closed, or
   stayed open, as intended.
9. **Clean up what this branch created.** Delete the remote and local branch. Remove its worktree only
   if `git status --short` in it is empty. If `git worktree remove` fails with "Filename too long",
   delete the folder with PowerShell's `Remove-Item -LiteralPath "\\?\<full path>" -Recurse -Force`,
   then run `git worktree prune`.

Never force-push, push straight to `main`, or tag a release from here.
