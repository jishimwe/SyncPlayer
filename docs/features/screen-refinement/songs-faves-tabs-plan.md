---
type: plan
feature: screen-refinement
status: planned
tags:
  - type/plan
  - status/planned
  - feature/screen-refinement
---

# Songs and Faves tabs - Plan

Issue [#327](https://github.com/jishimwe/SyncPlayer/issues/327). The workflow is
[[screen-refinement-prompt]]. Checked against `main` at `5c35536`.

## Context

Songs is where you look one song up. Faves is where you go when you do not want to choose: everything in it is good.
Today both are nearly the same list:

- There is no quick way through 1,330 songs, and letter headings are not headings for TalkBack.
- Sorted by album, every row repeats the same cover, and songs are not in track order.
- Typing "artist title" finds nothing, because the whole text must be inside one field.
- Faves opens A to Z, so it does not show what you love most, and nothing says what the tab is for.
- In September 2026, 2 songs were rated. A tab that only waits for ratings stays empty.

The design was chosen with the maintainer on 2027-01-02, after seven rounds on a prototype. Rejected: ready-made
views on Songs (too much for what they give), and for the Faves cover a big number, blurred covers, flat colours, a
shelf of spines and nested squares.

## Scope

**Included:** both tabs, the Faves cover, "Faves to be?", "Remove from Faves", and the filter's matching rule.

**Excluded:** the mini player, the tab header, song details, Android Auto, and the light theme. What counts as a fave
does not change: 4 stars or more ([[faves-threshold-design]]).

**Separate issues:**
- [#325](https://github.com/jishimwe/SyncPlayer/issues/325): a Songs filter limits what Albums and Artists play. First.
- [#324](https://github.com/jishimwe/SyncPlayer/issues/324): each tab remembers its last sort. Faves starts on rating
  until you choose another.

**Left out on purpose:** the prototype also reverses a sort on a second tap, and returns to the top when you tap the
current tab. Neither was decided, and both would concern every tab.

## The design

The drawing is `.design/songs-faves/`, interactive, with invented music. `SongsJump`, `SongsAlbums` and `FaceSleeves` are
the chosen screens; `Main` and `FavesToday` are today's. `Large*`, `Empty*` and `Few*` show 200% text, no songs and three
faves. Where the drawing and this plan differ, the plan wins: the drawing does not ignore "The", and it reverses a sort
on a second tap.

### The bar, both tabs

- **Typing takes the whole row.** Sort and shuffle return when the filter is cleared.
- The row below then shows shuffle and "9 of 1,330". Shuffle plays only the matches, as it already does on these two
  tabs. It is absent when nothing matches.
- **Every word must match somewhere** in the title, artist or album, in any order, ignoring capitals and accents.
- 8dp between sort and shuffle, and a mark on the current sort in its menu.
- On Faves, shuffle sits on the cover instead of in the bar. While you type, the cover is hidden and shuffle is in the row
  below, as on Songs.

### Songs

Opens sorted by title. Each heading shows how many songs it holds, and stays at the top while you scroll its songs.

| Sort | Headings | Row |
|---|---|---|
| Title | Letters | As now |
| Artist | Artist names | The grey line drops the artist |
| Album | Cover, album, "artist · year" | The album page's row: track number instead of the cover, and a grey line only for a guest artist |
| Duration | Under 3 minutes, 3 to 5 minutes, Over 5 minutes | As now |
| Date added | This month, Last 3 months, Last 12 months, 1 to 2 years ago, Older | As now |
| Plays | Played, Never played | As now |

- **Tapping a heading** opens a grid of the places to jump to. It marks where you are and where the playing song is.
  Letters with no songs are dimmed. Sorted by artist or album, it shows letters.
- **A drag handle** at the right edge, 16dp wide, shown while the list moves and for a moment after. Dragging shows the
  letter or heading in large type. Only for more than 20 songs. It stays under 48dp on purpose: wider, it would cover ⋮.
- **TalkBack and keyboard** use the headings, which are headings and buttons and go to the same places. The handle is
  hidden from them.
- Sorted by album: by album name, then album artist, disc, track. Two albums with one name stay apart when their
  album artist differs (`AlbumKey`), as everywhere in the app.
- **"The" at the start is ignored** when sorting and for the letters, on both tabs: The Beatles are under B. It applies to
  titles, artists and albums. Only the English "The " counts, in any case, and only when something follows it. Names are
  still shown in full.
- Names with no Latin letter form **one** "#" group, at the top. Today digits sort first and Korean or Arabic names last,
  which would give two.

### Faves

Opens sorted by **rating**, under 5 ★ and 4 ★ headings, which jump like the letters. Inside a heading, A to Z. The other
sorts are title, artist and plays.

**The cover**, the first thing in the list, scrolls away with it:

| Part | For |
|---|---|
| Dark square sleeves, 40dp | Your library |
| Up to 8 lit covers, one twice as large | The faves you play most. The large one is the first |
| "Songs you **love**" | What the tab is |
| Shuffle and play, 56dp, on the lower edge | Start without choosing |

- 5-star songs come first, then 4-star ones, each by plays. Each album is lit once. When a cover is missing or
  does not load, the next album takes its place.
- No lit cover sits behind the title. The left side is dimmed as well, so that even a white cover would leave the title
  4.5:1. The sleeves are decoration, so TalkBack skips them.
- Play starts at the first song shown. Shuffle uses all faves.
- The cover hides while you type. In select mode it stays, without its buttons, so the list does not jump.

**"Faves to be?"**, at the end of the list, only with fewer than 10 faves and no filter: up to 4 songs you play most and
have not rated. Each has its play count and a star. The star adds the song with **4 stars**, with Undo.

- With no faves at all, the empty state explains the tab and shows the same songs below it. The prototype only drew
  them for a short list.
- Only songs with at least one play are offered. With nothing played yet, this part is absent.
- These songs are not faves: shuffle, play, the cover and "select all" leave them out.

**"Remove from Faves"** is a new last item in the ⋮ menu, here only. It **clears the stars**, with Undo. A song you play a
lot can then come back under "Faves to be?". It does not do so before you leave the tab.

### At large text

Titles take up to two lines from 130% text, on these two tabs. The cover grows with its title.

### Empty states

- **Songs:** "No music found", "Copy music to this device, then scan for it", and a Scan button.
- **Faves:** "No faves yet", "Songs you rate 4 or 5 stars show up here", then the suggestions.
- **No match:** "Nothing matches “zzz”", and "Clear the filter".

### Where this leaves the app's design language

Square, flat, no blur, one left edge. Three departures, agreed with the maintainer:

1. The accent play block was only for detail pages. Faves gets one too, because the tab is a collection you play whole.
2. The drag handle brings back a control at the edge, where the A to Z rail was removed on purpose.
3. Faves sorts by rating again. It was removed because 4 and 5 stars say little as a sort. Here they are the headings.

## Approach

### Sorting and headings

- `SortOrder` gains `BY_RATING`. **`LibraryStrip` offers every entry by default, and Songs relies on that**, so Songs gets
  its own list first. Otherwise Rating would appear there. `LibraryViewModelFlows`, `MetadataViewModel`
  and `SongsTabScreen` each have a `when` over every entry, so the new entry and those three change in one step.
- Sorting and headings go into pure Kotlin. The Albums and Artists plan (`albums-artists-tabs-plan`, not on `main` yet)
  also needs the date headings and a run with a text label, in `LibraryOrder.kt`. Whichever lands first creates it. `LibraryViewModelFlows.kt` and `MetadataViewModel.kt` each have their own copy
  of the song sort today. Both then call the shared one.
- Date headings count back from today, and a song goes under the first one that fits: this calendar month, 3 months, 12
  months, 24 months, Older.
- Rating headings come from the ratings present, not from a fixed 5 and 4, because the threshold may become a setting.
- `SongSection` gains an optional cover, second line and jump letter. Its key stays the start index.
- Ties: title, then artist, then id, so the order never changes by itself.

### The filter

`Song.matchesFilter` gets the new rule, and Songs uses it on the full list instead of `searchSongs`. Then both tabs share
one rule and it is tested without a database. `searchSongs` stays for Android Auto's voice search. On Songs it runs
on `defaultDispatcher`, as sorting does, and keeps the typing delay.

Faves are filtered twice today, in `FavoriteTabScreen` and in `HomeScreenPager` for select mode, both while drawing. They
are filtered **once**, the same way as Songs, and that one list goes to the screen, to select mode and to shuffle.

### The Faves cover

- `FavesCover.kt`, with the choice of covers as a pure function: songs in, albums
  out in order, one per `AlbumKey`. The cover lights the first 8 that load: it remembers which ones failed and takes the next.
- The sleeves are counted from the width at 40dp each, and the lit ones are placed from the right. On a wide screen there
  are more dark ones, not bigger ones.
- It uses `ActionBlock` for its two buttons. `DetailActionBlocks` cannot be reused, because it follows the detail page's
  seam. The buttons overlap the first heading, so that heading keeps its text clear of them.

### Adding and removing faves

`SelectionRatingViewModel` already writes ratings in a batch, with a message and Undo, and syncs them. It gets one more
event, for a given song and rating without the star sheet. `RatedSignal` gets a kind, for the two new messages: "Added to
Faves with 4 stars" and "Removed from Faves".

Two quick taps can finish in the wrong order today, and Undo then belongs to the wrong one. Star and remove are single
taps, so this becomes likely: writes go one at a time, in the order tapped, and Undo is always for the last.

Suggestions come from `MetadataUiState.mostPlayed`, which is loaded already: unrated ones, first four. It holds 50 songs,
so if all 50 are already rated there are no suggestions. That is accepted.

Songs removed on this visit are kept out of the suggestions in memory. They are forgotten when the pager settles on
another tab.

### The shared song row

Sorted by album, Songs uses `AlbumTrackRow` from the album page. It already has the number, the equaliser in its place,
"now playing" and the guest artist, so `SongItem` needs no second form. As on that page, the number column is decided per
album: shown if any of its songs has a number.

`SongItem` is also used by the queue, History and playlist pages. **Nothing changes there**: two-line titles are an
option of both rows that only these tabs switch on.

| Where | What changes |
|---|---|
| Songs | Two-line titles at large text. `AlbumTrackRow` when sorted by album |
| Faves | Two-line titles at large text. "Remove from Faves" in the menu |
| Queue, History, playlist page | Nothing |
| Album page | Nothing to see. Its row gains the two-line option, switched off |
| Artist page | Nothing |

### Shared with the other tab plans

Built **once**, by whichever tab lands first, and agreed with the Albums and Artists plan and [[playlists-tab-plan]]:

- the strip: typing over the whole row, the count and shuffle below, spacing, the mark in the sort menu. The maintainer
  decided this look for all four tabs, so all four change at once. **Shuffle beside the count is switched on per tab**:
  Albums and Artists still shuffle everything until their own plan lands, and must not show it beside "9 of 124". The
  Playlists tab has its own bar and does not change
- the jump grid and the drag handle. Here headings open the grid. On Albums and Artists one line under the bar does
- the rule that ignores "The " when sorting

No database change. All text goes in `strings.xml`, with plurals. Buttons name their song for TalkBack.

## Tasks

Each step builds and passes its tests before the next. #325 lands first.

**First pull request: the rules**
1. One song sort, with ties. Then `BY_RATING`, every `when` over it, and Songs' own list of sorts, in one step.
2. Headings for every sort.
3. The filter's new rule, on both tabs.

**Second: the shared pieces**, unless another tab already built them
4. The strip.
5. The jump grid and the drag handle.

**Third: Songs**, a spike in its own worktree, kept or dropped after the COMPARE
6. Headings that open the grid, album sections with cover and track numbers, large text, empty states.

**Fourth: Faves**, the same way
7. Rating first, and the cover with its two buttons.
8. "Remove from Faves" and its messages.
9. "Faves to be?" and the empty state.
10. Remove what is unused, update the previews, and write `songs-faves-tabs-design.md`.

## Verification

**Unit tests**
- Order and headings for every sort: "The" in front or alone, ties, accents, digits, two albums with one name, several discs, no track number.
- Filter: words across fields, accents, `%` and `_`, blank. The same result on both tabs.
- The cover's choice: no covers, one album, fewer than 8, 5 stars before 4, a song without art, and one that fails to load.
- Date headings on the first and last day of a month, and an album where only some songs have a number.
- Suggestions: unrated only, at 9 and 10 faves, none while typing, and a removed song stays out until the tab is left.
- Adding and removing: the rating written, Undo, Undo after the rating was changed elsewhere, and two quick taps.

**Instrumented tests**
- Jumping to each heading, in every sort and with a filter typed.
- Play and shuffle on the cover, with the right songs and the right first one.
- Select mode: the cover keeps its place, and "select all" takes only what is shown.
- 48dp targets, heading semantics, and both tabs at 200% text.
- Existing tests that change: `LibraryStripTest`, `LibraryScreenTest`, `SongFilterTest`, `LibraryViewModelTest` and
  `MetadataViewModelTest`.

**On the tablet, at phone size, through `scripts/device-test.sh`**
- COMPARE with the drawing: both tabs, every sort, filtered, no match, empty, 3 faves, and 200% text.
- **The cover with real album art**, which the prototype could not show: does the title stay readable over bright and busy
  covers, and does it look different from the Albums tab?
- The handle: easy to catch, no clash with Android's back swipe or with ⋮.
- Scrolling 1,330 songs, on a release build.
- TalkBack, and the keyboard in the filter.

The four gates pass on the committed tree.
