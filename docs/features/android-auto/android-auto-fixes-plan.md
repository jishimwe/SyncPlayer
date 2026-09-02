---
type: plan
feature: android-auto
phase: 8
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/android-auto
---

# Android Auto — Completion & Fix Plan

> Follow-on round to [[android-auto-plan]] / [[android-auto-design]]. The original work
> built the browse tree and got playback running in the car, but several behaviours are
> still broken. This plan fixes them. See [[architecture]] for the MVVM/service layout and
> [[process]] for the implementation workflow.

## Reframing: this is a fix/finish job, not a greenfield build

The browse tree, manifest discovery, and playback **already work** — playback runs in the
car. We are **not** re-implementing `MediaLibraryService`. The real failures are in
**audio focus** and **media-session command handling**, and they were never fixable before
because there was **no working test loop**: three commits of speculative fixes
(`onConnect`, `onPlaybackResumption`, `isRecent`, album-context) were merged without ever
being verified on a head unit.

## Observed symptoms (from device testing)

1. **No audio handover on call or GPS** — playback doesn't pause/duck for phone calls or
   navigation prompts.
2. **Media buttons don't work** — hardware/steering-wheel transport controls have no effect.
3. **Other media apps don't stop our playback** — starting another player leaves both
   playing simultaneously. **Android Auto only — works correctly in phone-only playback.**
   (#1 is likely AA-only as well, to be confirmed.)

Plus: **DHU (Desktop Head Unit) could not be made to run**, which is why prior fixes were
unverifiable.

## Root-cause analysis

### Symptom → cause

| Symptom | Most likely cause |
|---|---|
| 1. No call/GPS handover | **Likely AA-specific** (confirm on phone). Built-in focus works in normal phone playback, so calls/nav ducking failing *only in the car* points to an AA-specific focus interaction, not a general misconfiguration. |
| 2. Media buttons dead | Needs live diagnosis. Candidates: (a) next/prev have no queue to act on due to the `onSetMediaItems` bug; (b) hardware `KeyEvent`s aren't reaching the session. |
| 3. Other apps don't stop us | **AA-only — confirmed working on phone.** The general audio-focus path is healthy; the bug is in how focus behaves when playback is driven through the Android Auto session. This is **not** a "reconfigure focus" fix. |

> **Key consequence:** because #3 (and probably #1) do *not* reproduce in phone-only
> playback, the dead `AudioFocusHandler` / telephony code is **cleanup, not the cause**, and
> a real Android Auto surface (DHU or car) is **mandatory** to diagnose and verify — the
> on-phone fallback below cannot surface these bugs.

### Dead / confused code feeding the chaos

- `app/src/main/java/com/jpishimwe/syncplayer/service/AudioFocusHandler.kt` — a complete
  ducking/fade audio-focus implementation that is **never instantiated** anywhere.
- `app/src/main/java/com/jpishimwe/syncplayer/service/PlaybackNotificationManager.kt` —
  an **empty stub** (`class PlaybackNotificationManager`, no body).
- `PlaybackService` manual `TelephonyCallback` (call pause/resume) + the `READ_PHONE_STATE`
  permission — **dead**: `READ_PHONE_STATE` is a runtime permission that is *checked* but
  never *requested*, so `registerCallListener()` always logs "not granted — skipping."

The only **live** audio-focus mechanism is ExoPlayer's built-in
`setAudioAttributes(attrs, handleAudioFocus = true)` in `PlaybackService.onCreate()`.

### Latent correctness bugs found by reading (not yet reported, but will bite)

- **`onSetMediaItems` always expands a tapped song into its *album*** — tapping a song
  inside a Playlist / Artist / Favorites plays the album instead, and starves next/prev of
  the correct queue (feeds symptom #2).
- **`onGetLibraryRoot(isRecent = true)`** returns a *playable* leaf as the root, so system
  resumption then calls `onGetChildren` on a numeric song id → `emptyList()`. Resumption
  broken.
- **`onGetItem`** only searches root-level children → `RESULT_ERROR_BAD_VALUE` for any deep
  item.
- **No `try/catch`** in browse/search callbacks → an empty/unscanned library surfaces as
  "Something went wrong" in the car.
- **Album art** uses the deprecated `content://media/external/audio/albumart/{albumId}`
  scheme (`MediaStoreScanner`), fetched by the *car's* process, which lacks our storage
  permission → art likely blank.

## Plan

### Phase 0 — Establish a feedback loop (THE unblock; do first)

Nothing else is worth doing until behaviour is observable. Three tracks:

- **0a. Get an Android Auto surface working.** Troubleshoot DHU methodically:
  - SDK Manager → install **"Android Auto Desktop Head Unit Emulator"** (SDK Tools → Extras).
  - In the **Android Auto phone app**: enable Developer Mode (tap version 10×) → Developer
    settings → **Start head unit server** + **Unknown sources**.
  - `adb forward tcp:5277 tcp:5277`, then run `desktop-head-unit.exe`.
  - Common breakages: AA phone app out of date, USB debugging off, port already forwarded,
    no "car" set up in AA yet, Windows firewall blocking the port.
- **0b. On-phone baseline check (NOT a substitute for an AA surface).** #3 is confirmed to
  work on the phone, so on-phone testing only establishes the baseline ("focus is healthy
  outside AA") and catches non-AA regressions. It **cannot reproduce #3 (or, likely, #1)** —
  those require a live AA surface (0a). Getting DHU or a car working is therefore on the
  critical path, not optional.
- **0c. Secondary fallback.** Google's **Media Controller Test** app to drive the browse
  tree and transport commands directly.
- **Standing logcat filters**: `MediaSession`, `AudioManager`/`AudioFocus`,
  `CarMediaService`/`AndroidAuto`, and our `logD`/`logW` tags.

**Exit criteria:** can trigger play/pause/skip and an audio-focus event and *see the result*.

### Phase 1 — Fix AA-specific audio focus (symptoms #1 & #3)

**Framing:** focus works in phone-only playback, so this is **not** a general
reconfiguration. The bug is specific to playback driven through the Android Auto session.
Diagnose against a live AA surface (Phase 0) with audio-focus logcat before changing
behaviour.

1. **Clean up first (clarity, not the fix):** remove `AudioFocusHandler.kt`, the empty
   `PlaybackNotificationManager.kt`, the manual `TelephonyCallback` block, and the
   `READ_PHONE_STATE` permission. This removes confusing dead paths so the live behaviour is
   unambiguous; it is not expected to fix #3 on its own.
2. **Diagnose the AA-specific behaviour** with logcat (`AudioManager`/`AudioFocus`). Concrete
   hypotheses to confirm/refute:
   - Does ExoPlayer actually call `requestAudioFocus` when playback is *started from AA*
     (via `onSetMediaItems`/`onAddMediaItems` → play), the same as when started from the
     phone UI?
   - When another app starts, is `AUDIOFOCUS_LOSS` *delivered* to us and ignored, or *never
     delivered* while AA holds the session active?
   - Does the AA-driven play path bypass the player's focus request (e.g. items set but
     play initiated in a way ExoPlayer's `AudioFocusManager` doesn't track)?
3. **Fix based on findings** — most likely a small correction to how the AA play path
   initiates playback so the player's built-in focus request fires, or an explicit focus
   request wired into the session's play lifecycle. Reuse the good ducking logic from the
   old `AudioFocusHandler` only if measurement shows the built-in handling is genuinely
   bypassed in AA.

**Exit criteria (verified on a live AA surface):** other apps pause us; nav prompts duck us;
calls pause then resume. Plus: phone-only behaviour unchanged (baseline regression).

### Phase 2 — Media buttons (symptom #2)

**Goal:** hardware play / pause / next / prev work.

1. **Diagnose first:** `adb shell input keyevent 85/87/88` (play-pause/next/prev) + a
   Bluetooth headset + DHU buttons, watching logcat for the session receiving the `KeyEvent`.
2. If events **don't reach the session** → fix session/foreground/manifest wiring (Media3
   normally needs no `MEDIA_BUTTON` manifest entry; confirm session active + service
   properly foregrounded).
3. If events **reach but no-op** → command availability / empty queue → resolved largely by
   Phase 3. Verify `Player.COMMAND_SEEK_TO_NEXT`/`PREVIOUS` are available.

**Exit criteria:** all four hardware transport actions verified.

### Phase 3 — Queue context & browse correctness (latent bugs)

1. **Fix `onSetMediaItems`** so a tapped song plays within the list it was tapped in
   (playlist/artist/favorites/album), not always its album. Encode the parent browse node
   into the playable item's media id (or reconstruct siblings from the parent) and build the
   queue from that. Also feeds correct next/prev for Phase 2.
2. **Fix `onGetLibraryRoot(isRecent)`** — return a browsable root, drive resume via
   `onPlaybackResumption`, not a playable leaf.
3. **Fix `onGetItem`** to resolve items at any depth.
4. **Wrap browse/search callbacks in `try/catch`**; add an empty-library
   "Open SyncPlayer on your phone to set up" node when the DB is unscanned.
5. Extend `MediaBrowseTreeTest` for queue-context and edge cases.

**Exit criteria:** tapping any song plays the correct queue; resumption works; empty library
shows a friendly node, not an error.

### Phase 4 — Album art across process (polish, likely needed)

Switch `albumArtUri` off the deprecated `albumart` scheme to
`MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI`; if the car's process still can't load it,
serve art via a small `ContentProvider` we own with read grants. Verify thumbnails render in
the car browse list.

### Phase 5 — Verify, regress, document

- Full pass on DHU/phone: browse, play-from-each-node, focus (call/nav/other-app), hardware
  buttons, resumption.
- **Regression check:** notification, lock screen, and Glance widget (the widget listens to
  the same player).
- `assembleDebug` + `test` green.
- Reconcile docs: [[android-auto-plan]] / [[android-auto-design]] are marked `complete` but
  inaccurate — update to reflect reality + this fix round.

## Decisions needed

1. **Audio focus strategy** — strip dead code and trust ExoPlayer's built-in focus first
   (recommended), building a custom handler only if testing proves it necessary? Or keep
   custom ducking/fades regardless?
2. **`READ_PHONE_STATE`** — OK to remove it and the manual telephony path? (Built-in focus
   handles calls; also avoids a sensitive-permission declaration on Play.)
3. **Doc location** — keep this as a separate fixes plan, or fold into [[android-auto-plan]]
   (flipping its status back to `in-progress`)?

## Verification summary

- `assembleDebug` succeeds after each phase.
- `test` passes (incl. extended `MediaBrowseTreeTest`).
- Live checks per phase exit criteria above.
- Regression: notification, lock screen, widget unaffected.

---

**Related**: [[android-auto-plan]] · [[android-auto-design]] · [[architecture]] · [[process]]
