---
type: plan
feature: screen-refinement
status: in-progress
tags:
  - type/plan
  - status/in-progress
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
4. **REVISED at COMPARE pass 3.** As written -- "the artist is unweighted and the title absorbs
   truncation" -- this inverted on device: the unweighted sibling is measured first, so a
   four-name credit erased the title (W3). Now **one joined line at STANDARD** (title first,
   `joinTitleAndArtist`), and the stack survives only at **TALL**, where there is room for it.
   The album stays dropped. Alternatives and their failure modes are in pass 3.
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

W1, W2 (both halves), W5, W6, W7 and W8. **W3 and W4 were left untouched** as design decisions
rather than defects with one right answer; both were settled in COMPARE pass 3 below.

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

Pass 3 took it to **497**: `WidgetHeadlineTest` (4), over the pure `joinTitleAndArtist`. That is
the whole of what a JVM test can see here -- the join's contract, not the row that renders it. The
layout half of W3 and all of W4 are invisible to this suite, as every restyle in this project is,
and were checked by measuring the device instead.

## COMPARE, pass 3 (2026-09-15, device) -- W3 and W4

Both of the audit's open design questions, on the S22 Ultra, widget 53, Nova, measured with
`uiautomator dump` at density 3.5 and cross-checked against `dumpsys appwidget`. Before/after
captures are `.design/widget/_compare3-*.png`.

### W4 -- the mechanism, established

**Declared sizes are compared against the host view's own content box, not against the
`appWidgetSizes` the host advertises.** Three layers, each verified rather than inferred:

1. **Glance never chooses.** On API 31+ `ForEachSize` (`SizeBox.kt:104`) takes `sizeMode.sizes`
   verbatim, composes one `SizeBox` per declared size with `LocalSize.current` set to that
   *declared* size, and `RemoteViewsTranslator.translateComposition` packs them into a platform
   multi-size `RemoteViews(Map<SizeF, RemoteViews>)` via `Api31Impl.createRemoteViews`. All
   entries ship; the host picks one.
2. **The host picks by `fitsIn`**: keep every entry where `ceil(available) + 1 > declared` in both
   axes, take the largest by area, and **fall back to the smallest entry when none fits**.
3. **`available` is ~5.15dp shorter than advertised**, before the launcher adds its own padding.

A probe build that rendered `LocalSize.current` into the title and declared
`{72, 81, 84, 174, 178, 182}` pinned the boundary at both placements exactly:

| Placement | `appWidgetSizes` | `rootView` measured | SizeBox chosen | Rejected |
|---|---|---|---|---|
| 4x1 | 86.29dp | **81.14dp** | **250x81** | 84, 86 |
| 4x2 | 188.57dp | **177.71dp** | **250x178** | 182, 188 |

So `TALL = 250x188` was **unreachable by construction**: the only 4x2 placement this device has
offers 177.71dp, and 188 fails `fitsIn` against it. It had never been selected once.

**And neither was `STANDARD = 250x86`.** At 4x1 only 81.14dp is available, so 86 fails too;
STANDARD drew solely because it is the *smallest* declared entry and the host falls back to the
smallest. Two consequences the plan had not recorded:

- **The vertical budget was computed against a box that does not exist.** "8 + 20 + 5 + 44 + 8 =
  85dp inside 86.29" -- the real content box is **81.14dp**, and the measured column was
  16.29 (text) + 5.14 (spacer) + 44 (transports) = 65.43dp centred in it.
- **The art is not square at STANDARD.** Declared 86dp, rendered **86.00 x 81.14** -- full-bleed
  vertically, clipped by 5.15dp. (At TALL it is a true 86 x 86.) Third claim in this plan
  corrected by the device rather than by reading, after pass 1's two.

**Nova's per-widget Padding is the second layer, and it also closes a standing open question.**
Toggling it off for widget 53: the advertised sizes became
`[410.0x102.28571, 754.0x50.285713]` -- **byte-identical to Samsung Music's row in the table
above** -- the view grew to 411.43 x 97.14dp, and the chosen SizeBox moved 81 -> 84. So Samsung
Music's "extra 16dp per axis" is **not a padding opt-out an app can take**; it is a launcher
setting the user holds, per widget. That option is closed, and the 16dp is not available to us.
The residual 5.15dp gap survives with Nova's padding off (102.29 advertised -> 97.14 real), so it
is `AppWidgetHostView`'s own, not the launcher's.

**Fix: keep both breakpoints, declare what each layout needs instead of what the cell measures.**

