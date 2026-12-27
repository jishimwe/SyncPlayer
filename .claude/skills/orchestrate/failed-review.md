# After a failed review

For step 6 of `SKILL.md`, which says when a review fails. Steps named here are steps of `SKILL.md`.

After each failed review, comment on the issue as the bot:

```
<!-- review-failed: <full commit> -->
**Review <n> failed.** One line for each real problem: its cause, and "from the last fix" where the
reviewer marked it.
```

`<n>` counts over all runs, starting again only after an answer to the question below. Read it from these
comments, not from memory.

- **The first finding from the last fix** is an early warning. Do not patch it yet. Read the comments so
  far and decide whether the approach is wrong, not only that line. You may change the approach or make the
  change smaller, within the issue and any decision. Say in the comment what you chose.
- **After the third failed review, stop fixing.** Push the branch and keep its worktree. Open no PR; one
  that is already open stays, with a `fail` comment. Then ask as in step 5, whatever the tier. An answer
  to an earlier question is not an answer to this one. If the issue already has a decision, use that
  document: raise `rev` and set `status` to `open`.
  - One question, four options: **change the plan**, **make it smaller**, **put it on hold** or **keep
    going**. Say what each means for this issue, and recommend one. New, unrelated and shrinking problems
    point to keep going; fixes that cause new problems point to one of the others.
  - `inShort` names the pattern behind the findings. A `technical` section groups the findings by cause
    and names the branch, the commit and the tests worth keeping.
  - Swap `agent-working` for `needs-decision` and go to the next issue.

Read the answer as in step 5. Then:

- **Keep going**, **change the plan** or **make it smaller**: go on at step 6 in the same worktree, with
  three more reviews.
- **Put it on hold**: comment on the issue with the branch, the commit and the tests worth keeping. Close
  its PR if one is open, and keep the branch. Remove `agent-ready`, `agent-working` and `needs-decision`,
  and set `status` to `done`. If the issue gets `agent-ready` again, start at step 4: that answer is used
  up.
- **Every option turned down**: write better ones and ask again, as step 5 says. No code yet.
