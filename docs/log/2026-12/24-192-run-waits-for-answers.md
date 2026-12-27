**2026-12-24 — a run now waits for your answers (#192).** After the first unattended run (#183, #179,
#216), every approval and answer still had to be announced in the chat. `/orchestrate` now posts its
report and keeps waiting for up to 12 hours: `wait.mjs` checks GitHub every minute without using Claude,
and Claude looks at the Decisions page every 30 minutes while a decision is open.

<!-- order: 17 -->
