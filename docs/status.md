---
type: overview
tags:
  - type/overview
---

# SyncPlayer — Current Status

What is true now, what is still owed, and what comes next. **Kept under 150 lines.** History goes in
the log, defects go in GitHub issues, and counts come from `scripts/facts.sh`.

**Last checked**: 2027-01-01 (Release and Next only; the rest 2026-12-24).

## Now

- **Phase**: post-Phase 7. Phase 8 (external integrations) is the next feature phase.
- **Programme**: [[daily-driver-roadmap]] (#99), making SyncPlayer the phone's only music app.
- **Design focus**: component by component since 2026-09-20, not screen by screen.
- **Workflow**: the back half of the process is being automated: #192, [[orchestrator-plan]].
- **Release**: v1.4.1-1 (2027-01-01) is the latest. Cutting one needs a green CI Main **and** a green
  `instrumented.yml` run on the same commit.
- **Devices**: the phone is the daily driver and runs releases only. The tablet takes debug builds
  and all device tests.

## Next

1. **Next `/orchestrate` run**: the first that waits for your answers, still capped at three issues.
   Include a tier 1 issue, because none has gone through an unattended run yet: [[orchestrator-plan]] task 6.
2. **Sync redesign** (#174): steps 1 to 6 of [[sync-redesign-plan]] are on `main`. Steps 3 to 6 are not released
   yet: they need a phone-to-tablet test first.

## Open gates

Work that is on `main` but not yet accepted. Each owed check is one file in `docs/gates/`, and
`node scripts/pages.mjs` prints them as one table and writes it to [[open-gates]]. When a check passes, delete its file
and add a log entry.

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
| What landed, month by month | [[2026-12]], [[2026-11]], [[2026-10]], [[2026-09]]. From December, `node scripts/pages.mjs` builds the month's page in `docs/built/` |
| A `status.md` section cited by an older plan | [[2026-09]], which holds the whole file as of 2026-09-27 |
| Why each screen looks the way it does | Its plan in `docs/features/screen-refinement/`, and [[2026-09]] |
| Test counts, schema version, files over the cap | `bash scripts/facts.sh` |
| Startup and scroll benchmarks | [[daily-driver-roadmap]], and "Performance harness" in [[2026-09]] |
