---
type: design
feature: logger
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/logger
---

# Logger — Design

## What Was Built

A zero-boilerplate logger utility in `util/Logger.kt` that auto-derives caller context from the call stack and outputs structured log lines filterable by a single fixed Android TAG.

## Output Format

```
D/SyncPlayer: data.sync:SyncOrchestrator:syncOnce:127 | sync() starting for userId=a1b2, lastSyncTime=0
W/SyncPlayer: data.sync:UnreadableDocuments:report:21 | SYNC | aliases: 2 unreadable, first 3f9a…_device
E/SyncPlayer: SYNC | sync() failed                                   (release: no caller)
```

**Segments:**
- `relativePackage:ClassName:methodName:lineNumber`: from the call stack, in debug builds only. R8 renames the
  classes, so in a release it would name nothing
- subsystem: the required `LogTag` of `logI`, `logW` and `logE` (optional free text for `logD`)
- `message`, passed through `redact()`

**Android TAG:** always `"SyncPlayer"`. Filter all app logs: `adb logcat -s SyncPlayer`.

## API

```kotlin
fun logD(msg: String, tag: String? = null)                          // stripped from release
fun logI(tag: LogTag, msg: String)                                  // kept
fun logW(tag: LogTag, msg: String, throwable: Throwable? = null)    // kept
fun logE(tag: LogTag, msg: String, throwable: Throwable? = null)    // kept
```

When to use which, and what may never be logged, is in [[style-guide]]. `redact()` masks `users/<id>` and email
addresses in every message. It does not reach the throwable's own text, and it cannot recognise a name.

## Implementation Notes

### Stack inspection

`callerInfo()` scans `Thread.currentThread().stackTrace` for the first frame that:
1. Starts with `com.jpishimwe.syncplayer` (stays inside the app)
2. Does NOT start with `com.jpishimwe.syncplayer.util.LoggerKt` (skips Logger's own frames)

The generated Kotlin class for top-level functions in `Logger.kt` is `LoggerKt`, so the filter correctly skips past it to the actual call site.

### Package segment

`frame.className` is the fully-qualified JVM class name (e.g. `com.jpishimwe.syncplayer.data.sync.SyncOrchestrator`). The relative package is extracted by:

```kotlin
frame.className
    .substringBeforeLast(".")           // strip class name
    .removePrefix("$BASE_PKG.")         // strip base package
    .ifEmpty { "<root>" }               // guard for top-level in base package
```

### Kotlin anonymous/lambda classes

Lambda frames show class names like `SyncOrchestrator$sync$1`. These are handled naturally:
- `substringAfterLast(".")` → `SyncOrchestrator$sync$1` (still informative)
- `substringBeforeLast(".")` → correct package segment

### Release build behaviour

`logD` is gated by `BuildConfig.DEBUG`, so it compiles to a no-op in release builds and R8 drops its text.
`logI`, `logW` and `logE` are kept. `scripts/check-release-apk.sh` checks the first half on a release APK.

`BuildConfig` generation must be enabled in `app/build.gradle.kts`:
```kotlin
buildFeatures {
    buildConfig = true  // required — disabled by default in AGP 8+
}
```
This was added as part of this feature.

## Files Changed

| File | Change |
|------|--------|
| `util/Logger.kt` | Full rewrite — stack-inspected caller context, fixed TAG, optional label |
| `ui/effect/BlurredBackground.kt` | Removed stale explicit-tag first arg from `logD` call |
| `ui/widget/NowPlayingWidget.kt` | Fixed arg order in `logE` call (was: tag, msg, throwable → now: msg, throwable) |
| `app/build.gradle.kts` | Added `buildConfig = true` to `buildFeatures` block |

**38 other call sites across 7 files** — no changes required; existing `logD("msg")` / `logE("msg", e)` calls are forward-compatible with the new signature.

## No New Dependencies

The logger uses only `android.util.Log` (platform) and `BuildConfig` (generated). No external library was added.

## Known Constraints

- **Release traces are obfuscated.** `scripts/retrace.sh` restores them; see [[debugging]].
- **Nothing is saved to a file yet.** Logcat is a ring buffer. That is phase 4 of [[logging-debugging-plan]].
