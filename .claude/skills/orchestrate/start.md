# The start of a run

The checks of step 1 of `SKILL.md`. Steps named here are steps of `SKILL.md`.

Run these from the folder the session was opened in. If one fails, report it and stop.

1. `git fetch --prune origin`, then `git diff --stat origin/main -- scripts .claude`. It must print
   nothing, or this folder holds other versions of the guard and scripts. The maintainer updates it.
2. `node scripts/orchestrator/run.mjs start`, then run `gh pr merge --help`. **It must be denied.** If
   it prints help, the guard is not loaded: run `run.mjs stop` and end here. If another session's run is
   still recorded, end here too, and tell the maintainer what `run.mjs status` says, with its times.
   **Waiting**: its wait is still looking. **Working**: it ran a command in the last 45 minutes. Either
   way it is probably alive, and they can go on in that session. **Silent**: it may be dead, or alive and
   quiet: waiting for an answer in its chat, paused at a usage limit, or in a long job. A session that
   died can still read as alive: for 45 minutes after its last command, or as long as a wait it left
   behind goes on looking, at most 12 hours. Once they have looked at that session and
   are sure it is dead, they run
   `node scripts/orchestrator/run.mjs stop --force` in a terminal; a new run then continues its work from step 2.
3. `node scripts/orchestrator/app-token.mjs --check`.
4. `gh run list --workflow ci-main.yml --branch main --limit 3`: the newest finished run must be green.
5. `bash scripts/device-test.sh check`. If only this fails, continue without tablet work. If a restore
   is owed, run `bash scripts/device-test.sh recover` first.
6. `gh label list --limit 100` shows `agent-ready`, `agent-working`, `needs-approval`, `needs-decision`,
   `needs-device` and `agent-blocked`, and an open issue is titled "Orchestrator runs". If something is
   missing, ask the maintainer to approve creating it. Do not create it unattended.
7. Call `request_keep_awake` until `session_idle`: step 10 may wait for hours, and a sleeping PC
   notices nothing. If it is refused, go on, and say so in the report.
8. Publish the Decisions page again, so that a comment sent to Claude on it can wake this
   session. `get_artifact` with its slug (`git config --get syncplayer.decisionsPage`), `list_files`,
   then `publish_files` with that version and `decision-page.html`, from beside this file, as
   `index.html`. The page must be private before and after: its read value is `owner`, and
   `read_declaration` shows that only `owner` reads or writes `decisions` and `answers`. If not, report it
   and stop. If only the publish is refused or fails, go on, and say in the report that comments on the page
   will not wake the run.
