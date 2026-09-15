---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# Now Playing widget -- Direction E, "the stack"

> **Chosen 2026-09-14.** Canvas: `.design/widget/` (`Main.dc.html` = current, `CurrentEmpty`,
> `DirectionA`..`DirectionC` + their `*Empty` day-one artboards, `DirectionD`/`DirectionD2`
> superseded, `DirectionE`/`DirectionE5`/`DirectionEEmpty` = STANDARD and
> `DirectionETall`/`DirectionETallEmpty` = TALL, `canvas.json`,
> `cover.jpg`, `wallpaper.jpg`). Published canvas:
> https://claude.ai/code/artifact/42ee5168-7c2c-4385-8165-afd565c888a0 . Workflow is
> [[screen-refinement-prompt]] and it is not optional. Harmonises with [[mini-player-plan]]
> (Direction DF1), whose home-screen peer this is.

## What this is

The widget is the **last surface in the app still wearing the pre-restyle look**, and it was never
touched by any wave of the library restyle. Four defects, all measured on device on 2026-09-14
against widget id 53 on the S22 Ultra:

- **Gradient `BrandAccent` border and rounded corners.** `widget_background.xml` is a 1dp
  `#FF1D58` gradient border (alpha `0x3D` -> `0xBF` -> `0x3D`, 135 degrees) at 16dp corners over an
  `#E6111113` fill, and `NowPlayingWidgetSections.kt:318` clips the art `cornerRadius(8.dp)`.
  Border, radius and `brandAccent` are the three things the restyle removed everywhere else.
- **The artist is routinely invisible.** `buildSubtitle` joins album + artist and the subtitle is
  `maxLines = 1` in a text column that only gets ~150dp of the 394. Real captures:
  `Man on the Moon: The End of Da...`, `the Billage of perception: chapter...`,
  `Live In Texas (June 7th, 2006) - Ar...`.
- **The responsive size set does not cover the placement.** See the size section below.
- **Album art silently falls back to the placeholder disc** on some tracks (`princesse` / Nekfeu
  showed it while every other track in the same run resolved). Cause not yet established: null
  `artworkUri` or a decode miss.

