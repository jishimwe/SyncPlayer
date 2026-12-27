**2026-12-24 — checks before the first unattended run (#192).** The watched trials on #122, #171 and #180
are done. The nine checks in [[orchestrator-plan]] now have evidence, and one is only partly proven:
no new session has picked up a dead run's work yet. A real tablet job was killed halfway; the next job
restored the tablet, and a third waited its turn. Fixed on the way: `device-test.sh check` said "ready"
while a restore was owed, and the skill now looks for an existing decision before it asks. The `main`
ruleset now blocks force pushes and deletion.

<!-- order: 14 -->
