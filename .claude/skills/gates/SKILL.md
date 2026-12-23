---
name: gates
description: Run SyncPlayer's four offline gates (assembleDebug, assembleDebugAndroidTest, ktlintCheck, testDebugUnitTest) and report the real result — failing tasks, failing tests, unit counts and the delta since the last green run. Use before calling any code change done, before a commit or merge, and whenever a test count is about to be written into a doc.
---

# Gates

1. Run, from the checkout being verified (a worktree verifies itself):

   ```bash
   bash scripts/gates.sh
   ```

   Use a 600000ms timeout. A cold daemon or a fresh worktree can take longer — then run it with
   `run_in_background` and wait for the notification instead of polling.

2. Report its summary block as-is. Exit code 0 is the only pass. Do not report a gate as passing
   from memory, from an earlier run, or from a different checkout.

3. On failure, read `build/gates.log` around the first error and fix the cause. Never "fix" a
   failing gate by deleting or `@Disabled`-ing a test, or by suppressing a ktlint rule, without
   asking. For ktlint-only failures, `./gradlew.bat ktlintFormat` first, then re-run the gates.
   **A ktlint error naming a file that no longer exists is a stale cache**, not a real failure:
   the ktlint-gradle plugin's incremental check keeps deleted files' errors. Delete
   `app/build/intermediates/ktLint/` and re-run.

4. When a doc needs a test count, quote the number from this run with its commit
   (e.g. "621 unit at `8fbabcd`"). `@Test` counts from source (`scripts/facts.sh`) are not run
   counts — the two differ.

## What the gates do not cover

- **Instrumented tests do not run** — `assembleDebugAndroidTest` only compiles them. Run them with
  `bash scripts/device-test.sh run`, which uses the tablet only and backs up and restores its data.
  Never call `connectedAndroidTest` directly: it uninstalls the app.
- **No test can see a restyle.** For UI or motion changes, green gates are necessary, not
  sufficient: a device COMPARE is the real gate, and motion is judged on a release build.
