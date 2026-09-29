---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# List rows — step 2: content, geometry, interactions

> **Decided 2026-09-26..29, not yet spiked.** Step 1 (the shared `ListRow` frame, no visual
> change) is on `refactor/list-row` — see [[status]] §List rows. This plan records what step 2's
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
| Songs sorted by play count | `4×`, under a "Played" header; duration again under "Never played" |
| the artist's albums | year |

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
| Swipe left | **queue only**: remove, with an **Undo** snackbar (today it removes silently) |
| ⋮ | the menu below |
| Drag | from the handle only — queue and playlist detail, as today |
| Artwork tap, double-tap | nothing extra — same as the row / not used |

Swipe is kept off Songs, Favorites and History because they are pages of a horizontal pager; a
row swipe would fight the tab swipe. Playlist removal goes through select mode — a playlist is
curated, a stray swipe costs more there than in a queue.

### 6. The ⋮ menu

One list, one order, on every song row: **Play next · Add to queue · Add to playlist · Go to
album · Go to artist**, then the list's own removal (**Remove from queue**, **Remove from
playlist**).

- It drops what points where you already are (no Go to album in that album).
- **Play now is removed** — the row tap does it, and only the Songs tab offered it.
- **Go to album now precedes Go to artist.**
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
  Add to playlist, plus Remove in playlist detail and the queue. Labelled icons, thumb reach.
- While on: the checkbox replaces the ⋮ (and the drag handle); swipe, drag and the tab pager's
  swipe are disabled.
- Play and Play next keep the **list's** order, not the order rows were ticked.

## Open, to settle in the spike

1. **The queue sheet has no mini player to replace.** Its action bar sits at the sheet's foot;
   and Play / Add to queue mean little on songs already queued — likely Play next (move up),
   Add to playlist, Remove.
2. The unknown-artist placeholder almost certainly reaches the **Artists grid** as a tile too.
   Out of this step; file it.
3. The ground under the queue swipe comes from the sheet skin — step 3.

## Implementation sketch (to be reviewed before code, per the method rules)

- `ListRowDefaults`: one geometry (60/44/14); the library family goes.
- `SongNumerals` → a single figure chosen by the caller (a small sealed type: duration, plays,
  year), in a fixed-width right-aligned column; one mono style with no letter-spacing.
- `SongSubtitle`: rating out; the unknown-artist string; the context trimming the detail rows
  already do, made one rule.
- `SongMenu`: drop `onPlayNow`; reorder album before artist; add `onRemove` with a per-list label.
- Selection state hoisted to each screen's ViewModel (`Set<Long>`), with a shared
  `SelectionHeader` and `SelectionActionBar`; `HorizontalPager.userScrollEnabled` false while
  selecting; the mini player hidden where the bar shows.
- Queue swipe: an Undo snackbar driving a re-insert at the old index.

## Verification

Four gates, then **COMPARE on device** against the R1 and Interactions boards: row height, art
and ⋮ glyph size measured at 3.5 px/dp, the select bar against the mini player's footprint, and
day one (sorted by play count on a library with no plays).
