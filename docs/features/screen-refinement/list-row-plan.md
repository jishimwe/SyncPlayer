---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# List rows — step 2: content, geometry, interactions

> **Decided 2026-09-26..29; open questions and the sketch review settled 2026-10-02..03.
> Spiked and merged 2026-10-11** (`6612a05`..`aacd474` on `refactor/list-row`). COMPARE ran on
> the S22 Ultra, with gaps — see §Spike and COMPARE results. Step 1 (the shared `ListRow` frame, no visual change) is on `refactor/list-row` — see [[status]] §List rows. This plan records what step 2's
> canvas decided. The canvas is the private design artifact **"List Rows"**
> (`https://claude.ai/artifact/LtRhd3ehJY5m1pKRAXKPkD`); its last three rows ("Fixed content, one
> wildcard", "The row: one content, three geometries", "Interactions") are the decided state.
> Everything earlier on it is the route there. Local device captures sit in `.design/list-rows/`.

## Scope

Every song row and the rows that share its frame: `SongItem` (Songs, Favorites, History songs,
playlist detail, the queue), `AlbumTrackRow`, `ArtistCatalogRow`, `PlaylistItem`, the queue's
`QueueHistoryRow`. The picker sheets stay step 4 and the queue's skin colours step 3; both
inherit what is decided here.

## Decisions

Content was decided before layout, against the library measured 2026-09-24 (1,330 songs, 2 rated,
59% never played, max 4 plays, 1,089 sharing one date added, 20 `<unknown>` artists).

### 1. Four zones

| Lead | Identity | Figure | Action |
|---|---|---|---|
| cover · track number (album detail) · playlist glyph | title / artist · album | **one** mono figure, centred | ⋮ · checkbox · drag handle |

- **Identity** is the only zone that ellipsises. The subtitle drops what the screen already says:
  no album inside album detail (the artist only where it differs from the album artist), no
  artist inside artist detail.
- **The rating leaves the row** (board "Songs 1", option C). With two rated songs it was an
  exception that looked like a defect.

### 2. One figure, picked by the context

| Context | Figure |
|---|---|
| default — every list not named below | duration |
| any song list sorted by play count (Songs, Favorites) | `4×`, under a "Played" header; duration again under "Never played" |
| the artist's albums | year — the latest `Song.year` among the album's songs (`Album` carries none); blank when 0, and the whole list falls back to total duration when no album has one |

- **Collapse is per list or section, never per row.** A list whose rows switch between one and
  two figures reads as broken; that was the imbalance two-figure layouts could not escape.
- **No clock times on rows.** `21:40` in a slot that holds `m:ss` everywhere else reads as a
  21-minute song. History's day headers carry *when*; the queue's time remaining belongs in its
  header, once.
- Dropped along the way: play counts in collection views (sparse and scattered — they would
  flip rows between shapes), rating as Favorites' figure (two rated songs), queue start times
  (a DJ's question). Duration was checked for, and not missed, where the figure replaces it.

### 3. Geometry: R1, 60 / 44 / 14 everywhere

The detail screens' geometry, now also the library's. The 44dp lead holds a two-digit track
number and a cover in the same column; at 36dp covers turn into swatches. R3 (52/36/12) would
have bought ~1.5 rows per screen. The ⋮ glyph draws at 24dp (library rows measure ~16dp today —
**measure on device to confirm the fix**, it was read from source).

### 4. Row states

- **Playing** — the four-way coding the standing decisions require: accent + bold title,
  equaliser over the art (over the track number in album detail), "now playing" in the subtitle.
  The queue keeps its sanctioned `playingTitleUsesAccent = false`.
- **The album track row** (decided 2026-10-03, sketch review). Today it has no subtitle, an
  accent numeral and an α0.35 `surfaceVariant` ground while playing. It becomes: **one line**
  (title on the numeral's baseline, as Direction I drew it) **unless it has something to say** —
  a track artist that differs from the album artist, or "now playing" — then title over
  subtitle. The equaliser **replaces the numeral** while playing. The playing ground **goes**:
  a ground only ever means *selected*.
- **Unknown artist** — "*Unknown artist*" in italic, `DIM` grey (board "Songs 4", option B). A
  string resource, not MediaStore's `<unknown>`.
- **No artwork** — the note glyph on a flat ground square.
- **Selected** — a faint lighter ground and a filled checkbox in `onSurface`, **not accent**:
  accent marks one thing in a set (the playing row), and a selection is many.

### 5. Interactions

| Gesture | Does |
|---|---|
| Tap | play the list from this song; queue: jump to it; select mode or picker: toggle |
| Long-press | enter select mode with this row ticked |
| Swipe left | **queue only**: remove, with an **Undo** snackbar (already so since #68, `60eb93e`) |
| ⋮ | the menu below |
| Drag | from the handle only — queue and playlist detail, as today |
| Artwork tap, double-tap | nothing extra — same as the row / not used |

Swipe is kept off Songs, Favorites and History because they are pages of a horizontal pager; a
row swipe would fight the tab swipe. Playlist removal goes through select mode — a playlist is
curated, a stray swipe costs more there than in a queue.

### 6. The ⋮ menu

One list, one order, on every song row: **Play next · Add to queue · Add to playlist · Go to
album · Go to artist · Details**, then the list's own removal (**Remove from queue**, **Remove from
playlist**).

- It drops what points where you already are (no Go to album in that album).
- **Play now is removed** — the row tap does it, and only the Songs tab offered it.
- **Go to album now precedes Go to artist.**
- **Details** (added 2026-12-24, #215) opens the song's panel, where its rating is set; see
  [[song-details-design]].
- Playlist and queue rows **gain a menu** (today they have none). In the queue, Play next means
  *move it to next*.
- This closes a gap: `onRemoveSong` in `PlaylistDetailScreen` is wired but nothing calls it —
  removing one song from a playlist is impossible today except by un-ticking it in the picker.

### 7. Select mode

- **Enter** by long-press; **leave** by back, the ×, or un-ticking the last row.
- **Song rows only** — the Songs, Favorites, History-songs, album, artist-songs, playlist and
  queue lists.
- **Top**: `× · N selected · Select all` replaces the screen's chrome. "N selected" is a
  plurals resource.
- **Bottom**: an action bar in the **mini player's place** — Play · Play next · Add to queue ·
  Add to playlist · Rate, plus Remove in playlist detail and the queue. Labelled icons, thumb
  reach.
- **Rate** (added 2026-12-24, #215) gives every ticked song the stars picked, with an Undo
  message. The queue has it too, beside the verbs of section 8. Where the bar is too narrow, the
  least used verbs move behind **More**: Add to queue first, then Play next, Add to playlist,
  Remove.
- While on: the checkbox replaces the ⋮ (and the drag handle); swipe, drag and the tab pager's
  swipe are disabled.
- Play and Play next keep the **list's** order, not the order rows were ticked.

### 8. The queue's select mode (decided 2026-10-03)

- The action bar is **pinned to the sheet's foot** — the sheet has no mini player to replace.
  The Undo snackbar already anchors there; it draws above the bar.
- **Three actions: Play next · Add to playlist · Remove.** Play and Add to queue are dropped —
  they mean nothing on songs already queued. Play next here **moves the selection up as a block**
  to follow the current track, in the queue's order (a composition of `reorderQueue` moves, or
  one new repository operation — the spike picks).
- Selection keys on the **queue-item id** (`String`), not the song id: the queue can hold the
  same song twice, and a `Set<Long>` would tick both copies.
- **The played-history rows are selectable too.** They are queue items before the current
  index, so the same three verbs hold: Play next moves them back after the current track (a
  re-queue by reorder, not a copy), Remove drops them from the queue. They gain the checkbox in
  select mode but still no swipe or drag outside it.
- **Select all ticks every queue item** — the folded "N more earlier" history, the current
  track and up next — so "N selected" can exceed the visible ticks.
- **Removing the current track skips.** When the selection holds it, Remove lets playback move
  to the next surviving item, or stop if none is left — the `MediaController`'s own behaviour,
  so no special case. Play next leaves the current track where it is and moves the rest of the
  selection after it.

## Open, to settle in the spike

1. ~~The queue sheet has no mini player to replace~~ — decided, §8.
2. ~~The unknown-artist placeholder reaches the Artists grid~~ — confirmed: nothing maps
   `<unknown>` anywhere, so the grid shows it raw. Already part of #93's description; the
   display follow-up (Artists and album tiles reuse this step's helper) is a comment there
   (2026-10-03), not a new issue. Out of this step.
3. The ground under the queue swipe comes from the sheet skin — step 3.

## Implementation sketch (reviewed 2026-10-03)

Reviewed against the code on `refactor/list-row` (step 1, `904324b`). Where the review changed
the sketch, the reason is given.

- **`ListRowDefaults`**: one geometry (60/44/14, no vertical padding); the library family goes.
  The ⋮ glyph's 24dp follows from the padding: the 48dp target was being measured into
  64 − 2×12 = 40dp, which is where the ~16dp glyph came from.
- **The figure**: `SongNumerals` → one figure chosen by the caller, a small sealed type
  (duration, plays, year), in a fixed-width right-aligned column; one mono style
  (`MonoTabularNumerals`) with no letter-spacing. `AlbumTrackRow`'s private `TrackDuration` and
  `ArtistCatalogRow`'s `trailingFigure` move onto it.
  - *Year* is derived, not read: `Album` has no year. Artist detail already filters each album's
    songs (`ArtistCatalogList`), so it takes the latest non-zero `Song.year` there (§2).
  - *Plays* needs a **new header kind**: the Songs tab builds letter runs only, and returns none
    for numeric sorts. "Played" / "Never played" become two runs of the same sticky header.
    Favorites gets the same sections, since it also sorts by play count (§2).
- **`SongSubtitle`**: rating out; the unknown-artist string; the context trimming the detail
  rows already do, made one rule. `AlbumTrackRow` gains the conditional subtitle line and the
  equaliser-over-numeral, and loses its playing ground (§4).
- **`SongMenu`**: drop `onPlayNow`; album before artist; add `onRemove` with a per-list label.
  The queue builds its menu **per row**, capturing the queue-item id, because `dispatch` hands
  back a `Song` and two queue rows can hold the same one; there Play next calls the move, not
  `playNext(song)`.
- **Selection state** lives in the ViewModel that owns the list: `Set<Long>` of song ids, the
  queue's a `Set<String>` of queue-item ids (§8). The Songs, Favorites and History tabs share
  **one** selection in `LibraryViewModel` — the pager is locked while selecting, so only one tab
  can hold a selection — cleared on leaving select mode.
- **Header**: a shared `SelectionHeader` (`× · N selected · Select all`). On Home it replaces
  **everything above the list** — title, tab row and filter field — not just the title bar: the
  pager is locked, and a tab tap would switch away from a live selection (decided 2026-10-03).
  `HorizontalPager.userScrollEnabled` is false while selecting.
- **Bottom bar**: a shared `SelectionActionBar`, drawn **by the screen** and wired to its own
  ViewModel. The mini player is not the screen's to hide — it lives at the navigation level, in
  `PlayerSheetPanel` — so the screen reports **one boolean** up ("selecting", a
  CompositionLocal setter provided by `NavGraph`), and `PlayerSheetPanel` hides the mini player
  and drops its bottom inset while it is true (decided 2026-10-03). Only the flag crosses the
  boundary; the actions never do. The queue sheet pins its own bar at its foot (§8) and needs
  no flag.
- **Queue Play next on a selection**: moves the block after the current track in queue order —
  a series of `reorderQueue` calls or one new `PlayerRepository` operation. One operation is
  preferred if the series would restart the `MediaController` masking window per move (see
  memory, ~300ms each); the spike measures and picks.
- **Queue swipe**: **no work** — the Undo snackbar and the re-insert at the old index have
  existed since #68 (`removalSignal` / `onUndoRemoval` in `QueueSheet.kt`, `insertIntoQueue`).
  The canvas assumed a silent remove; corrected 2026-10-02.

## Verification

Four gates, then **COMPARE on device** against the R1 and Interactions boards: row height, art
and ⋮ glyph size measured at 3.5 px/dp, the select bar against the mini player's footprint, and
day one (sorted by play count on a library with no plays).

## Spike and COMPARE results (2026-10-11)

Built as four commits, `6612a05`..`aacd474`, fast-forwarded onto `refactor/list-row`: geometry
and figure and menu; Played / Never played sections; select mode on Songs, Favorites and History;
select mode on album, artist, playlist and the queue. Four gates green, **646 unit**
(`PlayCountSectionsTest` +6, `SelectionStateTest` +7, `QueueMovePlanTest` +7, `SongMenuTest` +1);
`SongItemTest` was rewritten and **compiles but has not been device-run**.

**Measured on the S22 Ultra at 3.5 px/dp** (`wm density` 560, UI dump and pixel scan):

| Check | Plan | Measured |
|---|---|---|
| Row height | 60dp | 60.0dp, every Songs row |
| Art | 44dp | 154px = 44.0dp |
| Art-to-title gap | 14dp | title at 259px = 16dp margin + 44dp + 14dp |
| Figure column | 44dp, right-aligned | 44.0dp |
| ⋮ glyph | 24dp (was ~16dp) | ink 16dp tall, 4dp dot — a 24dp MoreVert path; target 48dp |
| Select bar vs mini player | the mini player's place | bar 56dp (about 71dp with inset) inside the mini player's about 95dp |
| Day one, play-count sort | one "Never played" header, no empty "Played" | confirmed on the tablet (SM-X930) |

Also seen on the phone: long subtitles truncate against the fixed figure column without touching
it; playlist detail rows show duration, ⋮ and drag handle; the row menu reads Play next, Add to
queue, Add to playlist, Go to album, Go to artist, Remove from playlist; select mode shows
"N selected" with Select all, a checkbox per row, and the five-verb bar, with the mini player
stepping aside. On the tablet: select mode on Songs, album detail and the queue sheet, Songs Play
next, and queue Play next moving a block after the current track.

**Not verified — carry forward**

- The **R1 and Interactions boards were not available as files** (`.design/list-rows/` holds PNG
  captures only), so this was a measurement against the plan, not an overlay on the boards.
- **Never run on a device**: Remove and "Remove from playlist" (it edits real, synced playlists);
  the `4×` figure with real play counts (unit-tested only); the artist-detail year figure; the
  History tab in select mode; queue Remove and Add to playlist; the unknown-artist italic.
- **Home select-mode header**: the filter strip hides on entry, and the NavHost's top inset is
  held until the overlay's fade ends, so the first letter header and row sit slightly below the
  header bar. Visible, small, not judged.

**Deviations from the sketch**

- Selection state is a **saveable Compose holder** (`SelectionState<K>`, `rememberSelectionState`),
  not a ViewModel field: a selection is transient and only has to survive rotation. The Songs,
  Favorites and History tabs share one instance in `HomeScreenPager`.
- Multi-song **Play next** on the library lists chains `playNext(song)` in reverse, in one
  coroutine; no repository method was added, so a 300-song selection makes 300 sequential calls.
- Queue **Play next** is the pure `planMoveAfterCurrent`, applied as sequential `reorderQueue`
  calls; the `MediaController` masking window (~300ms) was not measured per move.
- Queue **Remove** has no per-item Undo (the swipe keeps its own). The queue row menu carries
  Play next, Add to playlist and Remove only — no Add to queue, Go to album or Go to artist.
- The queue's header, bar and checkbox draw from the skin where the skin has a colour; the
  checkbox and the ticked ground still use theme colours — step 3 owns that.

**Left for the merge pass**: `PlaylistDetailScreen.kt` grew from 279 to 325 lines, past the
300-line cap, and `QueueSheet.kt` (427) and `QueueSheetSections.kt` (353) were already over and
grew. No split was made.

## Merge pass (2026-10-14)

Three things landed on `refactor/list-row` after the spike: `e69fdbf` splits `QueueSheet`,
`QueueSheetSections` and `PlaylistDetailScreen` under the 300-line cap; `77bf3ba` fixes **Back in
the queue's select mode** (the `BackHandler` sat outside `ModalBottomSheet`, which is its own
dialog window with its own back dispatcher, so it never fired — it predates the split; new
instrumented `QueueSheetSelectionBackTest`, compile-only so far); `37f9955` sets the select bar to
the board's **72dp** buttons (was 56dp). `origin/main` is merged in. Four gates green, 646 unit.

**Device-verified on the S22 Ultra** (the "never run" list above, now closed): Songs rows against
the **board specs read from the List Rows artifact** (`RowR1`, `SelectSongs` — the boards *are*
available as files; only `.design/list-rows/` is PNGs), unknown-artist italic, the `5×`/`4×`
figures under Plays sort, artist-detail year, select mode and Back on Songs, History, playlist
detail and the queue sheet, and the write paths (Remove from playlist, select-mode Remove, queue
Add to playlist, queue Remove with Undo) on a throwaway playlist, since deleted.

**Merged 2026-11-14** (`219dca6`). The instrumented suite then ran on the phone against merged
`main` (data backed up and restored around it): 307/308. The failure was the test, not the row —
`SongItemTest` wrote `song_separator` with plain spaces, but it is NBSP·NBSP so aapt2 cannot trim
it; `withAlbumSuppressed_rendersArtistAlone`'s `assertDoesNotExist` passed vacuously for the same
reason. Both now read the resource (`972d979`, 11/11), and `QueueSheetSelectionBackTest` passed.

**Still open:** Back
in select mode on Faves, album and artist rests on shared code (`HomeScreenPager`,
`SongSelectionScaffold`), not a direct drive. The Home header inset is small and unjudged.
Filed **#171**: the song picker's Confirm is off-screen at half height.

