---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# Albums and Artists tabs - Plan

The workflow is [[screen-refinement-prompt]]. Checked against `main` at `5c35536`. It replaces the grid of
[[library-grids-plan]] on these two tabs.

## Context

People come to these tabs to find one album or artist, or to pick something to play. Albums are recognised by
their cover, artists are looked up by name. Today both are the same two-column grid, and it gets in the way:

- Names stop at one line. In a measured library of 437 albums, 103 names are over 22 characters.
- The menu and the play button sit on the cover and hide part of it.
- There is no quick way through a long list, and no heading for TalkBack.
- Albums can only be sorted by name or artist, although the songs have a year and a date.
- At 200% text, two columns leave too little room for names.

Direction B, "albums by cover, artists by name", was chosen on 2027-01-02 after two rounds and a Codex design
review. Rejected: the same grid for both (A), and B with one-song albums kept apart and albums grouped by artist (C).

## Scope

**Included:** both tabs, the shared tile, the filter bar, the letter jump and the drag handle.

**Excluded:** the mini player, the tab header, the album and artist pages, History's own layout
([[history-timeline-plan]]), Android Auto, and the light theme.

**Separate issues, both first:**
- [#325](https://github.com/jishimwe/SyncPlayer/issues/325): a filter typed on Songs limits what these tabs play,
  and artists sorted by "Plays" are sorted by number of songs. Shuffling only the matches needs this fixed.
- [#324](https://github.com/jishimwe/SyncPlayer/issues/324): each tab remembers its last sort.

**Later:** an artist can show the wrong person's photo, because `ArtistImageService` takes the first search
result. No issue yet.

## The design

The drawing is `.design/albums-artists/`. `Final.dc.html` is interactive, with switches for 200% text, a small or empty
library, and no pictures. `Today.dc.html` shows the tabs as they are. Where the drawing and this plan differ, the plan
wins.

### Albums

Two columns, as now.

| Part | Content |
|---|---|
| Cover | Square and uncropped, as now. Only the play button sits on it, bottom left |
| Name | Up to two lines, three from 130% text. Accent and semibold when current |
| Grey line | The artist. Sorted by year: "2020 · Nell Saltmarsh" |
| ⋮ | Beside the name: Shuffle, Play next, Add to queue, Add to playlist, Go to artist |

- The song count leaves the tile. It is on the album's page, and it does not help to recognise an album.
- One-song albums stay in the list.
- **From 150% text, albums become a list** in the row below, with a 44dp cover. Play then starts the ⋮ menu. By
  an estimate on the measured library, nearly one name in four needs more than two lines at that size. In the list,
  about one in thirty does.

### Artists

The shared 60 / 44 / 14 `ListRow`, growing with its text.

| Part | Content |
|---|---|
| Picture | The artist's photo, or a person icon when there is none. Never an album cover |
| Name | Up to two lines, three from 130% text. Accent and bold when current |
| Grey line | "3 albums · 22 songs", after "now playing · " or "paused · " when current |
| Figure | `313×`, only when sorted by plays |
| ⋮ | Play, Shuffle, Play next, Add to queue, Add to playlist |

There is no play button on the row. Tapping the row opens the artist, whose page has one. This makes playing an artist
one tap longer, which was accepted.

### The bar

- **Typing takes the whole row.** Sort and shuffle return when the filter is cleared.
- The row below then shows shuffle and "9 of 124". **Shuffle plays only the matches**, and is absent when nothing
  matches. With no filter it plays the whole library, as now.
- 8dp between sort and shuffle, and a mark on the current sort in its menu.

### Sorting

| Tab | Sort | Order | Jump headings |
|---|---|---|---|
| Albums | Album, Artist | A to Z | Letters |
| Albums | Added | Newest first | This month, Last 3 months, Last 12 months, 1 to 2 years ago, Older, Unknown date |
| Albums | Year | Newest first, no year last | Years, then "Unknown year" |
| Artists | Name | A to Z | Letters |
| Artists | Plays, Songs | Most first | None |

- **"The" at the start is ignored** when sorting and for the letters (decided 2027-01-02): The Beatles are under B.
  The name is shown in full. Only the English "The " counts, in any case, and only when something follows it. Applied
  to albums and artists; the same rule is suggested for Songs.
- Ties go by name, then by artist.
- **Added** is the date of the album's newest song (decided 2027-01-02), so an album you have just completed comes
  back to the top. Files copied in one go share one date, so this sort says little until new music arrives.
- **Year** is the release year, the highest among the album's songs, as on the artist's page.
- **Plays** is the sum of `playCount` over the songs counted in the grey line, all time. Guest songs are not counted
  there, although Play includes them (`songsByArtist`), as today.
- **Dates** use the device's calendar. Each album is in the first heading that fits: this calendar month, then the
  months counted back from today. A date of 0 means unknown, and goes last. Headings are worked out again when the tab
  is opened, not at midnight.
- Letters use `toLetterKey()`, so É is under E. Names with no Latin letter are under "#", at the top. **Each letter
  forms one group**: the list is sorted by letter first, then by name. Sorting by name alone puts digits first and
  Korean or Arabic names last, which would give two "#" groups.

### Getting through a long list

- **One line under the bar** shows where you are: "C", "2020" or "This month". It replaces the letter headings.
  Tapping it opens a grid of the places you can jump to, with empty letters dimmed.
- **A drag handle** at the right edge, 16dp wide, shown while the list moves and for a moment after. Dragging it
  shows the letter in large type. It is there only for more than 20 items.
  It cannot be wider without covering ⋮, so it gets 56dp of height, and the device check decides if that is enough.
- **Sorted by plays or songs** there is nothing to jump to. The line then only appears while filtering, with the
  count and shuffle, and only the handle is left. With TalkBack, the list scrolls as any other.
- **TalkBack** uses the line under the bar, which is a heading and a button. The handle is hidden from it, because
  the line does the same job. Focus returns to the line after a jump.

### Empty states

- **No music:** "No music yet", "Copy music to this phone, then scan for it", and a Scan button.
- **No match:** "Nothing matches “zzz”", and "Clear the filter".

### Where this leaves the app's design language

Square, flat, one left edge, and accent only on the current item, as the standing rules ask. Four departures, agreed
with the maintainer:

1. Artists no longer use the album tile (GRID-3, #29).
2. Play moves from the right of the cover to the left, away from ⋮.
3. One line replaces the letter headings.
4. The handle brings back a control at the edge, where the A to Z rail was removed on purpose.

## Approach

### Data

`album_summaries` and `artist_summaries` are database views, so new columns need a migration that drops and creates
them again, as `Migration13To14` does. No stored row changes. It takes the next free version: v22 is current, and the
Playlists plan also needs one. `Migration13To14` builds its views from the live constants, so today's SQL is first
frozen for it, as `ViewsV12.kt` did for v12. Otherwise the old migration would create the new views. The step also
raises the database version, registers the migration in `DatabaseModule`, and exports the schema. If the Playlists or
History plan lands a migration first, this one is renumbered on top of it.

- `Album` gains `year` and `dateAdded`.
- `Artist` gains `playCount` and `photoUri`. **`artUri` cannot be used for the picture**, because it falls back to an
  album cover. It stays for the artist's page, History and the merge screens.
- **History's two queries break.** `getRecentlyPlayedAlbums` and `getRecentlyPlayedArtists` name their columns, and Room
  refuses a query that leaves out a non-null field. They must return the new columns too, unless the History plan has
  already replaced them.
- The new fields have Kotlin defaults, because the merge screens, previews and tests build `Artist` and `Album` by hand.
- In the view rather than computed in the view model: the grouping and the hidden-song filter then live in one place.

`SortOrder` gains `BY_YEAR` and `BY_SONG_COUNT`. Songs and Faves list every value in a `when`, and the Songs tab
offers all of them by default, so it gets its own list of sorts. Songs and Faves must not change. Sorting and
headings go in a pure Kotlin file, `LibraryOrder.kt`. `LetterRun` only holds a letter, so headings need a run with a
text label.

### Playing and shuffling

- **Every** play, shuffle, queue and playlist action here looks its songs up in the unfiltered list that #325 adds.
- Albums match on `AlbumKey`, never on the album id. Artists match as in `songsByArtist`: artist or album artist.
- Filtered: the songs of the albums or artists shown, each once. **Not filtered: the unfiltered list itself**, not the
  sum of the artists shown.

### Jumping

- Without headings in the list, an item's place in the list is also its place on screen, in the grid and in the rows.
- The line shows the heading of the first visible item. An album in the right-hand column can start a new letter: a
  jump then lands on its row, and the line shows the letter that was picked until the list moves.
- Headings are worked out from the list shown, so filtering and sorting change them together.

### Shared pieces

- **`LibraryStrip`** is also used by Songs and Faves, and the Playlists plan needs a version of it. Typing over the
  whole row is decided for every tab that has it, so it is built **once**, by whichever tab lands first. Songs and
  Faves already shuffle what they show, and keep doing so. Sort options and the last button must be replaceable,
  because Playlists has neither these sorts nor a shuffle.
- **The jump grid and the drag handle** are their own components. Songs plans to use both, but keeps its headings.
- **`LibraryTile`** is also used by History's albums and artists. They get the new button place and two-line names.
  Their grey line stays theirs: `artistTileSubtitle` is kept, and the History plan puts a play count there. The grey
  line is passed in by the caller, as today.
- `LibraryGrid` still serves History without headings. Its letter headings go if nothing else uses them.
- Text size is read from `LocalDensity.current.fontScale`.

### The move into the page

The cover grows into the album's page, as now, and from the 44dp row too. An artist without a photo does not take part
in the move: the page shows an album cover there, and the row shows an icon.

All text goes in `strings.xml`, with plurals. Every button names its album or artist for TalkBack. Names use the app's
own type styles, not the sizes drawn.

## Tasks

Each step builds and passes its tests before the next. #325 and #324 land first, in their own pull requests.

**First pull request: the data**, nothing visible
1. Frozen old views, new columns, migration, History's queries, and their tests.
2. `LibraryOrder.kt`: sorts, headings, ties, one "#" group.

**Second: the shared pieces**, agreed with the Songs and Playlists plans
3. The strip: typing over the whole row, the count and shuffle below, spacing, the mark in the sort menu.
4. The jump grid, the line under the bar, and the drag handle.

**Third: the two tabs**, a spike in its own worktree, kept or dropped after the COMPARE
5. The tile, with History checked at the same time.
6. Albums: sorts, menu, and the list at large text.
7. Artists: rows, photo, menu, figure.
8. Empty states, previews, removal of what is unused, and `albums-artists-tabs-design.md`.

## Verification

**Unit tests**
- Order and headings for every sort: ties, no year, no date, accents, digits, Korean names,
  "The" in front or alone, and one "#" group.
- Shuffling matches: every song of the albums shown, none of the others, and no song twice. No match, no filter.
- A Songs filter changes nothing here, for each menu action, guest songs included (#325).
- Each letter forms one group, with accents and mixed case. Date headings at their boundaries.
- Songs and Faves keep their sorts and their shuffle.

**Instrumented tests**
- The migration from the exported v22 schema, with songs, overrides and merged artists kept, and a full upgrade from an
  old version, opened by Room. The SQL is pinned in a unit test, as `Migration13To14SqlTest` does.
- The new columns: newest date, highest year, total plays, a photo or none. Again after
  hiding a song, changing a tag and merging artists.
- Tile and row: every state's words, two-line names, 48dp targets at least 8dp apart.
- At 150% text albums are rows, and below it tiles.
- Jumping to each heading, in the grid and in the list, with a filter typed, and to an album in the right-hand column.
- Focus returns to the line after a jump.
- Existing tests that change: `LibraryTileTest`, `LibraryStripTest`, `AlbumsTabScreenContentTest` and
  `HistoryTabScreenContentTest`.

**On the tablet, at phone size, through `scripts/device-test.sh`**
- COMPARE with the drawing: both tabs, playing, paused, filtered, no match, empty, no pictures, 200% text.
- The handle: easy to catch, no clash with Android's back swipe or with ⋮. Widen it or move it if it fails.
- The cover's move into the page and back, and scrolling, on a release build.
- Real covers and photos, TalkBack, and the keyboard in the filter.
- History's albums and artists, which share the tile.

The four gates pass on the committed tree.
