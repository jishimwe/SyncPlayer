#206, logging policy on a device

After the next release, not before: on 2027-01-02 the tablet held the `v1.5.0-3` release, and a local build is signed
with another key, so it would not install without wiping the data. With the new release on the tablet: open Settings and
tap "Sync now" twice quickly. The sync status must not show a failure, and `adb logcat -s SyncPlayer` must show no `E`
line for it. On the phone after a sync: no line of `adb logcat -s SyncPlayer` holds an email address, a full uid or a
song, artist or playlist name, apart from paths inside exception messages.
