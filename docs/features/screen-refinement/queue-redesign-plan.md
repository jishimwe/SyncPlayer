---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Queue redesign -- Direction B, "opaque sectioned sheet"

> **Chosen, spiked, and merged to `main` 2026-08-31.** Built on `spike/queue-redesign-b` in a
> worktree, three commits (`16137a6` plan+canvas, `d0563e4` the rebuild, `e71b435` the COMPARE
> header fix), fast-forwarded onto `main`; branch and worktree removed. Four gates pass offline
> post-merge -- `assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`. **Unit
> 307 / 0 / 0** (+10 from `QueueSheetHelpersTest`). Component COMPARE run on a Galaxy S22 Ultra at
> a forced 1080x2400 / 420dpi viewport for all three states; full instrumented suite NOT
> device-run. See §"What actually shipped".
>
> Canvas: `.design/queue/` (`Main.dc.html` = current, `DirectionA`/`DirectionB`/`DirectionC` +
> their `*Empty` day-one artboards, `DirectionBHistory` for the expanded-history state,
> `canvas.json`, `cover.jpg`, and `_compare-*.png` device captures). Published canvas artifact:
> https://claude.ai/code/artifact/a6ee17c1-1028-437d-89bf-ca2a75359859 . Workflow is
> [[screen-refinement-prompt]] and it is not optional. This screen is the collapsed-and-expanded
> companion to [[now-playing-plan]] (Direction 2A, "cover as ground") and [[mini-player-plan]]
> (Direction DF1); it must read as the same surface as both.

## What this is

`QueueSheet` (`ui/components/QueueSheet.kt`) is the modal bottom sheet the Now Playing screen
opens for the playback queue. Captured on a Galaxy S22 Ultra at a forced 1080x2400 / 420dpi
viewport, three things are wrong with it beyond "it looks unfinished":

1. **It is translucent.** `containerColor = frostedGlassSurface.copy(alpha = 0.85f)` -- the entire
   Now Playing screen behind it (seek bar, title, rating cells, transport, up-next strip) reads
   straight through the list. This is the standing "the Queue sheet is not opaque" defect. It is
   the last frosted-glass surface in the app; the library restyle and 2A removed every other one.
2. **It is a flat list with no structure.** It opens at the now-playing item -- no played history
   above, no "up next" label, no count of what is ahead, no remaining time.
3. **Two smaller bugs surfaced in the capture:** the header reads "Queue (**1 songs**)" when one
   item remains (a format string where a plurals resource belongs), and the lone row after a
   *Clear queue* showed a `0:00` duration.

Direction B keeps the `ModalBottomSheet` container and rebuilds everything inside it: an **opaque,
hard-edged, cover-sampled panel** carrying three labelled bands -- `HISTORY`, the now-playing row,
`UP NEXT` -- with a real header and the shared `SongItem` rows.

**Why B over A and C.** A ("inline continuation", no modal -- the queue is the Now Playing scroll
continuing past the transport) is the most radical: it deletes the second surface and the
drag-sheet-versus-scroll-list gesture tension entirely, but it makes Now Playing arbitrarily tall
and puts reorder on a screen that also skips on a horizontal swipe. C ("full-screen route" -- the
queue becomes a nav destination like Album / Artist / Playlist detail) gives the most room and one
code path for every entry point, but it is a full navigation for what is usually a two-second
glance, and it touches `NavGraph` and every call site. B is the smallest change that fixes all
three problems and sits inside 2A's colour world; A and C stay on the canvas as roads not taken.

## Decisions taken at the DECIDE gate (2026-08-31)

