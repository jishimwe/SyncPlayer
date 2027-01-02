package com.jpishimwe.syncplayer.util

import android.util.Log
import com.jpishimwe.syncplayer.BuildConfig

private const val APP_TAG = "SyncPlayer"
private const val BASE_PKG = "com.jpishimwe.syncplayer"

/** The part of the app a line is about. The Android tag stays `SyncPlayer` for all of them. */
enum class LogTag { SYNC, AUTH, PLAYBACK, SESSION, WIDGET, LIBRARY, IMAGES, M3U, APP }

/** Developer trace, stripped from release builds. The only call that may name library content. */
fun logD(
    msg: String,
    tag: String? = null,
) {
    if (BuildConfig.DEBUG) Log.d(APP_TAG, format(msg, tag))
}

/** One line per milestone. Kept in release: no names, paths, email or full uid. */
fun logI(
    tag: LogTag,
    msg: String,
) {
    Log.i(APP_TAG, format(msg, tag.name))
}

/** Something was wrong and the app carried on degraded. Kept in release, same rules as [logI]. */
fun logW(
    tag: LogTag,
    msg: String,
    throwable: Throwable? = null,
) {
    Log.w(APP_TAG, format(msg, tag.name), throwable)
}

/** An operation the user or a schedule asked for failed. Kept in release, same rules as [logI]. */
fun logE(
    tag: LogTag,
    msg: String,
    throwable: Throwable? = null,
) {
    Log.e(APP_TAG, format(msg, tag.name), throwable)
}

private val userPath = Regex("users/[^/\\s]+")
private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

/** A second line of defence: account ids in Firestore paths, and email addresses. */
internal fun redact(text: String): String =
    text.replace(userPath, "users/***").replace(email, "***@***")

private fun format(
    msg: String,
    tag: String?,
): String = formatLine(msg, tag, caller = if (BuildConfig.DEBUG) callerInfo() else null)

/** [caller] is for debug builds: R8 renames the classes it would name in a release. */
internal fun formatLine(
    msg: String,
    tag: String?,
    caller: String?,
): String = listOfNotNull(caller, tag, redact(msg)).joinToString(" | ")

private fun callerInfo(): String {
    val frame =
        Thread.currentThread().stackTrace.firstOrNull {
            it.className.startsWith(BASE_PKG) &&
                !it.className.startsWith("$BASE_PKG.util.LoggerKt")
        } ?: return "unknown"

    val relPkg =
        frame.className
            .substringBeforeLast(".")
            .removePrefix("$BASE_PKG.")
            .ifEmpty { "<root>" }
    val cls = frame.className.substringAfterLast(".")
    val fn = frame.methodName
    val line = frame.lineNumber

    return "$relPkg:$cls:$fn:$line"
}
