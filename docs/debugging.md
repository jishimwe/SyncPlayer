---
type: guide
tags:
  - type/guide
---

# Debugging Guide

How to find out what went wrong, mostly in a release build. It describes what exists today. The rest of
[[logging-debugging-plan]] (an on-device diagnostic log with export, log labels, StrictMode) is planned,
not built.

## 1. Which build, which device

- **Phone**: signed release only. Read from it with `adb`; change nothing.
- **Tablet**: debug, or a local `assembleRelease`. Without the release key that one is debug-signed, so
  it installs over the debug build and keeps the data. Jobs go through `scripts/device-test.sh run`.
- **Check the installed build first**: `adb shell dumpsys package com.jpishimwe.syncplayer`. Look at
  `versionName`, and at `flags` for `DEBUGGABLE`.

What our own logger leaves in logcat (`adb logcat -s SyncPlayer`):

| Call | Debug | Release |
|---|---|---|
| `logD` | yes | **no**, stripped by R8 |
| `logI`, `logW`, `logE` | yes | yes. Each line carries its subsystem (`SYNC`, `AUTH`, …). The `package:Class:function:line` prefix is debug only |

Releases up to `v1.5.0-3` are older than this table: they strip `logW` too, so a skipped sync document says nothing there.
Logcat is still a ring buffer, so read it soon after the failure.

## 2. Where to look first

| Symptom | First look | Likely cause |
|---|---|---|
| The app closed | The crash stack (section 3), then de-obfuscate it (section 4) | A crash, or the system ended the process |
| Works in debug, fails in release | The same steps on a local `assembleRelease` on the tablet | R8 removed something found by reflection (`app/proguard-rules.pro`), or timing |
| Sync shows an error, or did not run | `SyncPlayer` in logcat, for `SYNC \| sync() failed`; then `dumpsys jobscheduler` | No network, signed out, or the worker was stopped |
| Something is missing after a sync | `SyncPlayer` in logcat, for `unreadable`: a cloud document was skipped | An older or damaged document |
| A widget tap does nothing | The events log, for `am_proc_bad` | The system refuses to start the app after crashes; opening it clears that |
| Headset or car buttons act on another app | `dumpsys media_session` | Another player, often Samsung Music, owns the active session |
| The music stopped | `SyncPlayer` in logcat, for `PLAYBACK` | The last line says why: a pause with its reason, a hold (a call), an error, or the end of the queue. If the last line is a `play`, the process probably ended, see `exit-info` below; endless loading writes nothing either |
| An empty list in the car | `SyncPlayer` in logcat, for `SESSION \| onGetChildren failed` and its stack | An exception while building the list |

## 3. Capture

| What | Command | Trap |
|---|---|---|
| A crash just now | `adb logcat -b crash -d` | Holds other apps' crashes too |
| A crash in the last days | `adb shell dumpsys dropbox --print data_app_crash` | The same |
| Why the process ended | `adb shell dumpsys activity exit-info com.jpishimwe.syncplayer` | A reason, not a stack |
| Sync jobs | `adb shell dumpsys jobscheduler`, then find the package | WorkManager delays a periodic job that is forced early. Test the path with "Sync now" |
| Widget | `adb logcat -b events -d`, for `am_crash` and `am_proc_bad` | No app log at all usually means the process never started |
| Media session | `adb shell dumpsys media_session` | For about 300 ms after a queue or shuffle change, a controller reports a provisional queue |
| Android Auto | The Desktop Head Unit, after `adb forward tcp:5277 tcp:5277`. Tags `SyncPlayer`, `MediaSessionStub`, `AudioFocus` | Audio focus bugs in the car do not show on the phone alone. See [[android-auto-fixes-plan]] |

Save only the lines about SyncPlayer.

## 4. De-obfuscate a release stack

R8 renames classes and functions. A frame looks like this, and the long id names the one mapping that
can read it:

```
at ga5.a(r8-map-id-03ec31be…:76)
```

Save the stack to a file, then, in Git Bash:

```bash
bash scripts/retrace.sh v1.5.0-1 trace.txt   # a published release
bash scripts/retrace.sh local trace.txt      # the last assembleRelease in this checkout
```

The result names `SyncOrchestrator.sync(SyncOrchestrator.kt:116)`. The script refuses a mapping whose id
differs from the trace's. It needs "Android SDK Command-line Tools (latest)" from the SDK Manager. A
release's mapping is downloaded once, to `~/.cache/syncplayer/mappings/`.

`local` reads the **last** build. To read a trace from an older local build, rebuild that commit.

### A release without a mapping

Releases up to v1.4.1-1 have no `mapping-<tag>.txt.gz`, nor does any later one until the step in
`docs/gates/206-release-mapping.md` is added to the release workflow. Their mapping is inside the
`.aab` file. Put it where the script looks, and use the script as usual:

```bash
tag=v1.4.1-1
mkdir -p ~/.cache/syncplayer/mappings
gh release download "$tag" --pattern '*.aab' --output "$tag.aab"
unzip -p "$tag.aab" BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map |
    gzip > ~/.cache/syncplayer/mappings/mapping-"$tag".txt.gz
```

Frames from v1.x releases up to v1.4.1-1 say `SourceFile` instead of a map id, so nothing can confirm the
match: make sure of the installed version first. In a build folder, use `mapping.txt`, never `mapping.prt`,
which is incomplete.

## 5. Check a release APK

```bash
bash scripts/check-release-apk.sh app/build/outputs/apk/release/app-release.apk app/build/outputs/mapping/release/mapping.txt
```

It fails if the APK and the mapping are from different builds, if stack traces do not carry the map id,
or if the text of three chosen `logD` calls reached the APK, or if the text of a chosen `logW` call did not. CI runs it after the R8 keep-rule gates. If it
says a marker is no longer in the sources, a log message was reworded: pick another in the script, from code
that release really runs.

## 6. Verify the fix

1. A unit test that fails on the old code.
2. The debug build on the tablet.
3. A local release build, if the change touches reflection, keep rules, workers or the widget.
4. The phone, after the next release.

## 7. Report it

Put in the issue: the version, the device, the steps, what you expected, and the **de-obfuscated** stack.

Remove first: the Google account's email and name, the Firebase uid, and lines from other apps. The uid
also appears in lines that the Firebase libraries print themselves, for example in
`users/<uid>/…` paths. Song titles and file paths can appear in error messages.