1. **Direction B.** Above.
2. **The now-playing row's title is accent-free** -- `onSurface`, not the semantic accent the
   shared `SongItem` paints it. [[screen-refinement-prompt]] Standing Decisions *sanctions* accent
   on "the playing row's title", so this is a deliberate scoped override, taken to match
   [[now-playing-plan]] (accent appears nowhere on the player) and [[mini-player-plan]] (which
   pulled accent off the DF1 progress seam for the same reason). Playing state stays coded four
   ways on the row -- weight (bold), the equaliser glyph over the artwork, the swatch seek-rule
   under the row, and the word "now playing" in the subtitle -- so it survives greyscale without
   the colour. This needs a new `SongItem` parameter (see below); it must not change how the
   library's own playing row looks.
3. **The `HISTORY` band is included, collapsed to a count by default.** `> N PLAYED` above the
   now-playing row, tap to expand into dimmed rows (`DirectionBHistory` artboard). Free to build:
   `syncQueueState()` already puts every controller media item in `uiState.queue`, so history is
   `queue.subList(0, currentQueueIndex)` -- no model or repository change.
4. **Swipe-to-remove and drag-to-reorder are kept** on the up-next rows exactly as they work now
   (end-to-start swipe with the red trash background and 80dp threshold; the 6-dot
   `DragIndicator` handle). History rows have neither -- they are a scrub-back affordance only.

## The anatomy (populated, history collapsed -- `DirectionB` artboard)

Within the `ModalBottomSheet`, `skipPartiallyExpanded = true` kept:

- **Container:** `containerColor` = the cover-sampled panel (`rememberNowPlayingSkin(...).panel`,
  a per-channel multiply of the cover's Palette swatch -- `#241B14` for the orange reference
  cover) when there is a cover, `surfaceContainerLow` (`#1C1B1B`) on day one. `shape =
  RectangleShape`. Fully opaque -- no `alpha`, no `frostedGlassSurface`.
- **Grabber:** the Material drag-handle pill is replaced with a hard `32 x 3dp` block in
  `outline`/`skin.muted`, centred, `dragHandle = { ... }`.
- **Header**, on the 16dp spine:
  - line 1: `QUEUE` in `NowPlayingMetaLabel` (the uppercase tracked mono style 2A and DF1 use),
    ~13sp; trailing, `CLEAR` as a text button in the same style at `skin.dim`, then a `⌄`
    collapse glyph.
  - line 2: `N UP NEXT · M MIN` in `NowPlayingMetaLabel` at `skin.muted` -- the count of items
    after the current one, and the summed remaining `duration` of those items (fixes the old
    "Queue (N songs)" header and Gap 3). Uses a plurals resource, so "1 UP NEXT" is correct.
- **`HISTORY` band:** one row, `> N PLAYED` (`NowPlayingMetaLabel`, `skin.dim`, a chevron that
  points right when collapsed and down when expanded). Tap toggles. Expanded (`DirectionBHistory`):
  dimmed compact rows (28dp art, `bodySmall`, no numerals column beyond the duration, no drag
  handle, no swipe), oldest-to-newest, capped with a `… K earlier` line, then a 1px hairline
  before the now-playing row. Tapping a history row seeks to it.
