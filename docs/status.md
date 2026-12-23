---
type: overview
tags:
  - type/overview
---

# SyncPlayer — Current Status

What is true now, what is still owed, and what comes next. **Kept under 150 lines.** History goes in
the monthly log, defects go in GitHub issues, and counts come from `scripts/facts.sh`.

**Last checked**: 2026-12-23.

## Now

- **Phase**: post-Phase 7. Phase 8 (external integrations) is the next feature phase.
- **Programme**: [[daily-driver-roadmap]] (#99), making SyncPlayer the phone's only music app.
- **Workflow**: the back half of the process is being automated: #192, [[orchestrator-plan]].
- **Release**: v1.2.0-2 (2026-12-15) is the latest. Cutting one needs a green CI Main **and** a green
  `instrumented.yml` run on the same commit.
- **Devices**: the phone is the daily driver and runs releases only. The tablet takes debug builds
  and all device tests.

## Next

1. **The two-device sync session** (#188). Runbook: [[two-device-runbook]]. It needs a release
   newer than v1.2.0-2 (#181) and is **planned for 2026-12-23**. #93 is left out until a screen can make those
   edits (#154). A two-device session is the only way to close #127,
   #94 (box 1), #131 and #93's sync.
2. **Watched trials of `/orchestrate`** on #122, #171 and #180: [[orchestrator-plan]] task 5.
3. **#165**, opening the app from the widget: [[widget-open-app-plan]].

## Open gates

Work that is on `main` but not yet accepted. When a row closes, delete it and add a log line.

| Item | What is owed |
|------|--------------|
| #127, #94, #93 | The two-device round trip. A single device cannot show the bug or the fix |
| #131, play counts | Device acceptance: app swiped away, Bluetooth, widget and Auto starts, resume after a kill, repeat-one |
| #93, library hygiene | Also: release-build timing of the album and artist grid queries |
| #122, `MiniPlayerBarTest` | Passed in the full tablet run of 2026-12-23. Needs a few clean runs on CI |
| #125, track-change stalls | A Perfetto trace. Work in progress in the `perf/125-trace` worktree, uncommitted |
| #163, shuffle | A listen for a hitch when shuffle turns back on |
| History tab | Its COMPARE. **Blocked**: the artboard `Synthesis.dc.html` was never committed; export it by hand from canvas artifact `eae2940e` |
| List rows, step 2 | Playlist Remove, real play counts, History select mode, and queue Remove were never checked on a device ([[list-row-plan]]) |
| Player, split screen | Rotation is verified, split screen is not |

## Known gaps without an issue

Found in passing and never filed. File one before working on it.

- `PermissionScreen` only wraps `HomeScreen`, so detail screens keep showing saved library data after
  the media permission is revoked.
- Now Playing has no landscape layout; rotated and expanded, its controls cannot be reached.
- The two picker sheets (`SongPickerSheet`, `PlaylistPickerSheet`) are still stock Material. #171
  covers one bug there, not the restyle.

## Parked

- **Settings** (#155): an open question of what the screen should hold, not a restyle.
- **`.design/icons/` and `.design/logo/`**: directions drawn, none chosen, no plan.
- **Streaming**: out of scope, decided 2026-09-06 (#98). See `CLAUDE.md`.

## Accepted limitations

1. **The light theme is undesigned**, deliberately out of scope.
2. **No test can see a restyle.** Icons never reach the semantics tree. A device COMPARE is the gate.
3. **The mini player's NEXT band is about 29dp tall.** It reaches 48dp through the navigation-bar
   inset, and falls a few dp short with 3-button navigation (#32).
4. Proportions are checked on one 450dp phone.

## Where the detail went

| Looking for | Go to |
|-------------|-------|
| What landed, month by month | [[2026-12]], [[2026-11]], [[2026-10]], [[2026-09]] |
| A `status.md` section cited by an older plan | [[2026-09]], which holds the whole file as of 2026-09-27 |
| Why each screen looks the way it does | Its plan in `docs/features/screen-refinement/`, and [[2026-09]] |
| Test counts, schema version, files over the cap | `bash scripts/facts.sh` |
| Startup and scroll benchmarks | [[daily-driver-roadmap]], and "Performance harness" in [[2026-09]] |
