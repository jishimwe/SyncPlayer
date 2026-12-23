---
name: write-tests-and-doc
description: Write unit tests from a plan document and create a design doc for the implementation
---

# Write Tests and Design Doc

1. Read the plan (`docs/features/<feature>/<feature>-plan.md`) and the code that implements it. If
   the two disagree, say so before writing anything.
2. Write unit tests for what the plan promises: ViewModel state changes, repositories, edge cases.
   Follow the existing tests: JUnit 5, Turbine and MockK for `app/src/test`.
3. Commit, then run the gates with the `gates` skill. Report its result as printed.
4. Write `docs/features/<feature>/<feature>-design.md` from the template in `docs/process.md`.
   Describe what was built, not what was planned.
5. Set the plan's `status` and its `status/…` tag. Say which checks still need a device.
