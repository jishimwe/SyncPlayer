---
type: plan
feature: logger
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/logger
---

# Logger Rewrite Plan

## Context

The previous logger used two incompatible dispatch patterns (receiver extensions + explicit-tag overloads), required callers to manage their own TAG strings, and had latent call-site bugs (the two explicit-tag sites in `BlurredBackground` and `NowPlayingWidget` would compile but produce wrong output with the new signature). This rewrite replaces the whole thing with a single, uniform API: stack-inspected caller info as context, fixed `"SyncPlayer"` TAG for logcat filtering, and an optional label for grouping related logs.

---

## Output Format

```
D/SyncPlayer: data.sync:SyncOrchestrator:sync:64 | sync() starting
D/SyncPlayer: data.sync:SyncOrchestrator:sync:64 | auth | sync() starting
```

- **Android TAG**: always `"SyncPlayer"` → filter all app logs with `adb logcat -s SyncPlayer`
- **Caller prefix**: `relativePackage:ClassName:functionName:lineNumber` — derived at runtime from the call stack, zero boilerplate at call sites
- **Optional label**: second segment when `tag` is provided, useful for grouping (e.g. `tag = "cache"`, `tag = "auth"`)
- **Message**: final segment

---

## API

```kotlin
fun logD(msg: String, tag: String? = null)
fun logW(msg: String, tag: String? = null)
fun logE(msg: String, throwable: Throwable? = null, tag: String? = null)
```

All three are **plain top-level functions** — no `Any.` receiver, works identically in class methods, objects, lambdas, and top-level composables.

- `logD` / `logW` — stripped in release via `BuildConfig.DEBUG`
- `logE` — always logs (errors are actionable in production)

---

## Implementation

### `util/Logger.kt` — full rewrite

```kotlin
package com.jpishimwe.syncplayer.util

import android.util.Log
import com.jpishimwe.syncplayer.BuildConfig

private const val APP_TAG = "SyncPlayer"
private const val BASE_PKG = "com.jpishimwe.syncplayer"

fun logD(msg: String, tag: String? = null) {
    if (BuildConfig.DEBUG) Log.d(APP_TAG, format(msg, tag))
}

fun logW(msg: String, tag: String? = null) {
    if (BuildConfig.DEBUG) Log.w(APP_TAG, format(msg, tag))
}

fun logE(msg: String, throwable: Throwable? = null, tag: String? = null) {
    Log.e(APP_TAG, format(msg, tag), throwable)
}

private fun format(msg: String, tag: String?): String {
    val caller = callerInfo()
    return if (tag != null) "$caller | $tag | $msg" else "$caller | $msg"
}

private fun callerInfo(): String {
    val frame = Thread.currentThread().stackTrace.firstOrNull {
        it.className.startsWith(BASE_PKG) &&
        !it.className.startsWith("$BASE_PKG.util.LoggerKt")
    } ?: return "unknown"

    val relPkg = frame.className
        .substringBeforeLast(".")
        .removePrefix("$BASE_PKG.")
        .ifEmpty { "<root>" }
    val cls  = frame.className.substringAfterLast(".")
    val fn   = frame.methodName
    val line = frame.lineNumber

    return "$relPkg:$cls:$fn:$line"
}
```

---

## Call Site Changes

38 call sites across 9 files. **Only 2 need editing** — the ones that used the old explicit-tag signature. All others (`logD("msg")`, `logE("msg", e)`) are already compatible with the new API.

### 1. `ui/effect/BlurredBackground.kt:194`

Old (first arg treated as TAG — wrong in new API):
```kotlin
logD("BlurredBackground", "screenshot=${...}")
```
New:
```kotlin
logD("screenshot=${...}")
```
Caller info auto-identifies this as `BlurredBackground`; explicit tag is redundant.

### 2. `ui/widget/NowPlayingWidget.kt:407`

Old (three-arg form: tag, msg, throwable):
```kotlin
logE("NowPlayingWidget", "Failed to load album art", e)
```
New:
```kotlin
logE("Failed to load album art", e)
```

---

## Files to Modify

| File | Change |
|------|--------|
| `util/Logger.kt` | Full rewrite |
| `ui/effect/BlurredBackground.kt` | Line 194: drop explicit tag arg |
| `ui/widget/NowPlayingWidget.kt` | Line 407: fix arg order |

**No changes required** in: `PlayerRepositoryImpl`, `ArtistImageService`, `AuthRepositoryImpl`, `SyncOrchestrator`, `SyncRepositoryImpl`, `PlaybackService`, `NowPlayingWidgetUpdater`.

---

## Verification

```bash
.\gradlew.bat assembleDebug
```

Then on device:
```bash
adb logcat -s SyncPlayer
```

Expected output:
```
D/SyncPlayer: data.sync:SyncOrchestrator:sync:64 | sync() starting for userId=abc
D/SyncPlayer: data.sync:SyncOrchestrator:pull:126 | pull(): starting for userId=abc
E/SyncPlayer: data.sync:SyncOrchestrator:sync:76 | sync() failed
```