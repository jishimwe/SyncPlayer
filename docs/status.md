---
type: overview
tags:
  - type/overview
---

# SyncPlayer — Current Status

What is true now, what is still owed, and what comes next. **Kept under 150 lines.** History goes in
the monthly log, defects go in GitHub issues, and counts come from `scripts/facts.sh`.

**Last checked**: 2026-12-24.

## Now

- **Phase**: post-Phase 7. Phase 8 (external integrations) is the next feature phase.
- **Programme**: [[daily-driver-roadmap]] (#99), making SyncPlayer the phone's only music app.
- **Design focus**: component by component since 2026-09-20, not screen by screen.
- **Workflow**: the back half of the process is being automated: #192, [[orchestrator-plan]].
- **Release**: v1.3.0-1 (2026-12-24) is the latest. Cutting one needs a green CI Main **and** a green
  `instrumented.yml` run on the same commit.
- **Devices**: the phone is the daily driver and runs releases only. The tablet takes debug builds
  and all device tests.

## Next

1. **Next `/orchestrate` run**: the first that waits for your answers, still capped at three issues.
   Include a tier 1 issue, because none has gone through an unattended run yet: [[orchestrator-plan]] task 6.
2. **Sync redesign**: [[sync-redesign-plan]] waits for the maintainer's approval (#174). Step 1 fixes #233.

## Open gates

Work that is on `main` but not yet accepted. When a row closes, delete it and add a log line.

| Item | What is owed |
|------|--------------|
| #179, phone calls | A real call on the phone with v1.3.0-1, ideally also over car Bluetooth: music pauses, then comes back |
| #171, song picker | On the phone with v1.3.0-1: tap **+** on a playlist; Confirm is visible without dragging the sheet |
| #93, sync half | The two-device round trip, once a screen can make those edits (#154) |
| #131, play counts | Bluetooth and Android Auto starts were not tried; the other starts passed. Resume after a kill was fixed by #207 |
| #93, library hygiene | Also: release-build timing of the album and artist grid queries |
| #125, track-change stalls | A Perfetto trace. Work in progress in the `perf/125-trace` worktree, uncommitted |
| #165, opening from the widget | Cold-start sheet motion on a release build; matrix rows R2, R10, R12, R13 |
| #163, shuffle | A listen for a hitch when shuffle turns back on |
| History tab | Its COMPARE. **Blocked**: the artboard `Synthesis.dc.html` was never committed; export it by hand from canvas artifact `eae2940e` |
| List rows, step 2 | Playlist Remove, real play counts, History select mode, and queue Remove were never checked on a device ([[list-row-plan]]) |
| Player, split screen | Rotation is verified, split screen is not |
| #245, asking first | On the next unattended run: every question before the first code, the first notification within 2 minutes, a page answer seen within 5 in its first hour of waiting, and whether a comment sent to Claude on the page reaches it |
| #251, a run's own record | On the next unattended run: `run.mjs status` from another session says working or waiting, the report ends with a time sheet that misses no event, and a change in the main folder is named |
| #215, rating from the lists | On the phone, with the next release: open Details from a song's menu, rate a few songs in select mode, tap Undo |
| Launcher icon | On the phone, with the next release: the icon in the app drawer, and the themed icon with themed icons turned on. Before that release: a search for similar logos and trademarks |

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
5. **Nothing is backed up or transferred** (#180). A reinstall or new phone starts empty; a scan
   finds the music and signing in brings back synced counts, ratings and playlists. Anything never
   synced is lost on uninstall.

## Where the detail went

| Looking for | Go to |
|-------------|-------|
| What landed, month by month | [[2026-12]], [[2026-11]], [[2026-10]], [[2026-09]] |
| A `status.md` section cited by an older plan | [[2026-09]], which holds the whole file as of 2026-09-27 |
| Why each screen looks the way it does | Its plan in `docs/features/screen-refinement/`, and [[2026-09]] |
| Test counts, schema version, files over the cap | `bash scripts/facts.sh` |
| Startup and scroll benchmarks | [[daily-driver-roadmap]], and "Performance harness" in [[2026-09]] |
