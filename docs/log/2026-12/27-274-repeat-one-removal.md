**2026-12-27 — removing the playing song under Repeat One moves on.** It used to stop at the top of the queue, because
Media3 looks for what follows with Repeat One still on and finds the song that is going. The app now moves to the
following song first, in shuffled order when shuffle is on and past the rest of a selection, then removes the old one
(#274). Repeat One stays on, and the shuffled order is kept. With nothing after it, playback still ends there.
