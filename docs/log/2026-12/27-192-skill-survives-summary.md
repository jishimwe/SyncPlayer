**2026-12-27 — the `/orchestrate` skill survives a summary of the conversation (#192).** After a summary, Claude Code
promises to put back only the first 5,000 tokens of a skill. `SKILL.md` had outgrown that, so a long run could lose its
last steps. It now opens with the rule to read it again after every summary. Four parts that a run needs at one moment
only moved to files beside it, word for word: the start checks, the Decisions page, a failed review, and the report with
the wait. That leaves about 17,000 characters, and a test fails above 19,000. Nothing had been lost yet: on 27 December the
whole file still came back. The reasons are in [[orchestrator-plan]]. No run has used the new files yet.
