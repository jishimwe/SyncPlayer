---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# History timeline - Plan

Issue [#313](https://github.com/jishimwe/SyncPlayer/issues/313). When this lands it replaces the header and
list parts of [[history-tab-plan]]. The workflow is [[screen-refinement-prompt]].

## Context

History is a "recently played" list: 50 songs, 20 albums and 20 artists, with no dates. Its switch
shrinks to about 9sp when pinned, gives no press feedback, and moves its words around when you use it.

The new design was chosen on 2027-01-02, after three prototype rounds: a timeline you can scroll back
through, with "by song / album / artist" tabs. The design choices are settled and are not reopened here.

## Scope

**Included:** the tabs, the timeline for songs, albums and artists, the "Jump to" list, and the queries
behind them.

**Excluded:** statistics or "year in review", any change to sync or to what counts as a play, Android Auto
(`getRecentlyPlayed()` stays as it is), and the light theme. The mosaic and its flip on a counted play
stay as they are.

## The design

The drawing is `.design/history/`. `TimelinePivot.dc.html` is interactive: the chosen version is tabs 1 with tiles,
and the other settings are for comparison. `PivotForms.dc.html` shows the tab forms side by side. Where the
drawing and this plan differ, the plan wins.

### Tabs

- One row under the seam: `by` **song** `album` `artist`. The order never changes.
- Selected 28sp and white, others 21sp; pinned, 23sp and 16sp. `by` is 20sp, then 17sp.
- No accent colour here. It stays on the main tab only.
- Each word is a target at least 48dp high, **also when pinned**, with a ripple, `Role.Tab` and a selected
  state. `by` is not read by TalkBack; the row is named "Group history by".
- At large text sizes the words grow less than body text, as drawn: 1.35 times at most. If a language's words
  still do not fit, the row scrolls sideways. Nothing is cut off or overlaps.
- The size change on selection lasts 200ms and follows the system animation setting.
- Backup if it fails on a device: underlined "songs albums artists".

### Periods

`D` is today in the device's time zone. Periods never overlap and leave no gap.

| Period | Covers | Rows |
|---|---|---|
| Today, Yesterday, weekday names | `D` to `D-6`, one each | Newest first, clock time |
| Last week | `D-13` to `D-7` | Most played first, play count |
| 12 months | The month holding `D-14`, cut at `D-14`, then the 11 before it | Most played first, play count |
| Years | Everything older, one each | Most played first, play count |

- **"Last week" is the seven days before the last seven**, not a calendar week. So the first day of the week
  does not matter. The heading shows its dates.
- **The newest year is often partial.** If the 12 months end inside a year, its heading shows the range, such
  as "2026, Jan–Jun".
- Empty periods are skipped. Ties are broken by the latest play, then by id or name, so the order is stable.
- A song is listed once per period. In a day, the trailing figure is the time of its latest play. If it was
  played more than once, the count replaces the album in the subtitle, as drawn: "The Paper Boats · 3 plays".
- From "Last week" back, songs show 5 rows, then "Show N more songs". Days show everything.
- Albums and artists are tiles, two per row. They start at one "Last 7 days" group. Older periods show 4
  tiles, then "Show N more". A tile's subtitle carries the play count for that period.

### Counting

Every saved play **that History can show** counts, whatever its `counted` flag says. That means the song is on
this device and not hidden, and the play belongs to the account shown. This is today's rule. Plays of a deleted
song, or of a synced song whose file is not here, stay stored but have no row and no place in a total. They come
back with the file.

One play is one distinct `(songId, playedAt)`, which also protects the totals from a play that is stored twice.
The oldest play, the headings, the rows and "Jump to" all use this same set.

The same dates give the same total on all three tabs, and "Last 7 days" equals its seven days added together.

A song's own play count can be higher than its periods added together. That is expected.

### Jumping and switching

- Tapping a heading opens "Jump to": every period with its dates and play count, the current one marked.
  Back or the close button closes it.
- Choosing a period pins the seam and puts that heading at the top. Near the end of the history there may be too
  little below it, so it then lands as high as the list allows. No blank space is added for it. The chosen period
  stays the current one until the next scroll, even when an older heading is above it.
- Changing tab keeps the period. Going from Yesterday to albums lands on "Last 7 days". Each tab also remembers
  its own position, and going straight back returns to it, as long as the other tab has not moved to another
  period.

## Approach

### Data

**A new `HistoryRepository`**, not more methods on `SongRepositoryImpl`, which is at 291 lines.

1. **Periods are computed in Kotlin**, in a pure `HistoryPeriods.kt`: today, the zone and the oldest play go
   in, and half-open `[start, end)` ranges in milliseconds come out. `java.time` handles clock changes. Grouping
   dates in SQL would be shorter, but is much harder to test.
2. **The index**: plays, distinct songs, distinct albums and distinct artists in each range. There are about 21
   ranges, plus one per older year. It gives the headings, "Jump to", and the number of rows each period shows.
   Start with one small query per range.
3. **Rows per period**, for the tab you are on, loaded when the period is near the screen. The query takes a
   limit: 5 songs or 4 tiles, and no limit for days or after "Show more".

All of them keep the current rules: `VISIBLE_RECORDING`, `hiddenAt = 0`, albums grouped on
`(album, albumArtist)` with the cover from `album_summaries`, and artists on `artist`.

**Refreshing.** The index and the loaded periods are read again when a table they use changes, through Room's
`InvalidationTracker.createFlow`. Those tables are `listening_history`, `history_display_account`, `songs`,
`song_override`, `artist_spelling`, `artist_alias`, `album_spelling` and `artist_images`. Ranges are recomputed at
midnight, and when the date or time zone changes.

**One reader, one snapshot.** All reads go through one coroutine, one at a time. A refresh reads the index and
every loaded period in one transaction and publishes them together, so a heading never disagrees with its rows.
Loading another period does the same check: if the index has changed, it refreshes everything instead. Changes
that arrive during a read are merged into one more read, so a large sync causes few of them and an old result
cannot overwrite a newer one.

**Index on `playedAt`: measure first.** Seed 50,000 plays over five years and time a **whole refresh**, with and
without it, also while plays are being written. If it is needed, add it with the next free migration (v22 is
current) and a migration test. If about 21 small queries are still too slow, pass the ranges to one grouped query.

### State

`HistoryViewModel`, in `ui/home/tabs/`, exposes one `HistoryUiState`: `Loading`, `Empty`, `Loaded` or
`Error`. `HomeScreen` collects it and passes it down, as it does for `MetadataUiState`, because selection in
`HomeScreenPager` needs the songs too. It must not hold back the other tabs while it loads.

`MetadataViewModel` keeps `recentlyPlayed` for the mosaic, and drops the recent albums and artists once
nothing else reads them.

### UI

- **Stable list positions.** Until its rows arrive, a period shows blank placeholders for what it will show in
  its current state: 5 songs and the "Show more" line when collapsed, all of them when expanded. Tiles count in
  grid lines, so an odd number leaves the same gap as the real tiles. Placeholders use the real row and tile
  layouts, so their heights match at any text size, loading never moves the list, and jumping works before
  anything is loaded.
- **Keys hold the period and the item**, such as `today:song:42`. The same song now appears in several periods,
  and today's `song_42` key would crash the list.
- **A new play must not move you.** At the very top, stay at the top so it shows. Anywhere else, keep the
  current rows still. Compose follows the first visible row by its key, and a replayed song moves to the top of
  Today, so this case needs `requestScrollToItem` and its own test.
- **If the row you were on is gone** (hidden, deleted, or its day became part of "Last week"), stay at the next
  row still there, else at the period that now holds its date. This applies to the list and to both grids.
- **The seam needs a way to be pinned from code.** `DetailSeamState` only moves by touch today. Add
  `pin()`, without changing how the three detail screens behave.
- **The tabs are not scaled as a block.** The current header scales the row, which also shrinks the targets.
  Keep each target at 48dp and scale only the word inside it.
- Headings are `stickyHeader`s, in a list for songs and a grid for tiles.
- `SongItem` gets the clock time through its existing `figure` parameter, with a new `RowFigure` variant, and the
  play count with a "12 plays" one. The count in a day's subtitle needs one new optional parameter. Other screens
  use this row, so their output must not change. TalkBack reads both the time and the count.
- All text goes in `strings.xml`, with plurals for plays and "Show N more". Dates and times follow the device's
  locale and its 12 or 24 hour setting.

### Actions on rows

- **Tapping a song** plays that period's songs in the order shown, starting from it, including the ones behind
  "Show more". Today it plays the 50 recent songs. The full period is read on the tap, and the song is found in it
  by id, never by its row number, because the list may have changed.
- **An artist tile's menu** uses the library's `songsByArtist`. Today it filters the 50 recent songs, so an
  artist outside them would play nothing.
- **Selection** stays by song, so a song ticked in one period is ticked everywhere it appears, and batch
  actions include it once. `HomeScreenPager` resolves ticks from the 50 recent songs today, which would silently
  drop older ones. Resolve them by id instead, whether or not their period is loaded, in the order of each song's
  latest play.
- **"Select all" takes only the period you are looking at** (decided 2027-01-02): the one whose heading is at the
  top of the list, such as Yesterday or November. It includes the songs behind "Show more", read in full as for
  playing. It replaces earlier ticks, as `SelectionState.selectAll` does today, so songs ticked only in other
  periods are unticked.

## Tasks

Each step builds and passes its tests before the next one.

1. **Done 2027-01-02:** the prototype's round 3 is in `.design/history/`. Its songs are invented.
2. `HistoryPeriods.kt` and its unit tests.
3. DAO queries, `HistoryRepository` and their tests. Measure, then decide on the index.
4. `HistoryViewModel` and its tests: loading, expanding, refreshing, midnight.
5. Tabs and seam `pin()`.
6. Songs timeline, then albums and artists.
7. "Jump to", and keeping the period across tabs.
8. Selection and row actions.
9. Remove what is no longer used, update the tests and previews, and write `history-timeline-design.md`. Mark
   [[history-tab-plan]] `superseded`.

Steps 2 to 4 change nothing visible and can be one pull request. Steps 5 to 9 are the spike, in its own
worktree, landed or discarded after the COMPARE.

## Verification

**Unit tests**
- Periods never overlap or leave gaps, for every day across several years.
- New year, leap day, both clock changes, a time zone change, and a first play only minutes old.
- A play exactly at midnight falls in one period only.
- Partial first month and partial newest year.
- View model: a change that arrives during a read, an account change while loading, and a period loaded just as
  the index changes.
- `DetailSeamState.pin()`, with the existing seam tests unchanged.

**Instrumented tests**
- Each query: hidden songs, another account's plays, a play stored twice, plays without the `counted` flag,
  and an album split over several ids.
- The totals: the same dates agree on all tabs, and seven days add up to "Last 7 days".
- A synced play appears once its song's file arrives. Renaming, hiding, a new cover and an account switch each
  refresh the screen without a new play.
- Placeholders and loaded rows take the same height: a large collapsed month, an odd number of tiles, 200% text.
- Tabs: selected state, and a 48dp target when pinned.
- The same song in two periods does not crash the list.
- A replayed, hidden or deleted song does not move a scrolled list or grid, and neither does midnight.
- Changing tab keeps the period and returns to the old position; jumping lands on it, including an oldest period
  with one song.
- Playing from a collapsed period queues all of it, from the tapped song. A batch action includes songs that are
  off screen, once each. "Select all" ticks the whole current period, collapsed or not, and nothing
  else. An artist outside the 50 recent songs still plays.

**On the tablet, at phone size, through `scripts/device-test.sh`**
- COMPARE against the drawing, arriving and pinned, for the three tabs.
- 200% text, TalkBack, the empty state and a one-song history.
- Scrolling 50,000 plays on a release build.
- The full instrumented suite, and a scroll through album, artist and playlist detail after the seam change.

The four gates pass on the committed tree.