- **The now-playing row:** the shared `SongItem`, full-bleed, on `skin.cell` (`#31251B`), with the
  equaliser glyph over the artwork (already `SongItem`'s behaviour when `isPlaying`). Its title is
  `onSurface` per decision 2. Directly under it, a **3dp seek-rule**: unfilled track
  `onSurface.copy(alpha = 0.16f)`, filled left-to-right from the cover's Palette swatch, the fill
  fraction = `currentPosition / duration`. This is the same playhead device as 2A's seam and
  DF1's inter-band seam; it is non-interactive here (the full seek bar is one screen up).
- **`UP NEXT` band:** `UP NEXT` label (`NowPlayingMetaLabel`, `skin.muted`) on the spine, then the
  reorderable `SongItem` list (`variant = Reorderable`) exactly as today -- swipe end-to-start to
  remove, 6-dot handle to reorder.

## The empty / degraded states

- **Nothing up next but something playing** (`DirectionBEmpty` -- the real day-one, matches the
  post-*Clear queue* capture): header `QUEUE` / `NOTHING UP NEXT`, no `HISTORY` band (nothing
  played yet), the now-playing row with its seek-rule, then -- in the panel, not a see-through
  void -- a left-aligned list glyph, `NOTHING QUEUED` (`NowPlayingMetaLabel`), and "songs you play
  next show up here" in `skin.dim`. Prefer sizing the sheet to its content here rather than
  holding full height open; if `ModalBottomSheet` fights that, a full-height opaque panel with the
  hint pinned under the now-playing row is acceptable -- decide at COMPARE.
- **Genuinely empty** (`queue.isEmpty()`, no current item -- rare, e.g. before first playback):
  the `NOTHING QUEUED` block centred on the bare `skin.panel`. No rows, no header counts.
- **No cover:** `rememberNowPlayingSkin(null)` already returns the neutral theme-surface skin
  (`surfaceContainerLow` panel, `surfaceContainerHigh` seam track, `onSurface` fill). The
  now-playing row's artwork falls back to `Icons.Default.Album` -- `SongItem` already does this.

## What changes in code

- **`QueueSheet.kt`** -- `QueueSheetContent` is restructured from one flat `LazyColumn` into
  header + `HISTORY` band + pinned now-playing row + `UP NEXT` `LazyColumn`. Partition
  `queue` at `currentIndex` into `history` / `current` / `upNext`. New local state for the
  history expand/collapse (`rememberSaveable`). The `LaunchedEffect` auto-scroll target changes
  from `currentIndex` to the top of the up-next list (the now-playing row is pinned, so up-next
  should start at the top). Keep the swipe-to-dismiss and reorder wiring on the up-next rows
  unchanged. `QueueSheet` (the wrapper) drops the `frostedGlassSurface` `containerColor` for the
  skin panel, sets `RectangleShape` and the hard grabber.
- **Cover swatch / skin** -- `QueueSheet` takes the current song's `albumArtUri` (or a
  ready-derived `NowPlayingSkin`) so it can call `rememberCoverSwatch` / `rememberNowPlayingSkin`
  from `ui/player/NowPlayingSkin.kt`. Both are already `public`; `QueueSheet` is in
  `ui.components` and will need the `ui.player` import, as `MiniPlayer` already does. **This is
  not the forcing case for the standing extraction question** (the mini-player plan settled that
  `rememberCoverSwatch` reuses cleanly by import) -- but note in the design doc whether a third
  importer changes that read.
- **`SongItem.kt`** -- a new parameter to suppress the accent on the playing-row title
  (e.g. `playingTitleUsesAccent: Boolean = true`), defaulted so the library's seven other call
  sites are untouched; `QueueSheet` passes `false`. The equaliser glyph, bold weight and
  "now playing" subtitle segment are unchanged.
- **A new seek-rule composable** (or reuse of `SeekBar`'s track/progress drawing at 3dp, no thumb,
  non-interactive) under the now-playing row. Prefer a small private drawable in `QueueSheet.kt`
  over widening `SeekBar`'s API.
- **`NowPlayingScreenContent.kt`** -- pass the skin / art URI through to `QueueSheet`. The
  `showQueue` state, the three call sites that set it, and the mini-player's separate
  `showMiniQueue` path in `NavGraph.kt` are all unchanged -- B keeps the single shared
  `QueueSheet` composable, so every entry point gets the redesign for free.
- **Strings** -- `queue_up_next_count` (plural), `queue_remaining_minutes`, `queue_history_count`
  (plural), `queue_nothing_queued`, `queue_nothing_queued_hint`, `cd_expand_history` /
  `cd_collapse_history`. Uppercase **in the resource**, not via a text transform (matches 2A/DF1).
  Retire `queue_title` / `queue_title_count` if nothing else uses them.
- **Previews** -- `QueueSheetContent` previews for: populated + history collapsed, history
  expanded, nothing-up-next, genuinely empty, no-cover (neutral skin).
