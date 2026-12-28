**2026-12-28 — queue order, artist pictures and artist tiles.** Three bugs from an outside review of the code, each
shown by a failing test first.

- **Moving a song down the queue saved a wrong order.** Two slots shared a position, so a cold start dropped the
  playing track, position, shuffle and repeat. A reorder now saves the same list move the player makes, numbered again.
- **Artists without a Deezer picture were asked for on every launch**, and stored pictures waited a second each. "No
  match" is now remembered for a day. A failed request is not remembered, and keeps the picture from before.
- **An artist tile missed songs credited to a guest**, and "Various Artists" could have none. Its play button and its
  menu now match the track artist or the album artist, as the artist page does.

The same review said that Firestore allows 500 writes in a batch. That limit is gone:
https://docs.cloud.google.com/firestore/docs/release-notes. Its sync findings stay with the sync plan (#174).
