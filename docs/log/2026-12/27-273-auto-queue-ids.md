**2026-12-27 — a queue from Android Auto can be edited in the app.** Tapping a song in the car queues its whole album,
but those songs had no queue id and were never saved, so removing or moving them in the app did nothing. The service now
gives each song an id and saves the queue before it plays, as the app does for its own (#273). The car's album therefore
replaces the saved queue, and is what a later start resumes. If the save fails, the music still plays.
