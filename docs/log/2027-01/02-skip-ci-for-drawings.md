**2027-01-02 — CI skips changes that only touch drawings.** `.design/` was missing from the list of paths that
count as documents, so #322, a plan with its drawings, started a full build. The list has six copies: both CI
workflows, the pre-push hook, `gates.sh`, the guard for commits on `main`, and `land.mjs`. All now include
`.design/`, and `scripts/orchestrator/test.mjs` fails if they differ (#323).