**[#133] is not part of this work.** It was re-run on 2026-09-14 across a plain skip, the Glance
45s session timeout and a cold launch after `am force-stop`, and did not reproduce; the
`Null RemoteViews on updateAppWidgetIds` line its diagnosis rested on turned out to belong to
**Samsung Music's** widget (id 32) and to be benign for both apps. Closed with the evidence.

## The measurement that set the layout

The first three directions (A, B, C) and the B+C merge (D, D2) all forced a choice between the
cover and the title, because they inherited the current code's **single row** -- art, then text and
transports side by side. That constraint was never real. From `dumpsys appwidget`, same home
screen, same launcher (Nova):

| Widget | `appWidgetSizes` | Layout | Transports |
|---|---|---|---|
| YouTube Music | `[394.0x86.28571, 738.0x34.285713]` | stacked right column | 5 |
| Samsung Music | `[410.0x102.28571, 754.0x50.285713]` | stacked right column | 5 |
| **SyncPlayer** | `[394.0x86.28571, 738.0x34.285713]` | **single row** | 3 |

**YouTube Music is at byte-identical geometry to ours** and fits art, title, artist and five
controls. Both neighbours do it by stacking: one text line over a transport row. The width was
never the constraint.

## The size strategy

**Decided 2026-09-14: narrow the advertised range to the two layouts that are actually drawn.**

The grid, derived from every Nova-hosted widget on the device (`dumpsys appwidget`):

| | 1 row | 2 rows | pitch |
|---|---|---|---|
| Portrait | 86.29dp | 188.57dp | 102.29, 16dp gap |
| Landscape | 34.29dp | 84.57dp | 50.29, 16dp gap |

`maxResizeHeight="200dp"` caps this at two rows; three would be 290.86dp.

The provider currently advertises 180x40 to 530x200 while `SizeMode.Responsive` declares only
`{250x72, 250x140}`, which leaves **two dead zones where no declared size fits**:

- **landscape 1-row, 34.29dp tall** -- less than half the smallest declared height, and too short
  to hold a 44dp tap target at all;
- **any 2-column placement, ~189dp wide** -- under the 250dp *both* entries declare.

The platform falls back to the smallest entry and logs a fit warning, so this degrades rather than
crashes -- but it means two reachable placements have never been designed or looked at.

Rather than draw layouts for strips nobody asked for, the range is narrowed to what exists:

```
minResizeWidth  250dp     maxResizeWidth  530dp
minResizeHeight 80dp      maxResizeHeight 200dp
SizeMode.Responsive({ STANDARD 250x86, TALL 250x188 })
```

**Why this matters beyond tidiness:** Glance composes **once per declared size**, and each
composition runs an art decode -- the exact path A9 (#128) just fixed. Every breakpoint is real
work on every widget update, so the set is kept at two.

*Lead, not a fact:* Samsung Music sits at **410 x 102.29** on this same grid where we get
394 x 86.29 -- exactly one full cell pitch, 16dp more in **both** axes. It appears to have opted
out of the host's default widget padding. The mechanism is unverified; if it holds, there is 16dp
of free height available and the STANDARD anatomy below gets easier, not harder.

## The anatomy -- STANDARD (populated, playing)

At the 4x1 placement, 394 x 86.29dp. `DirectionE.dc.html`.

- **Ground** -- `surfaceContainerHigh` `#2B2A2A`, opaque, `RectangleShape`. No border, no radius,
  no elevation. Separation from the wallpaper is carried by ground colour alone, which is the rule
  the standing decisions actually encode.
- **Art** -- 86dp square, **full-bleed flush to the leading edge**: no padding, no radius,
  `ContentScale.Crop`.
- **Right column** -- 16dp horizontal padding, two rows, 5dp between them:
  - **Row 1, text (~20dp).** A `Row`: title takes the weight and ellipsizes (`onSurface`
    `#E5E2E1`, 15sp, w600); artist has **no weight** (`onSurfaceVariant` `#C7C6CA`, 13sp, 6dp
    start padding). Because the artist is unweighted it **can never be pushed out** -- the title
    absorbs the truncation. The album is dropped.
  - **Row 2, transports (44dp).** Rating star, previous, play/pause, next. Play/pause is the one
    filled block: `accentColor.color` `#FFB2B8` ground, `onAccentColor` `#67001D` glyph, square.
    The rest are bare glyphs in `onSurface`. A fifth slot stays free.
- **Vertical budget** -- 8 + 20 + 5 + 44 + 8 = **85dp inside 86.29**, with the 44dp tap target
  intact.
- **Text width** -- 394 - 86 - 32 = **276dp**, against 150dp today: 84% more.

## The anatomy -- TALL (populated, playing)

At the 4x2 placement, 394 x 188.57dp. `DirectionETall.dc.html`.

The family rule is the same: **the cover hugs the leading edge and the top, sized to the text
block**; what changes is that the transports get their own full-width band instead of sharing a
row with the text.

- **Row 1 (88dp).** Art 88dp square, flush left and top, no padding, no radius. Text column takes
  the rest (394 - 88 - 32 = **274dp**): title at 17sp over **up to two lines**, artist at 13sp
  below it. Two lines are affordable here and are not at STANDARD.
- **Row 2 (the remaining ~100dp).** Transports on one full-width band, 16dp side padding, spread
  across 362dp: rating, previous, play/pause, next, and a fifth slot. Targets grow from 44dp to
  48dp, and the play block to 56dp.
- The empty state collapses the band to a single centred Play block (`DirectionETallEmpty`).

TALL is where the fifth transport slot is comfortable; STANDARD leaves it free.

## The day-one / empty state (`DirectionEEmpty` artboard)

Today `hasContent == false` gates `MediaControls` out entirely, so ~60% of the widget is dead and
**there is no way to start playback from it at all**. The replacement keeps the ground and the
placeholder art, and the transport row becomes a single accent Play block plus the words
"Resume where you left off".

This is the one place the plan adds behaviour rather than restyling it, and it is **gated on C14**
-- see below.

## What changes in code

| File | Change |
|---|---|
| `ui/widget/NowPlayingWidgetSections.kt` | `CompactContent`/`ExpandedContent` replaced by the stacked layout; `ControlButton` goes square; art size 56/80dp -> 86dp |
| `ui/widget/NowPlayingWidget.kt` | `SizeMode.Responsive` set re-cut (below) |
| `ui/widget/NowPlayingWidgetHelpers.kt` | `buildSubtitle` no longer joins album + artist; artist is its own field |
| `ui/widget/WidgetStateKeys.kt` | add a rating key |
| `ui/widget/WidgetActionCallbacks.kt` | add the rating-toggle callback |
| `ui/widget/NowPlayingWidgetUpdater.kt` | carry rating; pre-decode at the new art size; narrow the blanket `catch (e: Exception)` |
| `res/drawable/widget_background.xml` | delete the gradient border; solid `surfaceContainerHigh`, no corners |
| `res/drawable/widget_album_art_clip.xml` | drop the 8dp corners |
| `res/drawable/widget_control_bg.xml`, `widget_play_btn_bg.xml` | oval -> rectangle; play uses the semantic accent, not `#FF1D58` |
| `res/xml/now_playing_widget_info.xml` | reconcile `minHeight` / `minResizeHeight` / `targetCellHeight` with the responsive set |
| `res/values/strings.xml` | `widget_not_playing` -> "Nothing playing", plus the resume line and the rating content descriptions |

### The size set

Superseded by the size strategy above. In short: `resizeMode` range narrowed to 250x80 - 530x200,
`SizeMode.Responsive({250x86, 250x188})`, both dead zones removed by making them unreachable, and
`minHeight` / `minResizeHeight` / `targetCellHeight` reconciled with that set.

Correcting one claim from an earlier draft: `EXPANDED` (250x140) is **not** dead code in general.
It never renders at the 4x1 placement, but a 4x2 placement is 188.57dp and would select it today.
It has simply never been looked at, which is why TALL is drawn here rather than assumed.

## Decisions recorded

1. **Ground is opaque `surfaceContainerHigh`, square, borderless.** Standing decision; removes the
   gradient, the radius and `brandAccent` in one move.
2. **The accent is the semantic `#FFB2B8`, on the play block only.** This is the one place the
   [[screen-refinement-prompt]] amendments genuinely conflict: the mini player (DF1) and Now
   Playing (2A) both stripped accent off player chrome, while the detail screens sanction accent on
   a screen's single primary action. The widget is both kinds of surface; it is being treated as
   the latter. **Recorded explicitly so COMPARE can overturn it** -- it is a colour change, not a
   redraw.
3. **Stacked two-row right column**, from the neighbour measurement above.
4. **The artist is unweighted and the title absorbs truncation**; the album is dropped. This fixes
   the truncation defect outright rather than by shortening the string.
5. **The fifth transport slot is the rating, not shuffle/repeat.** Chosen 2026-09-14: SyncPlayer
   exists to sync ratings and play counts, and a star on the home screen is the one thing neither
   neighbour can offer.
6. **The empty state gets a single Play**, gated on C14.

## Dependencies and blockers

- **[#97] (DEF-4) blocks the rating slot.** `Rating.FAVORITE` is the same enum value as 5 stars and
  `getFavoriteSongs()` is really `getSongsByMinRating(4)`, so a widget star has no unambiguous
  meaning to toggle. Settle #97 before wiring it.
- **C14 blocks the empty-state Play.** `PlaybackService.restoreQueueAndPlay` (`:244`) never reads
  DataStore, so widget-play after a reboot restarts at track 1 position 0. Offering Play on an
  empty widget before that is fixed ships the defect straight into the user's face.
- Neither blocks the relayout.

**Therefore, phased:**

| Phase | Content | Blocked by |
|---|---|---|
| 1 | The relayout and de-branding: ground, art, stacked column, unweighted artist, square controls, semantic accent | nothing |
| 2 | The TALL breakpoint, the narrowed resize range, and a resize check on device | nothing (do it with 1: the two layouts share every token) |
| 3 | The rating slot | #97 |
| 4 | The empty-state Play | C14 |

Phase 1 is the spike. Phases 2-4 land after it, or fold in if their blockers clear first.

## Deliberate divergences / risks to weigh at COMPARE

- **Art grows from 56/80dp to 86dp.** A9 (#128) tuned `WidgetArtCache` and the pre-warm against the
  old sizes and the jank was measured back to the widget-removed baseline. That measurement does
  not transfer -- **re-run it**, per [[daily-driver-roadmap]] A9.
- **Full-bleed art has no inset to hide a bad crop.** `ContentScale.Crop` on a non-square cover
  will now show at the widget's edge.
- **A square accent block among bare glyphs may read heavy** at 44dp in a way the 2x drawing does
  not show. This is exactly the class of thing the drawn-vs-rendered gap catches.
- **The drawing is at 2x.** Every artboard is 788x172 px for legibility; the real surface is
  394x86.29dp. Judge type size on the device, not the canvas.

## COMPARE, pass 1 (2026-09-14, device)

Phases 1-2 built, installed and looked at on the S22 Ultra home screen, beside Samsung Music and
YouTube Music. Three findings, all now fixed:

- **The transports were bunched at the leading edge**, three 44dp buttons wrapping to 148dp inside
  the 276dp column and leaving a third of the widget dead. The spike read Glance's missing
  `horizontalArrangement` as "centre the group"; weighted `Spacer`s give a real edge-to-edge
  spread and are what the artboard draws. Fixed at STANDARD and TALL.
- **The artist read as stranded** at the far right rather than as a column edge. Not a defect in
  Decision 4 (the artist must never truncate, and does not) but a consequence of the row beneath it
  being bunched left; spreading the transports anchors the trailing edge and it now reads as
  deliberate.
- **Decision 2 is OVERTURNED.** The filled accent block was the loudest object on the whole home
  screen: a flat `#FFB2B8` slab among thin white glyphs, at 44dp exactly as drawn. The plan
  recorded this risk verbatim ("a square accent block among bare glyphs may read heavy at 44dp")
  and it is what the rendered surface confirmed. Play/pause is now a bare glyph carrying its
  primacy by size (32dp against 22dp at STANDARD, 40dp against 26dp at TALL), which is what both
  measured neighbours do and what the standing "accent never on player chrome" rule already says
  for the mini player and Now Playing. `WidgetAccent` / `WidgetOnAccent` are gone with it.

Two claims from the plan corrected by the device, both about things assumed rather than measured:

- **The corners were never square.** The launcher clips every widget to a rounded outline whatever
  `widget_background.xml` declares, so removing the 16dp radius changed nothing visible. Decision 1
  is untouched, but its radius half was moot for this surface from the start.
- **The play block was exactly square**: 154x154px measured at 3.5x density = 44.0 x 44.0dp. Its
  problem was weight, not shape.

Still outstanding from the verification list: both states at TALL, the 4x2 resize check, the
landscape dead-zone check, and the A9 jank re-measurement.

## Full audit, pass 2 (2026-09-15, device)

Ordered by severity. Every finding below was **measured on the S22 Ultra**, widget id 53, Nova,
against the installed `1.0.0-2` build (`fe685e2`). Evidence: `dumpsys appwidget`,
`dumpsys activity broadcasts`, `dumpsys dropbox --print data_app_crash`, `logcat -b events`,
`uiautomator dump`, screencaps.

### W1 -- CRITICAL. Pausing from the widget crashes the app, and the crash bricks the widget

`WidgetActionCallbacks.kt` starts the service with `startForegroundService(ACTION_*)`. Media3 only
guards the foreground-start promise for intents **it** recognises -- `MediaSessionService.onStartCommand`
(1.11.0) calls `stopSelfSafely()` only when `actionFactory.isMediaAction(intent)`
(`Intent.ACTION_MEDIA_BUTTON`) or `isCustomAction(intent)` (Media3's own `ACTION_CUSTOM`). Our three
constants are neither, so nothing keeps the promise if the start does not end in a posted foreground
notification.

Dropbox, 2026-09-15 11:54:43, verbatim:

```
android.app.RemoteServiceException$ForegroundServiceDidNotStartInTimeException:
  Context.startForegroundService() did not then call Service.startForeground():
  ServiceRecord{... com.jpishimwe.syncplayer/.service.PlaybackService}
Caused by: android.app.StackTrace: Last startServiceCommon() call for this service was made here
  at com.jpishimwe.syncplayer.ui.widget.PlayPauseCallback.onAction(WidgetActionCallbacks.kt:16)
```

30.0s after the widget play tap that started it, to the tenth of a second. Then, in the event log:

```
am_crash                    [12655,0,com.jpishimwe.syncplayer,...]
am_process_crashed_too_much [0,com.jpishimwe.syncplayer,10582]
am_proc_bad                 [0,10582,com.jpishimwe.syncplayer]
```

**`am_proc_bad` is what the user reports as "tap does nothing."** Once AMS marks the process bad it
refuses to start it for a broadcast, so every later widget tap dies in the queue:

```
FAILURE terminal ... reason:startProcessLocked failed   (manifest)
  name=androidx.glance.appwidget.action.ActionCallbackBroadcastReceiver
```

Reproduced three times in a row (play, previous, next -- all silent, process never started).
**Launching the app by hand clears it** and the transports work again immediately; verified.

So the widget is not "sometimes flaky": it kills its own app, and then stays dead until the app is
opened from the launcher. Every other finding here is cosmetic next to this one.

### W2 -- HIGH. Resume from a cold service plays queue item 0 at 0:00 (C14, now measured)

Widget showing **Ta reine -- Angele**, paused at 0:52. Service killed. Tap play:

```
D/SyncPlayer service:PlaybackService:restoreQueueAndPlay:283
  | Widget: cold start -- restored 1330 items and started playback
```

and the widget redrew as **(HWAA) -- (G)I-DLE**: item 0 of 1,330, from the top.

`PlayerRepositoryImpl.persistCurrentState()` writes `player_queue_index`, `player_position`,
`player_repeat_mode` and `player_shuffle` to DataStore on every transition. Neither cold path reads
any of them:

- `PlaybackService.restoreQueueAndPlay()` (`:263`) -- `setMediaItems` / `prepare` / `play`, no seek.
- `PlaybackLibrarySessionCallback.onPlaybackResumption()` (`:81`) -- returns
  `MediaItemsWithStartPosition(items, 0, 0L)`, so **Bluetooth, Android Auto and any media-button
  resumption have the same defect**, not just the widget.

`dumpsys media_session` also reports `mediaButtonReceiver=null`: no `MediaButtonReceiver` in the
manifest, so system playback resumption (the post-reboot resume notification) never reaches us at
all. Media3 1.11 `MediaSessionImpl.handleMediaControllerPlayRequestInternal` calls
`onPlaybackResumption(..., isForPlayback = true)` whenever a controller plays into an empty timeline
and then applies the returned index **and position** -- so fixing that one callback fixes every
surface at once, and the deprecated 2-arg override we implement should move to the 3-arg one.

### W3 -- HIGH. A long artist erases the title (Decision 4, inverted)

Measured, **Wow Thing** by a four-name Korean credit (SEULGI, SinB, Chung Ha, Soyeon): the widget
rendered the title as a bare `...` and gave the whole row to the artist.

The mechanism is the mechanism Decision 4 asked for. Glance compiles `defaultWeight()` to a
`LinearLayout` child with `width=0dp` + weight; the unweighted sibling is measured at `wrap_content`
**first**, up to the whole row, and the weighted child takes what is left -- which for a four-artist
credit is nothing. "The artist can never be pushed out" is true; the unrecorded consequence is that
the artist can push out the *title*.

With a short artist (`Ta reine` / `Angele`) it renders, but as two labels pinned to opposite edges of
one line -- the "stranded" reading COMPARE pass 1 already flagged and left in. Both measured
neighbours stack artist under title; so does the mini player (DF1).

### W4 -- HIGH. TALL never renders. The 4x2 placement draws STANDARD in a 2-row box

Resized widget 53 to 4x2 on the real home screen. The host then reports
`appWidgetSizes=[394.0x188.57143, 738.0x84.57143]`, i.e. exactly the size `TALL` (250x188) is
declared for. `uiautomator dump` of the result:

```
root      [28,1312][1412,1934]   = 395.4 x 177.7 dp
art       [28,1472][329,1773]    = 86 x 86 dp, vertically centred (160px above, 161px below)
title     [385,1505][1194,1568]
artist    [1194,1512][1356,1561]
prev/play/next  154x154 px each  = 44 dp
```

That is `StandardContent` -- 86dp art centred in a 177dp box, 44dp targets, ~46dp of dead ground
above and below -- not `TallContent`, which would put the art at the top and give the transports
their own band. **Phase 2 shipped a breakpoint that has never once been selected**, which is also why
nobody noticed it was never checked.

Note the landscape entry the same placement advertises: **84.57dp**, *below* `STANDARD`'s declared
86dp, so at 4x2 in landscape no declared size fits at all and the host falls back. The narrowed range
from the size strategy did not close that dead zone; it moved it.

### W5 -- MEDIUM. Skips force playback

`onStartCommand` runs `player.seekToNext(); player.play()` (`:243`) and the same for previous.
Skipping while paused starts playing. Neither neighbour does this.

### W6 -- MEDIUM. Art misses are re-decoded on every widget update

The placeholder-disc question in "Still open" is answered: it is an **open miss, not a null
`artworkUri`**. Logcat, on `Ta reine`:

```
E/SyncPlayer ui.widget:NowPlayingWidgetHelpersKt:decodeSampledAlbumArt:75 | Failed to load album art
  java.io.FileNotFoundException: No album art found
    at android.content.ContentResolver.openInputStream(ContentResolver.java:1534)
    at ...NowPlayingWidgetHelpersKt.decodeSampledAlbumArt(NowPlayingWidgetHelpers.kt:63)
```

`WidgetArtCache.getOrDecode` returns early on a null decode (`?: return null`) and never memoises the
failure, so the pre-warm in `NowPlayingWidgetUpdater` and the lookup inside `AlbumArt` each re-run a
failing ContentResolver open on **every** update -- twice per update, logged twice per update, one of
them on Glance's composition thread. That is the A9 path the widget-art fix was meant to clear. Not
rare, either: `Ta reine` and `CHE.R.RY` both missed in one short run.

### W7 -- MEDIUM. The album-art content description is an unformatted format string

`uiautomator` reads the art node's `content-desc` as the literal **`Album art for %1$s`**.
`NowPlayingWidgetSections.kt:103` calls `context.getString(R.string.cd_album_art)` with no argument;
every other call site in the app passes the album or song name.

### W8 -- LOW. No `android:initialLayout`

`dumpsys appwidget` shows `initialLayout=#0` for our provider. `res/xml/now_playing_widget_info.xml`
declares none. It is a required attribute of the provider contract and it is what the host draws
between placement (or reboot, or app update) and the first Glance composition. Glance ships
`@layout/glance_default_loading_layout` for exactly this.

### W9 -- Not ours. Force-stop masks the widget

After `am force-stop` the provider goes `stoppedPkg=true` and the host replaces the widget with the
app-icon placeholder; taps do nothing until the app is launched. Platform behaviour, recorded so it
is not mistaken for W1 -- the difference is `stoppedPkg`, which W1 does **not** set.

### W10 -- Not reachable here. Landscape

Nova keeps this home screen in portrait, so the landscape entry of `appWidgetSizes` never applies on
this device. The plan's "rotate and confirm the narrowed `minResizeHeight` keeps landscape out of the
dead zone" check cannot be performed on this launcher; that is not evidence the dead zone is closed
(see W4, where the landscape entry is 84.57dp against a declared 86dp floor).

### What this changes about the plan

- **Phase 4 ("the empty-state Play", blocked on C14) is no longer the only thing C14 blocks.** C14 is
  live on the button that already ships, and on Bluetooth and Auto. It is W2, and it is not a phase-4
  concern.
- **The transport plumbing itself is wrong**, not just its semantics: three custom actions on
  `startForegroundService` is the pattern that produces W1 and W5. Media3's own `ACTION_MEDIA_BUTTON`
  path is protected by `stopSelfSafely()`, reaches `onPlaybackResumption`, and would delete
  `PlaybackService.onStartCommand`'s custom block entirely.
- **Decision 4 needs overturning at COMPARE, the way Decision 2 was** (W3).
- **Phase 2 is not done** (W4); it is drawn, built, and dead at every real placement.

## What the audit fixed, 2026-09-15

W1, W2 (both halves), W5, W6, W7 and W8. **W3 and W4 are untouched** and are the next round: they
are design decisions, not defects with one right answer.

### The transports no longer start a foreground service

`PlaybackService`'s three `ACTION_*` constants, its `onStartCommand` and `restoreQueueAndPlay` are
gone. The widget now connects a short-lived `MediaController` and sends one session command
(`WidgetPlaybackCommands`), which `WidgetPlaybackCommandHandler` runs against the session's player.

Binding carries no foreground promise, so W1 cannot recur: a `bindService` is allowed from the
background and Media3 promotes the service to the foreground itself, from inside the service, once
playback actually starts.

Two things the device taught during the fix, both now in code comments:

- **A Glance `ActionCallback` runs on a `ReceiverRestrictedContext`**, which refuses `bindService`
  outright (`ReceiverCallNotAllowedException`). The connection has to go through
  `context.applicationContext`.
- **A command, not a plain `controller.play()`.** With `play()` the resumption resolves
  asynchronously while the widget's controller is already being released; the session had no other
  client, and on device it was destroyed **~20ms after connecting**, before the restore landed.
  A command the caller can `await()` closes that window.

### Resume starts where you left off

`onPlaybackResumption` now reads the saved index and position, via a new shared
`SavedPlaybackSessionReader` (Room queue + DataStore position, validated against each other), and
moved to the 3-arg overload so a metadata-only call returns just the item it would play. The keys
moved to `PlaybackStateKeys` so `PlayerRepositoryImpl` and the new reader cannot drift.

`androidx.media3.session.MediaButtonReceiver` is declared in the manifest, so system playback
resumption reaches the app at all; `dumpsys media_session` now names it instead of `null`.

**The follow-on half.** Restoring at the saved index only helps if something *saves* it while the
widget is driving. `PlayerRepositoryImpl` cannot -- it lives with the app's UI -- so a widget skip
was never recorded. Measured: two widget skips CHE.R.RY -> Hide&Seek, relaunch, and the player came
back on **CHE.R.RY**. `PlaybackService` now persists index/position/repeat/shuffle from its own
player listener (`SavedPlaybackSessionWriter`), deliberately leaving `QUEUE_IDS` to
`PlayerRepositoryImpl`, which owns queue mutations.

### Verified on device (S22 Ultra, widget 53, this build)

| | Before | After |
|---|---|---|
| Pause from the widget | `ForegroundServiceDidNotStartInTimeException` 30s later, then `am_proc_bad` | no crash 60s on, process alive, notification kept |
| Every tap after that crash | `startProcessLocked failed`, silent | n/a -- the crash is gone |
| Cold play, widget showing CHE.R.RY | played 화(火花) (HWAA), item 0 of 1,330, at 0:00 | resumed **CHE.R.RY at 0:45** |
| Skip while paused | started playing | stays `PAUSED(2)`, new item, position 0 |
| Widget skips then relaunch | rewound to the pre-skip track | restores **Hide&Seek**, the track the widget showed |

**Not verified on device: the cold skip** (skip with an empty player). It shares `restore()` with
the cold play that *was* verified, and its arithmetic is unit-tested, but the specific press was
never reproduced -- Media3 keeps the service foregrounded while paused, so `am kill` will not
produce an empty player without a force-stop, and a force-stop masks the widget.

Also observed, not acted on: `Null RemoteViews on updateAppWidgetIds` was logged against **widget
53**, ours, during a normal update. The pass-1 note attributing that line to Samsung Music's widget
32 is at least incomplete. It did not misrender, and #133 stays closed, but the line is not the
other app's alone.

### Tests

**493 unit tests**, up from the 433 floor: `SavedPlaybackSessionReaderTest` (9),
`SavedPlaybackSessionWriterTest` (5), `WidgetPlaybackCommandHandlerTest` (11),
`PlaybackResumptionTest` (4), `WidgetArtCacheMissTest` (4). `WidgetArtCache` swapped
`android.util.LruCache` for an access-ordered `LinkedHashMap` so its behaviour is reachable from a
JVM test at all -- the same treatment A9's fix needed for the same reason (`27bf771`).

## Still open

- **W3 -- the text block.** Decision 4 is broken as written (a long artist erases the title) and
  needs redrawing, not patching. Stacking artist under title is what both neighbours and the mini
  player do, but it does not fit the 86.29dp budget beside a 44dp transport row without giving
  something up. Needs a canvas round.
- **W4 -- why TALL never selects**, and whether to fix the breakpoint or drop it.
- Whether Samsung Music's extra 16dp per axis is a padding opt-out we can also take. Nova exposes a
  per-widget **Padding** item in its long-press menu, which is a lead on the mechanism.
- *Answered by the audit:* the placeholder-disc fallback is an **open miss**, not a null
  `artworkUri` (W6), and the accent block did **not** survive COMPARE (decision 2, pass 1).

## Verification (the four gates + device)

```
.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

All four before any commit. Unit floor is **433** and may not drop. Then, on device:

- COMPARE the built widget against `DirectionE.dc.html`, on the home screen, at the real placement.
- Both states: playing and nothing-playing.
- Resize to 4x2 and confirm TALL selects; resize back and confirm STANDARD does.
- Rotate, and confirm the narrowed `minResizeHeight` keeps landscape out of the old dead zone.
- Re-measure track-change jank per A9, because the art size changed.
- `svc bluetooth disable` first (the paired Bose auto-pauses over AVRCP), and remember
  `cmd media_session dispatch` targets whichever app owns the active session -- usually Samsung
  Music, not SyncPlayer.

## Spike hygiene

Own worktree, one screen, per [[screen-refinement-prompt]]. A fresh worktree cannot build until
`local.properties` and `google-services.json` are copied in. Never run `gradlew --stop` while
another agent is building. Commit with an explicit pathspec -- the tree carries unrelated dirty
files that must never be committed.

[#97]: https://github.com/jishimwe/SyncPlayer/issues/97
[#128]: https://github.com/jishimwe/SyncPlayer/issues/128
[#133]: https://github.com/jishimwe/SyncPlayer/issues/133
