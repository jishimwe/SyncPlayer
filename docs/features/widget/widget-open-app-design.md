---
type: design
feature: widget
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/widget
---

# Opening the app from the widget — design (issue #165)

Implements [[widget-open-app-plan]]; the repro table is under "Repro results" there.

## What was built

- **Adopt, don't restore.** `PlayerRepositoryImpl.onControllerConnected` adopts a service that
  already holds a queue (no seek) and restores from disk only when it is empty. Either way it then
  publishes position and duration, which fixes the 0:00 on a paused restore, and sets
  `PlayerUiState.isSessionReady`.
- **Expand only onto content.** `NowPlayingIntentEffect` waits for a song or a ready session, drops
  the request on an empty queue, closes the mini-bar queue sheet, ends select mode
  (`SelectionModeHost.requestExit`), then opens: snapping on a cold start, springing when warm.
- **No invisible sheet.** The overlay and Back use `isShown`; an emptied queue closes the sheet.
- **Open once.** `shouldOpenNowPlaying` ignores a recreated Activity and a launch from Recents.

## Device checks

On 2026-12-24, on the tablet with a debug build, R1, R3, R3b, R4, R8, R9, R11 and R14 passed. Instrumented suite: 320 tests, 0 failing.

R2 (empty queue), R10, R12, R13 and the Q4 entry motion on a release build passed on 2027-01-01,
run by hand by the maintainer. What R10 showed on screen was not recorded.
