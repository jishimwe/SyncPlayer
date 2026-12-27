**2026-12-25 — the queue opened from Now Playing works like the other one (#232).** Play next, Add to playlist and
Remove did nothing there, because `NowPlayingScreenContent` never passed them to `QueueSheet` and their defaults
were empty. They are passed now, and the three have no default any more, so forgetting one no longer compiles.

<!-- order: 24 -->