```
STANDARD 250x72   (~9dp under the 4x1 box -- a genuine fit, not a fallback)
TALL     250x130  (~49dp over the 4x1 box, ~48dp under the 4x2 box)
```

Deleting TALL was the alternative and was rejected: with the mechanism understood the fix is one
number, the layout was already drawn and built, and a 4x2 placement is reachable in two gestures.
Declaring the *requirement* rather than the *cell* is also what stops this recurring on a host
with different padding -- the old numbers were not merely wrong here, they were unselectable
anywhere that applies any padding at all.

Side effect worth naming: a **4x2 landscape** placement advertises 84.57dp, under the old 86dp
floor, so nothing fitted and the host fell back. At 72dp STANDARD is a real fit there. That dead
zone is closed -- by the declared set, not by the `minResizeHeight` range, which is a different
knob entirely. The 4x1 landscape strip (34.29dp) is still below `minResizeHeight="80dp"` and so
still unreachable, unchanged and deliberate.

**TALL, rendered for the first time**, measured: root 395.43 x 177.71dp; row 1 86.00dp with the
art a true 86 x 86 flush top-left, title 18.29dp over a 4dp gap over artist 14.57dp; row 2 a
91.71dp band with the transports 363.43dp edge to edge at 48 / 56 / 48dp targets and 26 / 40 /
26dp glyphs.

### W3 -- the anatomy, decided

The plan's premise for stacking was wrong, and the device says so. **Neither neighbour stacks
artist under title at this size**, and nor does the mini player:

| | metadata | controls | box |
|---|---|---|---|
| YouTube Music | `trackname` + `dash` + `byline`, **one 29.14dp line**, left-packed | 50.00dp, five 48.00dp targets | 79.14dp |
| Samsung Music | one TextView, title and artist **joined** ("Run For Roses - NMIXX"), 26.57dp | 49.43dp, five 49.43dp targets | 96.57dp |
| Mini player (DF1) | title + remaining time -- **no artist at all** | -- | 50dp NOW band |

Both neighbours also left-pack their metadata; neither pins a label to the trailing edge, which is
what produced the "stranded" reading pass 1 left in. And both spend their spare vertical on
**bigger targets and more of them**, not on a second text line.

**Decision 4 is REVISED: one line, one `Text`, title and artist joined** by
`R.string.widget_title_artist` (`%1$s · %2$s`, the `song_separator` dot the library rows already
use), via the pure `joinTitleAndArtist` in `NowPlayingWidgetHelpers.kt`.

The defect class being fixed is *a view collapsing to a stub*, and a single string is the only
arrangement in which that cannot happen: truncation is character-level from the end, so the title
always leads and the artist degrades mid-word. Measured before and after, same track
(**Wow Thing** / `슬기 (SEULGI), 신비 (SinB), 청하 (Chung Ha), 소연 (Soyeon)`):

| | title node | text block |
|---|---|---|
| Before | **11.14dp** -- a bare `…` | two views, 186.29 + 91.14dp, pinned to opposite edges |
| After | 277.43dp, reads `Wow Thing · 슬기 (SEULGI), 신비 (…` | one view, left-packed |

**Rejected, with reasons:**

- **Stack title over artist at STANDARD** (what the W3 entry proposed). It fits -- 16.29 + 14.00 +
  2 + 44 = 76.29dp in 81.14 -- but only by spending every remaining dp: it locks the targets at
  44dp forever, leaves ~2.4dp above and below, and takes the room Phase 3's rating star and the
  reserved fifth slot will want. Neither neighbour spends its vertical this way. Kept at **TALL**,
  where there is room for it in two colours, so the responsive set earns its second entry rather
  than redrawing one anatomy bigger.
- **Two views, both weighted.** Glance 1.1.1's `defaultWeight()` takes no weight value, so this is
  a 50/50 split: a short artist starts at the row's midpoint with dead space before it, and a
  merely-longish title truncates at half width. Worse in the common case than in the rare one.
- **Two views, swap which is unweighted** (title wrap-first, artist weighted). This is the
  neighbours' priority and preserves the two colours, but its failure mode is the mirror image of
  the bug: a long title -- routine in this library (`Man on the Moon: The End of Da...`) -- leaves
  the artist as a bare `…`. Trading one stub for another.
- **Pre-truncate the artist string to N characters.** Font- and locale-dependent, and the case
  that broke it is double-width Korean glyphs. Fragile.
- **Reclaim the 16dp from the padding lead.** Now verified as *not available* -- see W4 above.