- **Tests** -- `QueueSheetContentTest` (instrumented) gains cases: header count + remaining-time
  string, history collapsed/expanded toggle, now-playing row pinned above the up-next list,
  up-next partition correctness, swipe-to-remove still fires `onRemove`, reorder still fires
  `onReorder`, empty and nothing-up-next states. The row colour and the seek-rule never reach the
  semantics tree (the restyle blind spot the library documented), so those are dimensional /
  behavioural assertions or nothing. Unit floor per [[screen-refinement-prompt]] is 255 (current
  297); instrumented floor 138 (source count).

## Deliberate divergences / risks to weigh at COMPARE

1. **The accent override on the now-playing row.** [[screen-refinement-prompt]] Standing Decisions
   sanctions accent there; this plan overrides it to match 2A/DF1. Recorded so it is deliberate;
   the design doc must restate it. If, on device, the row does not read as "playing" without the
   pink, the fallback is to restore the accent title here only -- the other three codings stay
   regardless.
2. **The `HISTORY` band adds a second collapsible region to a sheet that is itself dragged to
   dismiss.** Watch on device for a gesture collision between "expand history" and "drag the sheet
   down". The now-playing plan hit exactly this class of problem with its nested scroll.
3. **Sizing the sheet to content for the empty state.** `ModalBottomSheet` with
   `skipPartiallyExpanded` wants full height. If forcing content height is fragile, fall back to
   the full-height opaque panel (risk noted above) rather than fighting the component.
4. **`N MIN` remaining time.** Summing `duration` over the up-next slice is cheap, but a queue
   with an unknown-duration track (the `0:00` bug in the capture) will under-count. Show `~M MIN`
   or omit the total when any up-next duration is 0, rather than printing a wrong number.
5. **Reference cover is the orange "strange clouds" art** (shared with the now-playing and
   mini-player canvases for a clean COMPARE), not the BORN PINK cover the capture happened to be
   on. The device COMPARE should force a known cover or accept the colour difference.

## What actually shipped

The structure landed as drawn -- opaque cover-sampled panel, `RectangleShape`, the hard
32x3dp grabber, the `QUEUE` / `N UP NEXT - M MIN` header with `CLEAR` as a text action and the
collapse chevron, the `HISTORY` band collapsing to `N PLAYED` and expanding into a bounded
scroll of dim compact rows, the pinned now-playing row on `skin.cell` with its accent-free
title and the swatch seek-rule under it, and the reorderable `UP NEXT` list with swipe-to-remove
and the 6-dot handle unchanged. Both entry points (Now Playing, mini-player `showMiniQueue`)
get it through the one shared composable. Device COMPARE captures in `.design/queue/`
(`_compare-populated.png`, `_compare-history.png`, `_compare-empty.png`).

Departures from this plan, found by looking at the build:

1. **`QueueSheet.kt` was split three ways.** The single-file rewrite ran past the 300-line limit,
   so it is now `QueueSheet.kt` (wrapper + `QueueSheetContent` + `QueueHeader` + grabber),
   `QueueSheetSections.kt` (`QueueHistorySection` / `QueueHistoryRow` / `NowPlayingSeekRule` /
   `QueueUpNextList` / `NothingQueued`) and `QueueSheetHelpers.kt` (the three pure helpers).
2. **The header time segment is dropped when it rounds to zero minutes**, not shown as `~0 MIN`
   (`e71b435`). Risk 4 anticipated an under-count from unknown durations; the real case on the
   device was a queue of sideloaded tracks that ALL report `0`, so the whole segment was noise.
   `queueMinutes <= 0` -> the header is just the count; `- M MIN` / `- ~M MIN` still shows for any
   queue with real lengths. Per-row `0:00` on those same tracks is the standing
   `MediaStoreScanner.kt:100` data bug, left alone.
