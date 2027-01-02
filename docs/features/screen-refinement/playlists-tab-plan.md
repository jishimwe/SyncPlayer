---
type: plan
feature: screen-refinement
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/screen-refinement
---

# Playlists tab - Plan

Issue [#320](https://github.com/jishimwe/SyncPlayer/issues/320). The workflow is
[[screen-refinement-prompt]]. Checked against `main` at `fd6a9b2`.

## Context

The maintainer opens this tab to **replay the same few playlists**. Today it is a plain A to Z list, and it has
real faults:

- Delete removes a playlist at once, with no question and no undo.
- A playlist played from its own page is not marked as playing, because `PlaylistDetailScreen` sends
  `PlaySongs`, which clears `currentPlaylistId`.
- Play on an empty playlist does nothing.
- An import that matches no songs says "Import complete", although no playlist is made. An import whose name is
  taken is saved as "Name (2)" but reported as "Name".
- Covers have holes when a playlist has fewer than four.
- Names sort by letter case, so "abba" comes after "Workout".
- The playing row has no words, which the standing rule asks for and `SongItem` has.

Direction E, "one list, recent first", was chosen on 2027-01-02 after three rounds and a Codex design review.
Rejected: a cover grid (slow to find a name), a "recently played" shelf (shows playlists twice), and a large
last-played block (repeats the mini player, and hides one playlist from the A to Z list).

## Scope

**Included:** the tab, its row, menu, dialogs and empty state, and remembering when a playlist was last played.

**Excluded:** how sync stores playlists, the playlist page's look, the add-to-playlist sheet, the mini player,
snackbars (#314), Android Auto, and the light theme.

**Later, as its own issue** ([#321](https://github.com/jishimwe/SyncPlayer/issues/321), decided 2027-01-02): the
playing mark is lost when the app is closed and reopened, because `currentPlaylistId` is only in memory, and it can
stay wrong if Android Auto replaces the queue. The fix, to save the playlist with the queue, was built on 2027-01-02.

## The design

The drawing is `.design/playlists/`. `DirectionE.dc.html` is interactive; the others show a first day, 60
playlists, 200% text and no playlists. Where the drawing and this plan differ, the plan wins.

### The list

- One complete list. Nothing is featured and nothing is left out.
- **Recent** (the default): newest first by last played, or by date created if never played. Ties go by name,
  then id.
- **Name**: A to Z with the app's locale-aware sort.
- The app opens on Recent. The choice and the filter survive a tab change and a rotation, not a restart.
- **Nothing moves under your finger.** A playlist you start here keeps its place until you leave the tab or the
  app. When you return, it is at the top.

### The bar

Filter, sort and +, in the same strip as the other tabs. While a filter is typed it takes the whole row, with
"7 of 10" underneath. + offers "New playlist" and "Import M3U file". There is no shuffle-everything button. The
bar is hidden when there are no playlists.

### The row

The shared 60 / 44 / 14 `ListRow`, growing with its text.

| Part | Content |
|---|---|
| Cover | 1, 2, 3 or 4 covers that always fill the square. A note when there are none |
| Name | Up to two lines |
| Grey line | "34 songs · 2h 11m", then " · now playing" or " · paused". "No songs yet" when empty |
| Play | Play, or pause when it is playing. On an empty playlist, + which opens its page |
| ⋮ | Shuffle, Play next, Add to queue, Rename, Delete. Empty: Add songs, Rename, Delete |

- 8dp between play and ⋮, and between sort and +.
- The name's weight is the app's own, regular and bold when current, not the heavier weight drawn.
- Export stays on the playlist's page.
- ⋮ opens the same small dropdown as songs, albums and artists (decided 2027-01-02).

### Dialogs and empty state

- Square, like the other refined surfaces.
- **Delete** asks first: the songs stay in the library, and the playlist is also removed from devices it syncs
  with.
- **New playlist** opens the new playlist when saved. A name already in use shows a hint, and is still allowed.
- **Import**: "38 of 42 songs were found" with "Open playlist", under the name it was really saved as. If nothing
  matched: "Nothing was imported", and why.
- **No playlists**: a sentence and two buttons, New playlist and Import M3U file.

## Approach

### When a playlist was last played

**A new local table**, `playlist_plays(playlistId PRIMARY KEY, lastPlayedAt)`, with its own DAO and a migration
to the next free version (v22 is current; the History plan may also need one).

- **Not a column on `playlists`.** `PlaylistStateProjection` rebuilds the whole `PlaylistEntity` and updates it,
  so a new column is lost at the next change unless the sync code is taught to carry it. A separate table leaves
  that code alone.
- It is never synced, so the phone and the tablet can show different orders.
- No foreign key. Playlist ids are autoincremented, so an old row can never match a new playlist.
- **Accepted limit:** after a sync upgrade, `claimLegacyPlaylistDisplay` can once delete one of two copies of a
  playlist. If the deleted copy held the play time, that playlist sorts by date created until it is next played.
- On the day it ships the table is empty, so the order is by date created.

**What counts:** starting a playlist from the tab or from its page, including one song, and with shuffle.
**What does not:** resuming a paused playlist, Play next, Add to queue, playing a hand-picked selection, and
Android Auto. In the car a song tapped inside a playlist loads its *album* (`onSetMediaItems`), so the playlist
itself is never played there.

### Knowing which playlist is playing

`PlayerEvent.PlaySongs` and `ShuffleSongs` get `playlistId: Long? = null`, which replaces `PlayPlaylist`.
`PlayerViewModel` then does both jobs in one place: it sets `currentPlaylistId` and records the play through
`PlaylistRepository`. The playlist page passes its id for a song tap, Play and Shuffle, not for a selection.

Clearing the queue also clears `currentPlaylistId`. Today it does not, so the row's play button then only
toggles an empty player.

### State and order

- `PlaylistUiState.Loaded` gains `lastPlayedAt: Map<Long, Long>`. **`playlists` keeps its order**, because the
  add-to-playlist sheet reads the same list, and Android Auto reads the same query.
- `PlaylistOrder.kt`, pure Kotlin: sorting and filtering.
- **Holding a row still.** The order is always live. When a playlist is started from the tab, the tab remembers
  the sort time that row had, and uses it until the tab is left. Nothing else is held, so new, renamed and synced
  playlists appear in their right place, and a late database update can never leave an old order on screen.
- Held times are cleared when the pager settles on another tab (`settledPage`, as History's `isActivePage`
  does), when Home leaves the screen, and when the app stops. Do not rely on the page being disposed: if a
  clearing is missed, a row only stays put a little longer.
- Sort and filter text live in `PlaylistViewModel`, as the other tabs keep theirs in `LibraryViewModel`.
- **Scroll.** `LazyColumn` follows its first visible row by key, so a row that moves above it lands out of sight.
  If the list was exactly at the top before the order changed, ask to stay there with `requestScrollToItem(0)`.
  If it was scrolled, leave it where it is.

### Create and import

`createPlaylist` and `importM3uPlaylist` already return the new id, which the view model drops.

- A one-shot "open this playlist" signal, consumed like `songRemovalSignal`. Only the tab's New playlist uses it,
  not the add-to-playlist sheet.
- `M3uResult.Imported` gains the id and the saved name. A new `M3uResult.NothingMatched` replaces the case with
  0 songs.
- `PlaylistViewModel.kt` is close to the 300-line cap, so import and export move to their own class first.

### Shared pieces

- **`LibraryStrip` is shared with Songs, Faves, Albums and Artists, and their reviews propose the same filter and
  spacing changes.** Build that once: whichever tab lands first does it, and the others reuse it. This tab also
  needs its sort options and its last button to be replaceable, because `SortOrder` and shuffle are built in.
  The other tabs must not change because of this plan alone.
- `PlaylistCollage` uses the page's `collageCells()` for 1 to 3 covers, so the row and the page have the same shape
  when one turns into the other. Four covers stay a 2 x 2. When a cover fails to load, the cells are worked out
  again from those left, also from four, and the note shows if none are left. (`usableCovers()` on the page never
  steps down from four, so it cannot be reused as it is.)
- `PlaylistsActionBar` is removed.

All text goes in `strings.xml`, with plurals. ⋮ and play name their playlist for TalkBack, and the filter has a
label.

## Tasks

Each step builds and passes its tests before the next.

**First pull request: the faults, in today's design**
1. Move M3U import and export out of `PlaylistViewModel`, with no change in behaviour.
2. Ask before deleting.
3. Honest import results.
4. Mark a playlist played from its page, and clear the mark with the queue.
5. Fitted covers, + instead of play on an empty playlist, and now playing or paused in words.

**Second pull request: remembering plays**, nothing visible
6. Table, DAO, migration, repository method, and recording from `PlayerViewModel`.

**Third: the new tab**, a spike in its own worktree, kept or dropped after the COMPARE
7. `PlaylistOrder.kt` and its tests, and `lastPlayedAt` in the state.
8. The strip, agreed with the other tab plans.
9. The row, its menu, dialogs, empty state, and opening a new playlist.
10. Remove what is unused, update the previews, and write `playlists-tab-design.md`.

The second can ship early, so the phone already knows some plays when the new tab arrives.

## Verification

**Unit tests**
- Order: play times and creation dates mixed, such as a new unplayed playlist above an older play; ties; names
  with capitals and accents; filter.
- Holding: a play does not move its row, and clearing does; a deleted, renamed, new or synced-in playlist while a
  row is held; two rows held at once.
- `PlayerViewModel`: each way of starting records once and marks; resume, queue actions, and a selection do not;
  clearing the queue unmarks.
- Import: matched, partly matched, none matched, and a name already taken. Create gives the signal once.

**Instrumented tests**
- The migration, from the exported v22 schema, with playlists kept.
- A play time survives a sync that rewrites the playlist. After the duplicate repair above, the playlist still
  shows once and sorts by date created.
- The row: every state's words, two-line names, 48dp targets 8dp apart, 200% text.
- Delete does nothing until confirmed.
- Play a row, leave and return: it is first. By tab, by a swipe started and taken back, by the playlist page,
  by rotation, and by leaving the app for more than five seconds.
- The same from the very top (the first row is visible), and from a scrolled position with an offset (the list
  does not jump).
- Covers that fail: one of four, one of two, and all of them.
- The add-to-playlist sheet keeps its order.

**On the tablet, at phone size, through `scripts/device-test.sh`**
- COMPARE with the drawing: playing, paused, a first day, 60 playlists, none, and 200% text.
- The cover's move into the page and back, above all when the row has changed place. Judge it on a release build.
- TalkBack, and the keyboard in the dialogs and the filter.

The four gates pass on the committed tree.
