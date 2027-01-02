---
type: design
feature: library-browsing
status: complete
tags:
  - type/design
  - status/complete
  - feature/library-browsing
---

# Name Spellings - Design

## Overview

Names that differ only in capitals, or in the spaces around them, show as one artist or one album
(#168). The spelling most visible songs use is the one shown. Files, play counts, ratings, playlists
and sync are untouched: the joining is a derived table that the views read, so an app update can undo
it. It builds on the views of [[library-hygiene-design]] and the album key of [[duplicate-albums-plan]].

## The rule

- Two names are the same when `trim().lowercase(Locale.ROOT)` gives the same text. `É` and `é` are
  joined; `Beyonce` and `Beyoncé` are not. Song titles are never joined.
- Each visible song votes once for each spelling it carries. Artist and album artist share one vote,
  because artist detail matches either. Tag overrides apply first. Hidden and deleted songs do not vote.
- A tie goes to the spelling that sorts first in binary order, capitals first: `MC Solaar`.
- Albums are joined within one shown album artist, so one title by two artists stays two albums.
- A merge by hand (`artist_alias`) wins. It moves every spelling of its variant, whichever one it names,
  and its canonical spelling is shown whatever the majority says. If two merges name the same artist in
  two spellings, the newest decides.

## What was built

- `data/NameSpellings.kt`: the rule, as a pure function from names and merges to the map.
- `data/NameSpellingUpdater.kt`: observes the names and the merges, and stores the map. Started by
  `SyncPlayerApplication.kt`, so it also runs when only the playback service is alive.
- `data/local/NameSpellingDao.kt`: the names query, the replace, and the SQL that resolves an old spelling.
- `model/NameSpelling.kt`: `artist_spelling` and `album_spelling`.
- `data/local/Migration13To14.kt`: schema v14. `data/local/ViewsV12.kt` freezes the old view text.
- `songs_resolved` joins the tables after overrides and before `artist_alias`.

## Design decisions

- **Only names that change have a row.** The real library needs 5 artist rows and 2 album rows. A missing
  row means "show the tag", so an empty or outdated table can split a name again but never hide a song.
- **Two tables, not one.** An album row needs its artist in the key and an artist row does not.
- **An ordinary play writes nothing.** A play count re-runs the names query (about 1 ms on a PC); equal
  names stop there, and a map equal to the stored one is not written. The query does not read the tables
  it feeds, so there is no loop.
- **An old spelling still opens its album or artist.** The lookups resolve their argument inside the query,
  so a saved route or an Android Auto node works after another spelling wins. So does un-hiding.
  Since #154 the lookups follow a merge too, and the names of merges have rows, undone merges included
  ([[merge-artists-design]]).
- **One pass per view.** The extra joins made `album_summaries` 2.6 times slower, because it searched the
  library once per tile for the cover. Both summary views now pick the cover with a window function, the
  album searches use `IN` instead of a correlated `EXISTS`, and the recent tiles apply their limit first.

Medians on a copy of the real library (1,331 songs), with SQLite 3.50 on a PC:

| Query | v13 | v14 |
|-------|-----|-----|
| `album_summaries` | 65 ms, 437 tiles | 4 ms, 434 tiles |
| `artist_summaries` | 2.2 ms, 207 artists | 3.4 ms, 205 artists |
| `artist_summaries` with no artist images | 42 ms | 3 ms |
| `searchAlbums` | 142 ms | 4 ms |
| `getAlbumsByArtist` | 154 ms | 4 ms |

## After the upgrade

The tables start empty, so for a moment the names show as before. The first map is written in the
background as soon as the process has opened the database. The same short gap follows a scan or a sync
that brings a new spelling. The gap has not been measured on a device.

## Known gaps

- There is no switch yet (#155). `NameSpellingUpdater` is the one place to add it: store an empty map.
- Two artists whose names differ only in capitals cannot be told apart.
- The album page, opened by an old spelling, shows the right songs under the name it was opened with. The
  artist page shows the current name since #154, except for a name that is only a track artist, such as
  `X feat. Y`: that page keeps the name it was opened with.
- A queued song keeps the spelling it was queued with. The app's own screens correct it when the song
  plays; the notification and Android Auto keep it until the song is queued again.
- The timings on a device are still to be taken.
