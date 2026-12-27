**2026-12-26 — an unattended run stops after three failed reviews (#244).** It then asks: change the plan, make it
smaller, hold it or keep going, with the findings grouped by cause. The first finding caused by the previous fix
makes it reconsider the approach before patching again. The issue asked for two such reviews in a row as the early
sign, but the earliest pair ends at the third review, where the run stops anyway. Four rules came with it, at the
maintainer's request: list the hard cases first for sync, database and queue work; add other problems to the issue
that covers them; see a bug fix's test fail on the old code; and link the docs for an outside service's limit. The
last two hold in normal sessions too.

<!-- order: 26 -->
