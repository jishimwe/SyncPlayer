#206, logging policy on a device

On the tablet: open Settings and tap "Sync now" twice quickly. The sync status must not show a failure. Then
`adb logcat -s SyncPlayer` must show no `E` line for it. After the next release, on the phone after a sync: no line of
`adb logcat -s SyncPlayer` holds an email address, a full uid or a song, artist or playlist name, apart from paths
inside exception messages.
