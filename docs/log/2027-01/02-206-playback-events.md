**2027-01-02 — a release says why the music stopped (#206).** `PlaybackEventLogger` writes one line when playback starts,
pauses, is put on hold, ends, stops or fails, with the reason and the song's id. An exception behind an empty list in
the car, and a background worker that throws or cannot be created, now reach our own log too. No line of ours holds a
song, artist or playlist name. This is the playback half of phase 3 of the logging plan; the sync half waits for the
maintainer.
