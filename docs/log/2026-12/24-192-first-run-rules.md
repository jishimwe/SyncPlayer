**2026-12-24 — four rules from the first unattended run (#192).** Changes to UI, the local database,
resources or device tests now need a green emulator run on the branch, and `land.mjs` checks it. A fresh
agent does the code review, at a set effort per tier. Choices a decision left open are listed in the PR,
and anything against the decision is asked again. Every check still owed gets a row in [[status]]; the
phone checks for #179 and #171 were missing there.

<!-- order: 19 -->
