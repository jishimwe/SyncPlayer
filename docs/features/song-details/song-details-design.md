---
type: design
feature: song-details
status: complete
tags:
  - type/design
  - status/complete
  - feature/song-details
---

# Song details and rating from any list — Design

## Overview

Issue #215. A song could only be rated while it was playing, in Now Playing. Now every song's ⋮
menu has a **Details** line that opens a panel with the song's stars and what the library knows
about it, and select mode has a **Rate** button for many songs at once. Neither touches playback.
List rows stay without stars ([[list-row-plan]] section 1).

## What was built

- **Details panel** (`ui/songdetails/`): a modal sheet with cover, title and stars, then album,
  artist, year, track number, length, play count, last played and file name. `SongFact.kt` decides
  what is listed, `SongDetailsContent` draws it, `SongDetailsViewModel` reads the live row by id.
- **Rating a selection** (`ui/rating/`): `RateSongsSheet` picks the stars,
  `SelectionRatingViewModel` writes them and keeps the old ratings for Undo, and
  `RatedSnackbarEffect` shows "Rated N songs".
- **Batch write** (`data/local/SongRatingDao.kt`): one transaction reads the old ratings and writes
  the new one, in chunks of 500 ids, all or nothing. Undo is one transaction too. No schema change.
- **Select bar** (`SelectionActionBar`): verbs that do not fit move behind **More**.
- **Shared pieces**: `RatingStars` (also used by Now Playing, with its own colours) and
  `SquareModalSheet`.

## Design decisions

- **Both sheets are hosted once, in `NavGraph`, after the player panel.** They outlive the row they
  were opened from, since a rating below 4 removes a song from Favorites at once, and they open
  above the queue sheet. Back closes one sheet at a time.
- **State is activity-scoped, not saved.** It survives rotation. After process death the queue would
  be restored later than the panel and cover it, so the panel stays closed instead.
- **A rating names its song.** The event carries the id of the song on screen, never "the current
  song".
- **Missing values are left out.** Only an unknown artist and a song never played are put in words.
- **Undo writes a newer `lastModified`** than the rating it reverts, so it also wins in sync. It
  skips a song that was rated again after the batch.
- **The message lives in the window on top.** The queue sheet covers the app's snackbar, so it shows
  the message itself while open (`QueueSongActions`).
- **"Fits" means a verb's longest word fits.** Labels take two lines before anything moves behind
  More. Add to queue goes first, then Play next, Add to playlist and Remove.

**Editing later**: each fact is one row in `SongDetailsContent`, so a field can replace a row in the
same place, and the content does not depend on being in a sheet.

## Known gaps

- Not yet checked on a device: the look, the sheet above the queue, landscape, and which verbs move
  behind More at phone width.
- The rating of a whole selection cannot be cleared in one go.
- The queue's current track and its history rows have no ⋮ menu, so no Details line. Select mode
  can still rate them.
