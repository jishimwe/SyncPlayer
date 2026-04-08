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
D/SyncPlayer: data.sync:SyncOrchestrator:sync:64 | sync() starting for userId=abc
D/SyncPlayer: data.sync:SyncOrchestrator:sync:64 | auth | sync() starting for userId=abc
E/SyncPlayer: data.sync:SyncOrchestrator:sync:76 | sync() failed
```

**Segments:**
- `relativePackage:ClassName:methodName:lineNumber` — auto-derived from call stack, no caller involvement
- `tag` — optional second segment, supplied by caller for grouping related logs
- `message` — the log message

**Android TAG:** always `"SyncPlayer"`. Filter all app logs: `adb logcat -s SyncPlayer`.

## API

```kotlin
fun logD(msg: String, tag: String? = null)          // debug — release-stripped
fun logW(msg: String, tag: String? = null)          // warning — release-stripped
fun logE(msg: String, throwable: Throwable? = null, tag: String? = null)  // error — always logged
```

All three are plain top-level functions in `com.jpishimwe.syncplayer.util`. No receiver, no TAG constant, no companion object — works identically in class methods, companion objects, Kotlin `object`s, lambdas, and top-level composables.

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

`logD` and `logW` are gated by `BuildConfig.DEBUG` — they compile to a no-op in release builds. `logE` always fires since errors are production-relevant.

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

- **Stack inspection has a small runtime cost** per log call (~microseconds). Acceptable for debug-only `logD`/`logW`. `logE` pays the cost in both builds, but error paths are rare.
- **Inline/inlined functions** may shift line numbers slightly. Not a concern at current usage.
- **Obfuscated release builds**: `logE` (which always fires) will show obfuscated class/method names if R8 full-mode is enabled. Add a keep rule for error call sites if readable stack traces are needed in production.
