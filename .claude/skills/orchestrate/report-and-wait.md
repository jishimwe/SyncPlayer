# The report, then the wait

For step 10 of `SKILL.md`. Steps named here are steps of `SKILL.md`.

1. Comment on the pinned "Orchestrator runs" issue, in this order, leaving out empty parts:
   **Needs you** (PRs and decisions, with links), **Broken**, **Merged** (one line each, with the
   decision), **Checks you owe** (every file this run added to `docs/gates/`), **Blocked or waiting for the
   tablet**, **Usage**. End it with the output of `node scripts/orchestrator/run.mjs report`, unchanged:
   the time sheet. If you are going to wait (item 2), say under **Needs you** how to reach you: a
   comment on the GitHub issue wakes you within a minute. With a decision open, add that you look at the page
   every 4 minutes for the first hour and every 30 after that, and, unless step 1 could not publish the page,
   that a comment sent to Claude there may wake you sooner. If step 1 could not keep the PC awake, say that too.
2. If no bot PR is open and no issue is `needs-decision`, go to step 11. Do the same if step 9 stopped
   you for weekly usage or a private repository, or the maintainer said stop.
3. Send one notification that starts with what needs them, and says that you are waiting.
4. From the folder the session was opened in, never an issue's worktree, start `node scripts/orchestrator/wait.mjs` with `run_in_background`, then end your turn. Its end wakes
   you; waiting costs nothing. Never run two at once, and never poll as well. If the maintainer writes in
   the chat meanwhile, act on that; the wait keeps running.
5. Read its output, and check the facts yourself before acting:
   - `changed:` the maintainer did something. It can name things you already handled, above all the first
     time. An approval: `land.mjs`, then step 8. Their merge: step 8. Changes requested: step 6 in the
     same worktree. A closed PR, unless the run closed it for a hold: record on the issue that the option was rejected, and remove its labels.
     A comment: read it, and answer or act on it. If a decision is open, look at the page too.
   - `page:` `db_get` `answers/issue-<n>` for each decision it names. An answer: step 5, **Read**. No
     answer: say nothing to the maintainer.
   - `finish:` look at the page once more if a decision is open, then go to step 11.
   - Exit code 1: start it once more. If it fails again, go to step 11 and say why.
6. After acting, start it again. Notify only when something new needs them.

The limits of step 9 still hold before new work, except the issue limit and the finished list: this is work
you already took.
Do not take new `agent-ready` issues while waiting; those are for the next run.
