**2026-12-27 — removing a queue selection is one change.** Select mode removed songs one at a time, rewriting the whole
saved queue for each, so emptying a long queue took minutes and closing the app part way left the rest. It now reads
and writes the queue once, with one player call per run of neighbouring songs, and the playing song goes last so that
playback moves once (#239). Removing the playing song with shuffle on still deals a new order, as before. A large Play
next still writes once per song.
