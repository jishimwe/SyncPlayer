package com.jpishimwe.syncplayer.service

import android.app.PendingIntent
import android.content.Intent
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.jpishimwe.syncplayer.MainActivity
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.sync.SyncScheduler
import com.jpishimwe.syncplayer.model.toMediaItem
import com.jpishimwe.syncplayer.ui.widget.NowPlayingWidgetUpdater
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logW
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject

@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {
    companion object {
        const val ACTION_PLAY_PAUSE = "com.jpishimwe.syncplayer.ACTION_PLAY_PAUSE"
        const val ACTION_SKIP_NEXT = "com.jpishimwe.syncplayer.ACTION_SKIP_NEXT"
        const val ACTION_SKIP_PREVIOUS = "com.jpishimwe.syncplayer.ACTION_SKIP_PREVIOUS"
    }

    @Inject lateinit var browseTree: MediaBrowseTree

    @Inject lateinit var queueDao: QueueDao

    @Inject lateinit var songRepository: SongRepository

    @Inject lateinit var syncScheduler: SyncScheduler

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaLibrarySession
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Call interruption: track whether we paused due to a call so we can resume.
    private var pausedForCall = false

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        player =
            ExoPlayer
                .Builder(this)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true, // ExoPlayer manages audio focus
                ).build()

        player.setHandleAudioBecomingNoisy(true)

        mediaSession =
            MediaLibrarySession
                .Builder(
                    this,
                    player,
                    PlaybackLibrarySessionCallback(
                        browseTree = browseTree,
                        queueDao = queueDao,
                        songRepository = songRepository,
                        player = player,
                        serviceScope = serviceScope,
                    ),
                ).setSessionActivity(nowPlayingActivityIntent())
                .build()

        player.addListener(widgetListener)
        player.addListener(syncAfterPlaybackListener)
        registerCallListener()
    }

    // Tapping the media notification opens Now Playing, matching the widget body.
    private fun nowPlayingActivityIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, true)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    // PlaybackLibrarySessionCallback (Android Auto browse/search/resumption) lives in its own
    // file (issue #37); constructed in onCreate() once `player` is built, see there.

    // ─── Issue 3 fix: call interruption ──────────────────────────────────────

    // Car head units may send AUDIOFOCUS_LOSS (not AUDIOFOCUS_LOSS_TRANSIENT)
    // during phone calls, which means ExoPlayer won't auto-resume after the call.
    // We listen to phone state directly as a safety net.
    private var telephonyCallback: TelephonyCallback? = null

    @RequiresApi(31)
    private inner class CallStateCallback :
        TelephonyCallback(),
        TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            when (state) {
                TelephonyManager.CALL_STATE_RINGING,
                TelephonyManager.CALL_STATE_OFFHOOK,
                -> {
                    if (player.isPlaying) {
                        pausedForCall = true
                        player.pause()
                        logD("Call started — pausing playback")
                    }
                }
                TelephonyManager.CALL_STATE_IDLE -> {
                    if (pausedForCall) {
                        pausedForCall = false
                        player.play()
                        logD("Call ended — resuming playback")
                    }
                }
            }
        }
    }

    private fun registerCallListener() {
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            logW("READ_PHONE_STATE not granted — skipping call listener")
            return
        }
        val telephonyManager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        val callback = CallStateCallback()
        telephonyCallback = callback
        telephonyManager.registerTelephonyCallback(
            Executors.newSingleThreadExecutor(),
            callback,
        )
    }

    private fun unregisterCallListener() {
        val telephonyManager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        telephonyCallback?.let { telephonyManager.unregisterTelephonyCallback(it) }
        telephonyCallback = null
    }

    // ─── Widget ───────────────────────────────────────────────────────────────

    private val widgetListener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateWidget()
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                updateWidget()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    updateWidget()
                }
            }
        }

    // ─── Background sync (#94) ───────────────────────────────────────────────

    // Unique-work KEEP on syncAfterPlayback() plus its pending-changes guard debounce a
    // pause/resume flurry into at most one queued job.
    private val syncAfterPlaybackListener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) syncScheduler.syncAfterPlayback()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) syncScheduler.syncAfterPlayback()
            }
        }

    private fun updateWidget() {
        val currentItem = player.currentMediaItem
        val metadata = currentItem?.mediaMetadata
        serviceScope.launch {
            NowPlayingWidgetUpdater.update(
                context = this@PlaybackService,
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                album = metadata?.albumTitle?.toString(),
                albumArtUri = metadata?.artworkUri?.toString(),
                isPlaying = player.isPlaying,
            )
        }
    }

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                when {
                    player.isPlaying -> {
                        player.pause()
                        logD("Widget: paused")
                    }
                    player.mediaItemCount > 0 -> {
                        player.play()
                        logD("Widget: resumed")
                    }
                    else -> {
                        // Cold start from widget — restore saved queue then play
                        serviceScope.launch { restoreQueueAndPlay() }
                    }
                }
            }
            ACTION_SKIP_NEXT -> {
                if (player.mediaItemCount > 0) {
                    player.seekToNext()
                    player.play()
                    logD("Widget: skip next")
                } else {
                    serviceScope.launch { restoreQueueAndPlay() }
                }
            }
            ACTION_SKIP_PREVIOUS -> {
                if (player.mediaItemCount > 0) {
                    player.seekToPrevious()
                    player.play()
                    logD("Widget: skip previous")
                } else {
                    serviceScope.launch { restoreQueueAndPlay() }
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private suspend fun restoreQueueAndPlay() {
        val queue = queueDao.getQueue()
        if (queue.isEmpty()) {
            logD("Widget: cold start — no saved queue, nothing to play")
            return
        }
        val songIds = queue.map { it.songId }
        val songs = songRepository.getSongsByIds(songIds).first()
        val songMap = songs.associateBy { it.id }
        val items =
            queue
                .sortedBy { it.position }
                .mapNotNull { entity -> songMap[entity.songId]?.toMediaItem(entity.id) }
        if (items.isEmpty()) {
            logD("Widget: cold start — queue songs not found in library")
            return
        }
        player.setMediaItems(items)
        player.prepare()
        player.play()
        logD("Widget: cold start — restored ${items.size} items and started playback")
    }

    override fun onDestroy() {
        unregisterCallListener()
        serviceScope.cancel()
        mediaSession.release()
        player.release()
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession =
        mediaSession
}
