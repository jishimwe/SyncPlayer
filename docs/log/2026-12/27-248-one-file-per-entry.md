**2026-12-27 — one file per log entry, so that open PRs do not clash (#248).** Each entry is a file in
`docs/log/2026-12/`, and each owed check a file in `docs/gates/`. `node scripts/pages.mjs` builds the month's page and
the gate table; neither is committed, so they are no longer readable on GitHub as one page, and [[status]] no longer
shows the table. A branch that still adds to the old `2026-12.md` gets a conflict there once: move its entry into a
file of its own.
