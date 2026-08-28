---
type: reference
feature: screen-refinement
status: active
tags:
  - type/reference
  - status/active
  - feature/screen-refinement
---

# Screen refinement — session 2 handoff

> **Superseded 2026-08-28.** Album detail and Artist detail were both spiked, accepted as
> Direction I+H, and merged to `main` (commits `f336879`…`6285d02`). All `spike/album-detail-*`
> and `spike/artist-detail-ih` branches and their worktrees have been removed. The §"The spike
> that exists" section below is kept only as a record of where session 2 started. Next up:
> Playlist detail (prototyped, not spiked), the Queue sheet, Now Playing, Settings.

> Session 1 ran capture → prototype → spike → compare on **Album detail** and stopped mid-decision.
> Paste §The prompt into a fresh session. Everything below it is context for the human.
>
> This supplements [[screen-refinement-prompt]], which still holds the workflow, the standing
> decisions and the environment. Read that one too — this page only carries what session 1 changed.

## The prompt

```
Continue the SyncPlayer screen-refinement effort. Session 1 got as far as
a decision on Album detail and did not finish it.

Read, in this order:

  1. docs/features/screen-refinement/session-2-handoff.md — where session 1
     stopped and what it learned. Start here; it is short.
  2. docs/features/screen-refinement/screen-refinement-prompt.md — the
     workflow, the standing decisions, the device traps, the git rules.
     Still current; nothing in it was superseded.
  3. docs/features/library-restyle/library-restyle-design.md — what the
     library restyle shipped and why. Reference, not required reading
     front to back.

DO NOT START WRITING SCREEN CODE UNTIL A DIRECTION IS CHOSEN.

## Where things stand

The design canvas is at
https://claude.ai/code/artifact/7bb08e64-8980-40b6-a37f-ac23ff3454bc
and its working files are in .design/detail-screens/ (one .dc.html per
artboard, plus canvas.json). The seeded 2.5MB output is gitignored —
re-seed it with the `design` skill's seed-canvas.mjs, do not hand-edit.

Album detail has had SEVEN directions drawn. Three pages on the canvas:

  Bolder        I+H (two artboards), G, H, I     <- live options
  Artwork-first C (=Main.dc.html), D1, D2, E, and the two "today" refs
  First pass    A, B                             <- rejected, kept for reference

Rejected and why:
  A, B — "don't satisfy artwork first". Both demoted the artwork (A shrank
         it to a 96dp thumbnail, B blurred it into atmosphere).
  C    — built and run on a device. Verdict: "looks ok, but pretty
         generic."

Nothing has been chosen. G, H, I and I+H are all still open. The last
thing drawn was I+H, which is H's fixed-ground structure carrying I's
typography, joined by an accent seam that the play block straddles.

## The spike that exists

`spike/album-detail-c`, worktree at ../spike-album-c, commit c8a8e21.
Builds clean, ktlint passes, installed and screenshotted. NOT merged and
not intended to merge as-is.

It is still valuable whichever direction wins, because its DELETIONS are
common to all of them: the glass panel that slid over the art, its two
rounded lips, the blurred backdrop, the pill top bar, the accent-bordered
action bar, and the parallax with its content-padding arithmetic. It also
adds AlbumTrackRow (a no-thumbnail, track-number row local to albumdetail)
and three string resources. Rebuild on that branch rather than from main.

A worktree needs two gitignored files copied in before it will build:
local.properties and app/google-services.json. Both cost a build failure
to discover.

## What session 1 learned that is not obvious

1. THE LIBRARY HAS EMBEDDED ART ON ESSENTIALLY EVERY ALBUM. Session 1
   asserted the opposite early on, borrowing a claim from the Merge or
   Commit artifact instead of checking, and had to correct it. Do not
   design around missing artwork without looking first.

2. "TYPE NEVER SITS ON AN IMAGE" IS WHAT MADE C GENERIC. That rule was
   session 1's invention, not a project decision. It solved the legibility
   problem by retreating to the cover-title-tracklist template every music
   app uses. The real failure on the artist screen is type on a SOFT
   GRADIENT with no committed ground. Hard-edged opaque blocks over
   imagery are both legible and this app's own Metro idiom — G, H, I and
   I+H all rely on that.

3. ON A DETAIL SCREEN THE ROW SUBTITLE SHOWS WHAT DOES NOT VARY. Album
   detail repeats the artist on every row; artist detail repeats the
   artist in front of the album that does vary. The rule worth applying is
   "show what varies on this screen" — but note it changes SongItem, which
   seven screens render.

4. DROPPING ROW THUMBNAILS EXPOSED A DATA BUG. With the track number in
   the leading slot, a duplicated album's tracklist reads 2, 3, 11 instead
   of 1, 2, 3. Eleven identical covers hid that completely.

## Three defects found, none fixed

None is a design question; all want their own commit.

  - DUPLICATE ALBUMS. Seen three times: (G)I-DLE shows "I NEVER DIE" and
    "I TRUST" twice each, and Orelsan's "Civilisation" appears as a 1-song
    and a 3-song album. Counts disagree accordingly (a tile reading
    "26 songs · 10 albums" against a header reading "12 albums · 28
    songs"). Probably albumId grouping. THIS IS THE MOST IMPORTANT ONE —
    it makes the library look broken regardless of any restyle.
  - QUEUE SHEET IS NOT OPAQUE. Now Playing renders through it at high
    visibility and stays fixed while the list scrolls underneath.
    Confirmed persistent, not an animation frame.
  - EMPTY PLAYLIST DETAIL RENDERS NOTHING. No message, no icon, no
    action — just blank space under the header. PlaylistEmpty.dc.html on
    the canvas draws a proposal for it.

Also minor, found by comparing the C spike against its artboard: the strip
label lost its uppercase/.13em-tracked treatment in the build, because
MonoTabularNumerals does not uppercase and the plural string is lowercase.

## What is NOT done

Artist detail and Playlist detail have current-state captures and one
direction each drawn (E, and the empty state). Neither has been decided or
spiked. The Queue sheet, Now Playing and Settings have not been started.

## Screenshots from session 1

Absolute paths, still on disk (a new session gets a different scratchpad,
so these will not be under yours):

  ...\00169d59-502b-4358-901d-e038f63445f1\scratchpad\refine\
      album_detail_top.png, album_detail_scrolled.png,
      artist_detail_songs.png, artist_detail_albums.png,
      artist_detail_scrolled.png  <- the legibility evidence,
      playlist_detail_empty.png, queue_sheet.png, now_playing.png
  ...\00169d59-502b-4358-901d-e038f63445f1\scratchpad\spikeC\
      02_album_detail_C.png  <- Direction C running

Full prefix: C:\Users\ishim\AppData\Local\Temp\claude\C--Users-ishim-AndroidStudioProjects-SyncPlayer\

If they have been cleaned up, re-capture rather than working from memory
of them.
```

## Notes for the human

Session 1 ended with the decision still open because the honest answer to "which of these?" is
that the two questions I+H raises — how the two title sizes trade as the seam travels, and whether
the collapsing-header scroll can coexist with the player sheet's drag — **cannot be answered from a
drawing**. Both look fine static and either could feel cheap in the hand.

So the next move is either to pick one and spike it, or to spike I+H specifically to answer those
two questions and treat the result as the decision.

The state at handoff: library-restyle complete through Wave 6 (255 unit / 130 instrumented),
`main` at `288a9ba` plus the design-source commit, and one unmerged spike branch.
