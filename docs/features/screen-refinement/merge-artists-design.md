---
type: design
feature: merge-artists
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/merge-artists
---

# Merge artists - Design

## Overview

Two names of one artist can be joined from the artist page, and the merge can be undone from a message or
in Settings (#154). The decision is in [[merge-artists-plan]]. Files, the database schema and the sync
format are unchanged.

## What was built

- `ui/mergeartist/MergeArtistViewModel.kt`: the two steps, the merge and its undo.
- `ui/mergeartist/MergeArtistSheet.kt`, `PickArtistContent.kt`, `ChooseNameContent.kt`: one sheet, two steps.
- `ui/mergeartist/MergedSnackbar.kt`: "Merged into X" with Undo, above the mini player.
- `ui/mergeartist/MergedArtistsScreen.kt` and its ViewModel: the page in Settings.
- `data/MergedArtistRepository.kt`: the merges grouped by the artist shown, and their undo.
- `data/local/NameSpellingDao.kt`: a lookup by name now follows `artist_alias` too.
- `data/NameSpellings.kt`: names that only a merge gave, undone ones included, get a spelling row.

## Design decisions

- **The artist page moves by itself.** Lookups resolve a merged name, so a page open on it shows the kept
  artist, and an undo brings the old one back. Nothing navigates. The same lookups serve the album page,
  Android Auto and a merge that arrives by sync. An album page can be left behind by an undo: see the
  known gaps.
- **The picker lists the artists of the grid.** A name that was merged away is not listed, because it is
  not an artist any more. Neither is the opened artist. Two spellings of one name are one artist already.
- **A merge moves one whole name.** `X feat. Y` is a name of its own: merging X does not touch it. It is
  no album artist, so the picker does not list it, but its own page can be opened and merged.
- **Chains.** Merge A into B, then B into C, and all three show C. Undo B, and A is under B again. Undo A,
  and only A comes back. The facts are kept apart from the table shown (`alias_state`), which makes this work.
- **Undo takes back every spelling of a name**, from the message and from Settings alike
  (`MergedArtistRepository.undo`). Two devices can each merge a different spelling. They are one entry on
  the page, because undoing only one would change nothing.
- **Cancel, back and a tap outside end the whole flow**, in the second step too. Nothing was written yet.

## Known gaps

- COMPARE on a device is owed.
- If the same name is merged again into a third name, the name it was merged into before is forgotten. A
  page still open on that one is empty, but only if no file carries it.
- A merge circle made on two devices drops its oldest merge. Undoing the newer one can bring that one back.
- A queued song keeps its old name until it is queued again, as in [[name-spellings-design]].
- Open an album from the merged artist, then undo the merge: if the album belongs to the name that came
  back, its page is empty, because it was opened under the kept artist. Going back recovers.
- If the system ends the app, an open sheet closes with nothing written. The message is lost too, but
  Settings still has the undo.
