#206, playback lines on a device

With the next release, and `adb logcat -s SyncPlayer` running. On the phone or the tablet: start a song, then start
music in another app (`pause: audio focus loss`), unplug or disconnect the headphones while playing (`pause: audio
becoming noisy`), and let a call or an alarm interrupt (`on hold: short audio focus loss`, then `hold over`). Let a short
queue run out (`end of the queue`), then start another album (`play again`). Each event is one `PLAYBACK` line, and skipping through songs writes none. Then
browse and play from Android Auto, or the Desktop Head Unit: no `SESSION … failed` line, and no line with a song, artist
or playlist name.
