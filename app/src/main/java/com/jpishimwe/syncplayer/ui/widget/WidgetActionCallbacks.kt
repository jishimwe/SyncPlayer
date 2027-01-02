package com.jpishimwe.syncplayer.ui.widget

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.jpishimwe.syncplayer.service.PlaybackService
import com.jpishimwe.syncplayer.service.WidgetPlaybackCommands
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext

// The widget's transports drive playback through a MediaController on PlaybackService's session,
// not through startForegroundService with custom action strings.
//
// The old way crashed the app. startForegroundService promises the system that the service will
// call startForeground() within a few seconds, and Media3 only keeps that promise for intents it
// recognises -- ACTION_MEDIA_BUTTON and its own ACTION_CUSTOM (MediaSessionService.onStartCommand,
// 1.11.0). Our three constants were neither, so any tap that did not end in a posted foreground
// notification -- pausing, or a cold start with nothing to resume -- ended in
// ForegroundServiceDidNotStartInTimeException naming this file. Two of those and the system marks
// the process bad, after which every later tap dies as "startProcessLocked failed" and the widget
// is inert until the app is opened by hand. That is widget-plan.md W1, measured 2026-09-15.
//
// Binding carries no such promise: MediaController's connection is an ordinary bindService with
// BIND_AUTO_CREATE, which is allowed from the background and starts the service if it is not
// running. Media3 then promotes the service to the foreground itself once playback actually
// starts, from inside the service where it is allowed to -- and catches the refusal if it is not.

/**
 * Connects a short-lived [MediaController] to [PlaybackService], runs [block], and releases it.
 *
 * On the main thread throughout: a [MediaController] must be built and released on the same
 * [android.os.Looper], and every [androidx.media3.common.Player] call it makes belongs there too.
 *
 * Failures are logged rather than thrown -- this runs inside a broadcast receiver, where an escaped
 * exception is an app crash for a button press.
 */
private suspend fun withPlaybackController(
    context: Context,
    block: suspend (MediaController) -> Unit,
) = withContext(Dispatchers.Main) {
    // applicationContext, not the Context handed to onAction: a Glance ActionCallback runs inside
    // a BroadcastReceiver, whose Context is a ReceiverRestrictedContext that throws
    // ReceiverCallNotAllowedException ("BroadcastReceiver components are not allowed to bind to
    // services") the moment MediaController tries to connect.
    val appContext = context.applicationContext
    val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    var controller: MediaController? = null
    try {
        controller = MediaController.Builder(appContext, token).buildAsync().await()
        block(controller)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logE(LogTag.WIDGET, "Widget transport failed", e)
    } finally {
        controller?.release()
    }
}

/**
 * Sends one [WidgetPlaybackCommands] action and **waits for it**, so the session has finished
 * acting -- including calling `play()` -- before the controller is released. Releasing first
 * unbinds the only client while the service may still be idle, and Media3 then tears the session
 * down before playback ever starts; measured on device as a session destroyed ~20ms after connect.
 */
private suspend fun send(
    context: Context,
    action: String,
) = withPlaybackController(context) { controller ->
    val result =
        controller.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), Bundle.EMPTY).await()
    // A refused command is a wiring bug, not a user-visible failure, and it is otherwise silent:
    // sendCustomCommand resolves with an error result rather than throwing.
    if (result.resultCode != SessionResult.RESULT_SUCCESS) {
        logE(LogTag.WIDGET, "Widget command $action refused: ${result.resultCode}")
    }
}

class PlayPauseCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) = send(context, WidgetPlaybackCommands.PLAY_PAUSE)
}

class SkipNextCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) = send(context, WidgetPlaybackCommands.SKIP_NEXT)
}

class SkipPreviousCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) = send(context, WidgetPlaybackCommands.SKIP_PREVIOUS)
}
