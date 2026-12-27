# The Decisions page

How to ask and to read an answer, for step 5 of `SKILL.md`. Steps named here are steps of `SKILL.md`.

`git config --get syncplayer.decisionsPage` prints the page's slug. The page is one private artifact holding every decision; `decision-page.html` beside this file
is its source.

**Look first.** `db_get` both `decisions/issue-<n>` and `answers/issue-<n>`. A decision whose `status` is
`done` is used up: if the issue needs one again, ask in the same document, with `rev` raised and `status`
`open`. Otherwise, if there is an answer, go to **Read**. If there is only a question, do not write a
second one: finish asking it (comment and label).

**Ask.** Investigate until you could defend each option. Then write one JSON file in the scratchpad:

```
issue, rev (1), status "open", askedAt (YYYY-MM-DD), title (a question),
inShort   about three plain sentences: the question and why it matters
questions [{ id, title, eli5, options [{ id, name, recommended (exactly one true),
             plain, gain, lose, undo, technical }] }]
alsoDoing what happens whatever they choose
technical [{ heading, text }]   how it works today, evidence, risks, migration, test plan
```

- `eli5`, `plain`, `gain`, `lose` and `undo` must make sense to someone who has not seen the code.
- `technical` is complete: files, functions, data flow. Say what you read and what you only suspect.
  A limit of an outside service comes with the address of its current docs.
- Text allows blank lines, lists starting with `- `, and `code` in backticks. Nothing else.

Run `node scripts/orchestrator/decision.mjs check <file>`, then write it to `decisions/issue-<n>` with
`db_write_files`. Comment on the issue with the question, your recommendation and the link
`<page url>#issue-<n>`, label it `needs-decision`, and take off `agent-working` if it has it. Go to the
next issue.

**Read.** If `answers/issue-<n>` exists, first set the decision's `status` to `started`: that locks the
page, so the answer cannot change under you. Then get both documents with `db_get`, save each one's data
to a file, and run `node scripts/orchestrator/decision.mjs comment <decision> <answer>`. If it fails, the
answer cannot be used (exit 2: it is for an older version), so set `status` back to `open` and leave it
waiting. Otherwise post the output unchanged on the issue, unless it is there already. On approval, the
issue goes on your list: step 6 takes it up in its turn, once step 3 has posted its questions. Set `status`
to `done` when the issue closes. If the options were turned down, write better ones from the comment, raise
`rev` and set `status` to `open`.

If the question was the one asked after three failed reviews, `failed-review.md` beside this file says what
to do with each answer.