**What the freed space bought: targets grow 44dp -> 48dp at STANDARD.** Measured after:
16.57 (text) + 6.00 (spacer) + 48.00 (transports) = **70.57dp** in the 81.14dp box, 5.29dp above
and below. Backgrounds are transparent, so only the target grows; the 32/22dp glyph ratio pass 1
settled is untouched. This closes a gap against both neighbours (48.00 and 49.43dp) rather than
inventing a number.

The cost is the two-tone title/artist colouring, which Glance cannot do inside one `Text` (no
`AnnotatedString` in 1.1.1). Samsung Music accepts the same cost at the same size. Recorded
explicitly so COMPARE can overturn it, the way Decision 2 was.

### Newly surfaced, not fixed here

- **W11 -- TALL has a void down its middle.** Now that it renders: row 1 is pinned to the art's
  86dp while its text needs 36.86dp, and row 2 is 91.71dp while the controls need 56dp, so the
  widget reads as two clusters with ~50dp of dead ground between them and ~18dp under the
  transports. The artboard has the same proportions and did not show it at 2x -- the drawn-vs-
  rendered gap again. The obvious fix is a taller cover at TALL, but `WidgetArtSize` is
  deliberately one value for both breakpoints so the pre-warm decodes once per update (A9 / #128);
  a second size means a second decode. Needs its own round, with the jank re-measurement.
- **The empty state at TALL is over half dead ground.** `hasContent == false` gates the whole
  transport band out, leaving the placeholder disc, "Nothing playing", and ~92dp of nothing. This
  is Phase 4 (blocked on C14), but it is materially worse at TALL than the STANDARD case the plan
  was written against. Captured as `_compare3-after-tall-empty.png`.
- **The empty state is rarer than assumed.** Deleting `files/datastore/appWidget-53.preferences_pb`
  and relaunching did *not* produce it: W2's `SavedPlaybackSessionReader` restores the session on
  launch and the updater immediately repopulates the widget. Day one now means a genuinely fresh
  install, before any playback. The empty captures here came from a build that forces
  `hasContent = false`, not from a reachable state.

### Verified on device

| | Before | After |
|---|---|---|
| 4x1, long artist | title a bare `…` (11.14dp), artist took the row | `Wow Thing · 슬기 (SEULGI), 신비 (…`, title leads |
| 4x1 targets | 44.00dp | **48.00dp** |
| 4x2 | `StandardContent` -- 86dp art centred in 177.71dp, ~46dp dead top and bottom | **`TallContent`** -- art 86x86 flush top-left, stacked title/artist, 91.71dp transport band |
| 4x2 landscape (84.57dp) | no declared size fits, host falls back | STANDARD is a genuine fit |

Not verified: landscape itself (Nova keeps this home screen portrait -- W10 stands), and the A9
track-change jank re-measurement, which the plan still owes and which W11 will move again.

## Round 2 canvas (2026-09-16) -- F2, decided and built

Canvas: <https://claude.ai/artifact/8fiVSxiGSLBYgVihyM1rh1>, mirrored at `.design/widget/round-2/`.
Round 1 (A-E) stays untouched in `.design/widget/`.

The position indicator was dropped -- it is the one element needing continuous updates, which is
what pass 3 confirmed was making the widget go stale. The canvas existed to answer what fills the
row it would have occupied. Three variants were drawn on sampled ground; **F2 (up next) won**.

- **F1 (shuffle + repeat)** rejected: it fills the last slot, so Decision 5's rating star would have
  had nowhere to land. Picking it meant overturning Decision 5, not deferring it.
- **F3 (two text lines)** rejected: it buys the second line by dropping targets back to 44dp -- the
  one variant that would not have fixed the sub-minimum target. Its square cover and its grouped
  cluster survived into F2 regardless.
- **F2** adds a NEXT band in the mini player's own vocabulary (`MetaLabelSmall` 10sp over 13sp), and
  **adds no controls**, so `WidgetActionCallbacks.kt` is untouched.

**Rebalanced after a first draft read lopsided.** Grouping the transports at the leading edge put
the heaviest object at 37% of the width and gave the column two text left edges. The fix is
`MiniPlayerNowBand`'s own shape -- weighted text, then a transport cluster at the trailing edge.
Two rules fall out and place every row in the family:

- **Transports cluster when they share a row, spread when they own one.** This makes the
  nothing-queued fallback load-bearing rather than tidy: with the cluster anchored trailing, simply
  dropping the NEXT band would leave the *left* third dead -- pass 1's defect, mirrored.
- **NEXT inlines where the row is wide enough (TALL, 194dp) and stacks where it is not**
  (STANDARD, 121dp).

**W11 is answered:** the cover grows at 4x2 to fill the height, which is what closes the dead
ground. It costs a second art decode size, as predicted -- so the A9 re-measurement is now owed
twice over.

**Reconciled against pass 3, after the fact.** The canvas was drawn before `952248a` was found
(it sat unmerged on `worktree-agent-af520a727b0e5f780`), and pass 3 corrected three of its claims:
its breakpoint numbers were inferred where pass 3 measured them with a probe build; its "square
cover defect fix" is a trade pass 3 had already declined, since a true square means guessing each
host's padding; and it proposed swapping the text row's weights, where pass 3's single joined
`Text` is the stronger fix. The canvas carries all three corrections.

**One thing the canvas draws that the build cannot.** `Main.dc.html` shows the artist dimmer and
smaller on the joined headline. Glance `Text` takes a plain `String`, and one joined `Text` means
one style. Either redraw it flat or accept the drawing is aspirational on that line.

**Built in `f6c5330`.** All of F2's additions landed: the NEXT band (stacked at STANDARD, inlined
at TALL), the sampled ground (`WidgetSkin.kt`, with Palette in the updater and never in a
composable), the trailing cluster with its spread fallback for a queue with nothing next, the
shared empty state, and the grown 4x2 cover that closes W11. Two rules place every row in the
family: transports cluster when they share a row and spread when they own one, and NEXT inlines
where the row is wide enough and stacks where it is not. Device-checked in the same session, but
only the ground: warm brown #251611 under a red cover, neutral #201F1F under two low-saturation
ones, and a widget skip moved the track and the NEXT band together. **The empty state and TALL
were not seen** -- see Still open.