3. **No `QueueSheetContentTest` (instrumented) was added.** There was no prior test for this
   component and the instrumented floor is a source count with headroom; the sheet's colour and
   geometry never reach the semantics tree anyway (the documented restyle blind spot). The pure
   helpers got `QueueSheetHelpersTest`, 10 unit cases. An instrumented test for the history
   toggle and the up-next partition is still worth adding -- see §Outstanding.
4. **The auto-scroll `LaunchedEffect` was deleted, not retargeted.** With the now-playing row
   pinned outside the `LazyColumn`, the up-next list already starts at its own top (the next
   track), so there was nothing to scroll to.
5. **Risk 1 (accent) and risk 2 (gesture collision) did not bite.** The now-playing row reads as
   playing without the pink -- the eq glyph, the bold weight, the `skin.cell` ground, the seek-rule
   and "now playing" carry it. Expanding history inside its `heightIn(max = 232.dp)` +
   `verticalScroll` did not fight the sheet drag on the test device.
6. **Risk 3 (sheet height) is unresolved; the fallback shipped.** `ModalBottomSheet` holds full
   height, so a short queue shows opaque `skin.panel` dead space below the `NOTHING QUEUED` block.
   Opaque, not see-through -- acceptable, but sizing to content is still the nicer answer.

## Outstanding

- **Full instrumented suite device-run** (`connectedDebugAndroidTest`) on `main` post-merge --
  only a component COMPARE was run. Same gate the Now Playing 2A and mini-player DF1 landings
  left open.
- **`QueueSheetContentTest`** (instrumented): history collapse/expand toggle, up-next partition
  offset correctness, now-playing row pinned above the list, empty / nothing-up-next states.
- **Day-one neutral skin** (`rememberNowPlayingSkin(null)`) verified only via `@Preview`, not on a
  device with a genuinely art-less library.
- **Sheet-height-to-content** for the empty / near-empty state (departure 6).
- **The now-playing row's trailing time** sits ~one drag-handle width right of the up-next rows'
  times, because only the up-next rows reserve the handle slot. Cosmetic.
- **Light theme** undesigned here as everywhere in this effort.
- **CLAUDE.md** Current Status and test counts updated for this landing in the same docs commit.

## Verification (the four gates + device)

Per [[screen-refinement-prompt]] §Environment, all four must pass before any commit:

```
.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Then on the Galaxy S22 Ultra, forced to a phone viewport
(`wm size 1080x2400` + `wm density 420`, reset after): screenshot the spike in **populated /
history collapsed**, **history expanded**, and **nothing up next** (play an artist, open the
queue; expand history; *Clear queue*). Put each beside `DirectionB` / `DirectionBHistory` /
`DirectionBEmpty`. Watch the device traps -- it locks (black screenshots under FLAG_SECURE), a
paired Bose headset auto-pauses over AVRCP (`svc bluetooth disable` first), and the screen-off
timeout kills the instrumented suite mid-run (`svc power stayon true`, raise `screen_off_timeout`,
restore after).

## Spike hygiene

- Own git worktree, branch `spike/queue-redesign-b`. Serialise the one device.
- Never `git commit -a` / `git add -A` -- the working tree carries unrelated dirty files
  (`.idea/*`, `.obsidian/*`, `settings.gradle.kts`, `gradle/gradle-daemon-jvm.properties`,
  `docs/features/android-auto/*`, a staged deletion of `Untitled.base`). Commit with explicit
  pathspecs only.
- `.design/queue/` is untracked and wants its own docs commit on `main`, separate from code
  commits. This plan doc commits to `main` directly.
- Message style per [[screen-refinement-prompt]] §Git: conventional-commit subject, prose WHY
  wrapped ~72 chars, ASCII `--`, state build/lint/test results, `Co-Authored-By` +
  `Claude-Session` trailers.
- Land the worktree (fast-forward onto `main`) if it holds up against the artboards; delete it if
  it does not. Discarding is a normal outcome.
