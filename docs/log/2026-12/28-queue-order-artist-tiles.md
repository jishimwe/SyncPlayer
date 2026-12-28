**2026-12-28 — queue order, artist pictures and artist tiles.** Bugs from an outside review of the code and from the
review of the fix, each shown by a failing test first.

- **The saved queue could differ from the player's**, and a cold start then dropped the playing track, position,
  shuffle and repeat. Moving a song down saved two slots on one position, and a song whose file was gone was still
  counted. Every edit except adding at the end now saves the rows read off the player.
- **One rule now decides what comes back from disk** (`resumableQueue`), for the app, the widget and Android Auto. It
  leaves out songs that are gone without losing the place, and puts back in order what an older version saved wrongly.
- **Artists without a Deezer picture were asked for on every launch**, and stored pictures waited a second each. "No
  match" is now remembered for a day. A failed request is not remembered, and keeps the picture from before.
- **An artist tile missed songs credited to a guest.** Its play button and the Artists tab's menu now match the track
  artist or the album artist, as the artist page does. So does its Pause button, which means that two tiles can show
  Pause at once.
- **"Play all" crashed on an artist tile without songs**, which a filter on the Songs tab can cause. It now does nothing.

The same review said that Firestore allows 500 writes in a batch. That limit is gone:
https://docs.cloud.google.com/firestore/docs/release-notes. Its sync findings stay with the sync plan (#174).
