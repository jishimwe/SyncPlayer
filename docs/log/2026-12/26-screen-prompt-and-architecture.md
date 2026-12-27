**2026-12-26 — two older docs caught up with the rules and the code.** [[screen-refinement-prompt]] still sent device work
to the phone, committed plans straight to `main` and gave old test floors. It now follows `CLAUDE.md` and [[process]]: tablet
only, through `device-test.sh`, and everything lands by PR. Its workflow, design decisions and lessons are unchanged. In
[[architecture]], the package tree named 13 deleted files and the routes were out of date; the tree is now shorter, so that it
goes stale less easily. [[docs/PLAN]] points there instead of describing the old bottom navigation. This reached
`main` only on 2026-12-27: #256 had merged into the branch of #255, after #255 was already on `main`.

<!-- order: 29 -->
