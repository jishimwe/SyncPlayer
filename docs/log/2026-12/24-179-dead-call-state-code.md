**2026-12-24 — dead call-state code removed (#179).** `READ_PHONE_STATE`, the call listener that never ran
and the unused `AudioFocusHandler` are gone; ExoPlayer's own audio focus is unchanged. `PlaybackService`
drops to 284 lines. Owed: a real phone call on the phone, ideally also over car Bluetooth.

<!-- order: 12 -->
