**2026-12-28 — queue order, artist pictures and artist tiles.** Bugs from an outside review of the code and from three
reviews of the fix, each shown by a failing test first.

- **The saved queue could differ from the player's**, and a cold start then dropped the playing track, position,
  shuffle and repeat. Moving a song down saved two slots on one position, and a song whose file was gone was still
  counted. Every edit except adding at the end now saves the rows read off the player.
- **One rule now decides what comes back from disk** (`resumableQueue`), for the app, the widget and Android Auto. It
  leaves out songs that are gone without losing the place, and puts back in order what an older version saved wrongly.
  Opening the app keeps the saved rows of songs that are gone, because an SD card can bring them back. The next queue
  edit drops them, except adding at the end.
- **A restore now saves its place with the songs it restored.** The widget and Android Auto gave the player a shorter
  queue when a song was gone, but its index was saved next to the longer list, so the next start resumed an earlier
  song. The app saved 0:00 when the first song was the playing one.
- **Queue edits wait until the restore is finished.** "Play next" during it could save one song over the whole queue.
- **A song tapped before the app is connected to the player now plays.** Before, only its queue was saved.
- **Shuffle and repeat come back in the app** also when there is no place to resume, and on every start: the service
  saved them as off when the app restored the queue and nobody pressed play (`PlaybackStateSaver`).
- **A saved song list that names a song without a queue row is not used**, neither for the order nor for the place.
- **A widget or headset start plays also when saving fails**, on a full disk for example.
- **Artists without a Deezer picture were asked for on every launch**, and stored pictures waited a second each. "No
  match" is now remembered for a day. A failed request is not remembered, and keeps the picture from before.
- **An artist tile missed songs credited to a guest.** Its play button and the Artists tab's menu now match the track
  artist or the album artist, as the artist page does. So does its Pause button, which means that two tiles can show
  Pause at once.
- **"Play all" crashed on an artist tile without songs**, which a filter on the Songs tab can cause. It now does nothing.

Known, not changed: when an older version saved two songs on one position and another song is missing, the two can swap
when that song comes back.

The outside review said that Firestore allows 500 writes in a batch. That limit is gone:
https://docs.cloud.google.com/firestore/docs/release-notes. Its sync findings stay with the sync plan (#174).
