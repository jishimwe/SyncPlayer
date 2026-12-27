**2026-12-27 — playlist rows name their playlist to screen readers.** The play and options buttons on the Playlists tab
read "Play %1$s" and "Options for %1$s", because `PlaylistItem.kt` left out the name, and pause said only "Pause
playlist". All three now name the playlist (#264). `PlaylistItemTest` failed on the old code and passes with the fix;
nobody has listened with TalkBack. The PR was merged about 3 minutes before its `instrumented.yml` run ended, which
passed.

<!-- order: 34 -->
