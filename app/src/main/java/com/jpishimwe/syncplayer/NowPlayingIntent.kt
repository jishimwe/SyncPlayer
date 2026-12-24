package com.jpishimwe.syncplayer

import android.content.Intent

/**
 * Whether [intent] is a fresh request to open Now Playing.
 *
 * The Activity keeps its launch intent, so a rotation, a process-death restore and a relaunch from
 * Recents all hand the widget's extra back. None of them is the user tapping the widget again (#165).
 */
internal fun shouldOpenNowPlaying(
    intent: Intent?,
    isRestoring: Boolean,
): Boolean {
    if (intent == null || isRestoring) return false
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
    return intent.getBooleanExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, false)
}