## W12 -- the widget lagged the track by up to 1.2s (2026-09-16, device)

Reported as "the widget doesn't update when I change songs in app", and it survived
`b5e0466`, which is why it read as the same bug twice. It is not the same bug: `b5e0466` fixed
**ordering**, and this is **latency**. Nothing was ever lost -- which is exactly why it was always
correct by the time you tapped it.

Measured with temporary `logD` instrumentation, one track change from Now Playing's next:

| Phase | Cold cover |
|---|---|
| art decode + Palette | 181ms |
| DataStore write | 51ms |
| `updateAll` | 156ms |
| **tap -> host receives the view** | **1.15s** |

Nothing was visible until the last of those finished. `updateAll` is expensive because
`SizeMode.Responsive` makes Glance compose **every declared size** and serialise a bitmap for each,
and the art work had just got heavier: the round-2 cover made it two decodes, one of them 170dp
(595px, ~1.4MB). **The build spec flagged that bitmap as "verify before shipping" and it was not
verified** -- this is that verification arriving late, via the user.

### The fix (`9758d85`)

Two phases. Phase 1 writes only what is already in hand -- title, artist, next, isPlaying -- and
calls `updateAll` immediately. Phase 2 decodes, quantizes, then writes the art URI and swatch and
updates again. Phase 1 deliberately leaves the **old** art URI in place: the new bitmap is not
decoded yet, so writing it would make `AlbumArt` miss its cache and decode on Glance's composition
thread, which is the path A9 (#128) exists to keep clear.

Phase 2 is skipped entirely when the cover has not changed -- pause, resume, queue edit, shuffle
toggle. The consumer also drops a snapshot identical to the one it just applied: one track change
fires two or three player callbacks that often describe the same state, and the conflated channel
only collapses what is still *queued*, so a single tap was doing the whole job twice.

Measured after, isolated taps: **text at 220ms and 285ms** against ~476ms before, cover following at
~490-570ms. Halved, not eliminated. Bursts are noisier -- the first update after the process comes
to the foreground still runs ~630ms on a cold DataStore and composition.

### What the neighbours actually do (measured, same device, same method)

The obvious question was how other players make this feel instant. **Samsung Music does not use a
lighter framework -- it uses Glance too.** Its widget action intent carries
`dat=glance-action:/...`, Glance's own action-URI scheme, and its log line is
`SMUSIC-AppWidget: UseCase updateAll`.

```
43.261  tap intent received
43.298  track changed                  +37ms
43.357  updateAll called               +96ms
43.433  framework touches widget 32   +172ms
```

So ~172ms against our 220-285ms: the same order, not a different league. What they do is **less per
update** -- no Palette (their ground is a fixed surface, not sampled), one small cover, and almost
certainly one declared size. The difference is appetite, not craft: the sampled ground and the grown
4x2 cover are both round-2 decisions, and both are billed on every skip.

### The two remaining levers, and which fixes what

- **Text latency** is now entirely DataStore + Glance composing **two** declared sizes. The only
  cuts are dropping the TALL breakpoint or shrinking `TallArtSize`. Samsung's 172ms is what one
  declared size looks like.
- **Cover/ground latency** is Palette. A **Room-backed swatch store** would remove it for any album
  played before, on any previous launch.

**The swatch store does NOT fix the text lag** -- it is phase 2 only. Recorded explicitly because
the two were conflated once already in this session.

### The swatch store, scoped but not built

`ArtistImage` / `ArtistImageDao` is the precedent, line for line. Today there are **two** independent
swatch computations, both memory-only and both lost on process death: `CoverSwatchCache`
(`NowPlayingSkin.kt`, used by Now Playing, the mini player and the queue sheet) and
`WidgetArtCache.swatchOf`. Every app restart re-quantizes every cover you touch, in two caches.

| Step | Detail |
|---|---|
| Entity + DAO | `CoverSwatch(artUri PK, swatch INT?, computedAt)` |
| Migration | version 10 -> 11, one `CREATE TABLE`; migrations here are hand-written `execSQL` |
| Store | `getOrCompute(artUri)`; **must memoise nulls** -- the W6 miss-memo lesson, since plenty of `artworkUri`s do not resolve |
| Widget | `NowPlayingWidgetUpdater.update()` takes the store; `PlaybackService` is already `@AndroidEntryPoint` |
| App | point `rememberCoverSwatch` at the same store -- the invasive half, three composables reach it via `LocalContext` |
| Optional | a backfill worker after a scan; WorkManager is already wired for `SyncWorker` |

Not synced to Firestore: derived, device-local, cheap to recompute. Expected effect: phase 2
~270ms -> ~120ms, and the durability wart gone. Phase 1 unchanged.

## Still open

> **Largely superseded by COMPARE passes 5 and 6.** Closed since this list was written: **TALL
> and W11 have been seen on a device**, the **A9 re-measurement is done and passes**, the **play
> block is decided (bare) and shipped**, **006e4a4 is verified under shuffle**, and -- in pass 6
> (2026-09-20) -- **the empty state has finally been seen**, which was the last surface in the whole
> effort never put on a screen. **The widget COMPARE was accepted and closed on 2026-09-21.** The
> only item left from this list is W12's two remaining levers, neither of them gating. Read the pass
> 5 and 6 sections for the current state, and note that pass 5 also found a CRITICAL shipped defect
> (W13) that this list predates.


- *Closed by `f6c5330`, and both still unseen:* **W11 -- the void down TALL's middle.** The cover
  now fills the band's height at `TallArtSize` wide. It cost the second art decode size the finding
  predicted, so both sizes are pre-warmed in the updater. And **Phase 4 at TALL**, built from
  `MainTallEmpty.dc.html`: one centred Play, where play/pause sits in the spread band above. Neither
  has been driven on device -- TALL needs a resize, and the empty state needs an empty player that a
  force-stop cannot give (W9).
- *Done in pass 5:* **the A9 jank re-measurement** the plan had owed since the art grew to 86dp.
- **W12's two remaining levers.** Text latency is now DataStore + Glance composing two declared
  sizes; the only cuts are dropping TALL or shrinking `TallArtSize`. Cover latency is Palette, and
  the Room-backed swatch store above is scoped but not built. **They fix different halves.**
- *Closed by passes 5 and 6:* **F2's empty state and TALL.** TALL was seen in pass 5; the empty
  state in pass 6, via the remove-and-re-add route. The empty state was only ever captured at
  218dp, under its own 250dp minimum -- see pass 6 for what that does and does not settle.
- *Decided in pass 5:* **the filled play block**, which read LOUD at 48dp against the sampled
  ground -- the same weight objection COMPARE pass 1 raised against the accent version, in a
  quieter colour. Shipped bare (`4ca9390`). The empty state keeps its filled block, where it is
  that surface's single action.
- *Answered in pass 3:* **W3** (Decision 4 revised to one joined line; alternatives and their
  failure modes recorded), **W4** (declared sizes are matched against the host view's content box,
  not `appWidgetSizes`; both breakpoints now select), and **Samsung Music's extra 16dp** -- it is
  Nova's per-widget Padding setting, reproduced by toggling it on our own widget, and **not
  something an app can opt into**.
- *Answered by the audit:* the placeholder-disc fallback is an **open miss**, not a null
  `artworkUri` (W6), and the accent block did **not** survive COMPARE (decision 2, pass 1).

## COMPARE, pass 5 (2026-09-18, device, RELEASE build) -- TALL seen, and a shipped dead widget

The pass v1.1.0-1 shipped without. Run on a **release** build, which is what found W13: every
prior device pass was debug, and the defect below exists only under R8.

**First, a correction that invalidates older numbers.** The device is **560dpi -- 3.5px/dp, 411 x
882dp** -- not the "450dp x 965dp, 3.2px/dp" [[screen-refinement-prompt]] states. Every dp figure
in this section is at 3.5, and at 3.2 every measurement reads ~9.4% too large. The check that
settles it: at 3.5 the cover measures **86.00dp** (`StandardArtSize`), the block **40.00dp**
(`blockSize`) and the 4x1 content box **81.43dp** against pass 3's independently measured 81.14dp.
Three tokens landing exactly is not a coincidence; 3.2 misses all three.

### W13 -- CRITICAL, and it SHIPPED. Every widget button is dead in a minified build

Tapping skip-next did nothing. logcat:

```
E GlanceAppWidget: java.lang.NoSuchMethodException:
    com.jpishimwe.syncplayer.ui.widget.SkipNextCallback.<init> []
```

Glance instantiates an `ActionCallback` reflectively via `Class.getDeclaredConstructor()`. The keep
rule was

```
-keep class * extends androidx.glance.appwidget.action.ActionCallback
```

which keeps the **class name** and nothing else, so R8 stripped the implicit no-arg constructor.
Confirmed in `mapping.txt`: `PlayPauseCallback`, `SkipNextCallback` and `SkipPreviousCallback` each
had **zero `<init>` entries**, only `onAction`. The widget still renders, updates and samples its
ground perfectly -- nothing looks wrong until you press a button -- which is exactly why it got
through. **v1.1.0-1 shipped this.**

Fixed by adding the members clause, the same shape the `androidx.work.InputMerger` rule directly
above it already uses:

```
-keep class * extends androidx.glance.appwidget.action.ActionCallback {
    <init>();
}
```

Verified on device against a rebuilt release APK: skip-next advanced the track to exactly the title
the NEXT band named, play/pause toggled the session to PLAYING, skip-previous fired, and logcat is
clean. `mapping.txt` now carries `<init>` for all three.

**The durable fix is not in.** `checkFirestoreKeepRules` exists because S1/#127 was this same class
of bug -- a keep rule that looked right and silently wasn't. A sibling gate asserting these three
constructors survive R8 is the thing that stops a third one. Not built.

### TALL, seen on a screen for the first time

Measured: content box **395.4 x 178.0dp** (plan predicted 177.71), cover **170.0dp** =
`TallArtSize`, full height. **W11 is closed and confirmed closed** -- there is no void down the
middle. Title and artist take their own lines, NEXT inlines, transports spread. All as drawn.

**One divergence, fixed here.** The column used a single trailing `Spacer(defaultWeight())`, which
dumps every pixel of slack into one gap. Measured on device: **7.4dp / 13.4dp / 48.3dp**, so the
band read as a void with the transports pinned to the bottom edge. `MainTall.dc.html` lays the
column out with `space-between` over three children, which splits the slack evenly. Now two
weighted Spacers.

**Verified on device after the fix**: the two spacers measure **31.4dp each** in layout terms. The
ink gap below NEXT reads ~45dp rather than ~31dp because the transports Row is a 48dp target around
a 24dp glyph -- the drawing has that same padding, its `.btn` being 96px at 2x. Before: 13.4 / 48.3.

### STANDARD, measured against `Main.dc.html`

Everything structural holds: the joined headline (W3's fix), NEXT stacked, transports clustered
trailing. Two things the drawing gets wrong rather than the build:

- **The square cover.** `Main.dc.html` still calls squaring the 86dp art "a defect fix owed to
  whichever variant won". Pass 3 had already declined that trade -- a true square means guessing
  each host's padding -- and `NowPlayingWidgetStandard.kt` records the decline in a comment. The
  plan claims "the canvas carries all three corrections"; **it does not carry this one.**
- **The column is centred.** It reads top-weighted, but that is the 48dp targets padding the lower
  row, and the drawing does the same thing. Measured and discarded as a finding.

### The play block -- decided: BARE, on measurement

The objection the plan has carried since round 2, now quantified. Against the sampled ground the
40dp slab runs **13.5:1** and is **13x brighter than the album art beside it** -- the loudest
object on the home screen.

The important part is *why*, because the drawing's own remedy would not have worked:

| | contrast vs ground | lit area |
|---|---|---|
| (a) shipped, `#E5E2E1` | 13.5:1 | 1600dp2 |
| (b) warmed to the swatch, `#E2DCC7` | **12.7:1** | 1600dp2 |
| (c) bare glyph | 13.5:1 | ~24dp of stroke |

**The cause is lit AREA, not hue.** Warming moves contrast 6%.

And a divergence nobody had recorded: **the build never implemented the drawing's warmed block at
all.** `Main.dc.html` specifies `#F0DCCE`, "onSurface warmed by the swatch", but `widgetSkin()` sets
`title = onSurfaceDark` in *both* branches, so `blockColor = skin.title` is flat neutral. The block
that was judged loud was never the block that was drawn.

Decided bare in both breakpoints, `skin.title` against previous/next's `skin.secondary` so
play/pause keeps its primacy without a slab. **Verified on device**: lit area in the transport band
fell from **1600dp2 to 282dp2**, an 82% drop, and the three transports now read as a set. **This is the second time this objection has won** --
`widget_play_btn_bg.xml` already records COMPARE pass 1 overturning the accent version for the same
reason. Round 2 brought the block back in a quieter colour and the loudness came back with it.

**The empty state keeps its filled block** -- there it is the surface's single action, which is the
case the detail screens sanction and `MainEmpty.dc.html` argues on its own terms.

### A9 re-measurement -- DONE, and it passes

Owed twice over since the art grew, and now closed. Release build, widget at TALL, eight on-screen
skips from the mini player:

| | legacy jank | missed vsync | p99 |
|---|---|---|---|
| before A9 (2026-09-13) | ~33% | 80 | -- |
| after A9, widget-removed baseline | ~14% | ~25 | -- |
| **now, round-2's two decode sizes** | **15.42%** (70/454) | **23** | 150ms |

Round 2's second decode size (170dp) cost **nothing measurable**. This does not close #125: gfxinfo
counts frames the app drew, so it stays blind to the drought.

### The empty state -- STILL unverified, but no longer mysterious

`hasContent = title != null`, and **nothing available on a device nulls that title**:

- `PlayerRepositoryImpl.clearQueue()` removes only items *after* the current one, by design -- the
  confirm dialog says "The song playing now keeps going". So the queue sheet cannot empty it.
- A force-stop masks the widget (W9).
- Deleting `files/datastore/appWidget-53.preferences_pb` (possible via `run-as` on a debug build)
  does **not** make the launcher recompose -- it keeps serving its cached RemoteViews, and a resize
  did not dislodge it.

**Shortest path next time: remove widget 53 and re-add it.** A fresh widget id has no DataStore
state, so `hasContent` is false by construction and the empty state renders on the first
composition. That was blocked today by a separate small defect:

- **The provider declares no `android:label`** (nor does the receiver in the manifest), so the
  widget does not come up in Nova's widget-picker search. Worth fixing for its own sake: it is how
  a user finds the widget to place it.

### `006e4a4` under shuffle -- VERIFIED on device

The third thing v1.1.0-1 shipped unseen. Confirmed by the **count**, which is the half `006e4a4`
actually fixed (the title was already right, since it reads `nextMediaItemIndex`).

With shuffle ON, playing "Miss Atomic Bomb" (an **M** title, timeline index ~700 of ~1330), the
mini player read **UP NEXT 1083**. One skip moved the playhead to "Bad Blood" (a **B** title,
timeline index ~100) and it read **UP NEXT 1082**.

That is the whole proof. A play-order counter decrements by exactly one per skip wherever the
timeline index lands, which is what happened. The old
`queueSize - currentQueueIndex - 1` would instead have **jumped up to ~1230**, because the playhead
had moved backwards through the timeline. The skip also played exactly the title the NEXT band
named, from the widget, under shuffle.

### Observed, not chased

- **After an APK reinstall the queue came back wrong.** It had been 147 queued / NEXT "Crack a
  Bottle"; after the upgrade it was **958 queued / NEXT "PTT-20220126-WA0000"**, the whole library
  in title order. The *position* resumed correctly (W2 holds). Needs a clean force-stop repro
  before filing -- a reinstall is not a normal cold start.
- **W7 is still live**: the album-art content description is still the unformatted
  `"Album art for %1$s"`, visible in the view hierarchy.
- Artist strings carry a raw `;` delimiter ("Vald;Zeg P"). Metadata, not the widget.

### Still owed after this pass

- **The empty state**, at both breakpoints -- via the re-add route above.
- **A keep-rule CI gate for the Glance callbacks**, the sibling of `checkFirestoreKeepRules`.

Assets: `.design/widget/_compare5-standard-playing.png`, `_compare5-tall-playing-sampled.png`,
`_compare5-tall-playing-neutral.png` (the null-swatch fallback, a black-and-white cover) and
`_compare5-play-block-options.png` (the three block treatments on the real render). After the
fixes: `_compare5-after-standard-bare.png` and `_compare5-after-tall-bare.png`.

## COMPARE, pass 6 (2026-09-20, device, RELEASE build) -- the empty state, seen at last

The last unseen surface in the whole widget effort. **Accepted 2026-09-21; the widget COMPARE is
closed** and no longer gates the release.

### The empty state, via the re-add route

The route pass 5 worked out is the one that worked: **remove widget 53, re-add it.** A fresh widget
id has no DataStore state, so `hasContent` is false by construction and the empty state renders on
the first composition. Nothing else reaches it -- `clearQueue()` keeps the current item by design, a
force-stop masks the widget (W9), and deleting the `appWidget-53.preferences_pb` file leaves the
launcher serving cached RemoteViews.

Content matches `MainEmpty.dc.html`'s family layout: cover-placeholder square at the leading edge
running the full height, "Nothing playing" as the title, filled light Play block anchored trailing.
The **block is genuinely wired** -- a tap on it started real playback, so the empty state is a
working control and not a drawing.

**The caveat, recorded rather than smoothed over.** The capture is at **218.29dp wide**, not the
394dp STANDARD placement: automated resize-handle drags on this Nova home screen kept being
reinterpreted as page swipes or an Assistant overlay, three attempts, and the pass stopped rather
than keep retrying. So:

- **STANDARD (394x86dp) and TALL empty were still never seen**, only the 218dp box.
- The subtitle rendered **truncated, as "Resume ..."** against the full `widget_resume_hint`
  ("Resume where you left off"). At 218dp the host box is **below the declared 250dp minimum**, so
  this is as likely an artefact of the undersized placement as a real defect. It was accepted on
  that basis; if the string ever reads truncated at a legitimate width, it is a live defect.

The measurement confirms the 3.5px/dp scale independently: the box measured 764px = 218.29dp against
the host's own reported `appWidgetMinWidth` of 218.28572, to the pixel.

### W13 re-verified on a release build

The fix (`356af5b`) holds. Play/pause and skip-next both acted instantly, with the media
notification appearing and the track, art and NEXT band all changing. No `NoSuchMethodException` in
logcat at any point.

**One observation, not chased**: skip-previous ignored its **first** tap when fired ~2s after a
skip-next -- `MediaSessionService` position kept climbing, no seek. A retry minutes later, at
115897ms, worked correctly (BUFFERING, restart at 0). Not the W13 class of bug, since that one
throws; the likelier suspect is a race with W12's ~1.15s `updateAll` RemoteViews-replace window.

### The label fix, confirmed

`d691ec2` holds on a release build: searching Nova's widget picker for "Now Playing" now surfaces
**"Sync Player -- Now Playing"**. That is also how a user finds it to place it, which is why the
missing `android:label` blocked pass 5 from reaching the empty state at all.

### Still owed after this pass

- **STANDARD and TALL empty at a legitimate width**, if the truncated subtitle is ever to be ruled
  in or out. Not gating: the layout family is confirmed and the human accepted the state.
- Nothing else. The keep-rule CI gate this list previously owed **landed as `88d074d`**.

## Verification (the four gates + device)

```
.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

All four before any commit. Unit floor is **502** (497 after pass 3, 502 once `WidgetSkinTest`
landed with the sampled ground) and may not drop. Then, on device:

- COMPARE the built widget against `DirectionE.dc.html`, on the home screen, at the real placement.
- Both states: playing and nothing-playing.
- Resize to 4x2 and confirm TALL selects; resize back and confirm STANDARD does. **Done in pass 3
  -- and note that this is governed by the declared set in `NowPlayingWidget.kt`, measured against
  the host view's real content box, not by the `minResizeHeight` range in the provider XML.**
- Rotate, and confirm the narrowed `minResizeHeight` keeps landscape out of the old dead zone.
  **Still not performed: Nova keeps this home screen portrait (W10).**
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
