package com.jpishimwe.syncplayer.util

import android.util.Log
import com.jpishimwe.syncplayer.BuildConfig

private const val APP_TAG = "SyncPlayer"
private const val BASE_PKG = "com.jpishimwe.syncplayer"

fun logD(
    msg: String,
    tag: String? = null,
) {
    if (BuildConfig.DEBUG) Log.d(APP_TAG, format(msg, tag))
}

fun logW(
    msg: String,
    tag: String? = null,
) {
    if (BuildConfig.DEBUG) Log.w(APP_TAG, format(msg, tag))
}

fun logE(
    msg: String,
    throwable: Throwable? = null,
    tag: String? = null,
) {
    Log.e(APP_TAG, format(msg, tag), throwable)
}

private fun format(
    msg: String,
    tag: String?,
): String {
    val caller = callerInfo()
    return if (tag != null) "$caller | $tag | $msg" else "$caller | $msg"
}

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
