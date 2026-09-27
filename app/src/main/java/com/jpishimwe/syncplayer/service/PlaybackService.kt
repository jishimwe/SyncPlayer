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
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.jpishimwe.syncplayer.MainActivity
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import com.jpishimwe.syncplayer.data.ShuffleDealer
import com.jpishimwe.syncplayer.data.sync.SyncScheduler
import com.jpishimwe.syncplayer.ui.widget.NowPlayingWidgetUpdater
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logW
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject

// The widget's transports no longer arrive here as custom start-service actions. They go through
// the session, as a MediaController -- see WidgetActionCallbacks. The old
// startForegroundService(ACTION_PLAY_PAUSE) pattern crashed the app with
// ForegroundServiceDidNotStartInTimeException whenever the action did not end in a posted
// foreground notification (pausing, or a cold start with nothing to resume), and two such crashes
// had the system mark the process bad, after which every widget tap silently failed to start it at
// all. Media3 only keeps the foreground promise for intents it recognises, and ours were not
// among them. See widget-plan.md, W1.
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {
    @Inject lateinit var browseTree: MediaBrowseTree

    @Inject lateinit var savedSession: SavedPlaybackSessionReader

    @Inject lateinit var savedSessionWriter: SavedPlaybackSessionWriter

    @Inject lateinit var syncScheduler: SyncScheduler

    @Inject lateinit var playCountTracker: PlayCountTracker

    @Inject lateinit var shuffleDealer: ShuffleDealer

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaLibrarySession
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // #163: no dependencies to inject -- see its own KDoc for why it needs its own class rather
    // than an inline Player.Listener here.
    private val shuffleReshuffler by lazy { ShuffleReshuffler(shuffleDealer) }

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
                        savedSession = savedSession,
                        player = player,
                        serviceScope = serviceScope,
                    ),
                ).setSessionActivity(nowPlayingActivityIntent())
                .build()

        player.addListener(widgetListener)
        player.addListener(syncAfterPlaybackListener)
        // #163: turning shuffle back on reused the same ShuffleOrder as last time -- see
        // ShuffleReshuffler's KDoc.
        shuffleReshuffler.attach(player)
        // #131: the one place a play is counted, on the Player that lives exactly as long as
        // audio does -- see PlayCountTracker's KDoc.
        playCountTracker.attach(player, serviceScope)
        registerCallListener()

        // The single consumer that makes widgetUpdates serial: one update is fully applied before
        // the next is taken, and anything superseded while one was in flight has already been
        // conflated away.
        serviceScope.launch {
            // Identical snapshots are dropped rather than applied twice. One track change
            // fires two or three player callbacks (transition, then isPlaying, then the state
            // change) and they frequently describe the SAME state; the conflated channel only
            // collapses the ones still queued, so without this the duplicates each paid for a
            // full DataStore write and a recomposition of every declared size.
            var applied: WidgetSnapshot? = null
            for (snapshot in widgetUpdates) {
                if (snapshot == applied) continue
                applied = snapshot
                NowPlayingWidgetUpdater.update(
                    context = this@PlaybackService,
                    title = snapshot.title,
                    artist = snapshot.artist,
                    album = snapshot.album,
                    albumArtUri = snapshot.albumArtUri,
                    isPlaying = snapshot.isPlaying,
                    nextTitle = snapshot.nextTitle,
                )
            }
        }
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

    // Refreshes the widget, and records where playback has reached.
    //
    // The second job used to belong to PlayerRepositoryImpl alone, which only exists while the
    // app's UI does. Playback driven from the widget has no UI, so a widget skip was never written
    // down and the next restore rewound to whatever the app last saw (widget-plan.md, W2 follow-on;
    // measured on device 2026-09-15). Writing from here covers both cases -- when the app is also
    // open the two writers write the same values from the same player.
    private val widgetListener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateWidget()
                // On pause especially: this is the position a later cold resume starts from.
                persistPlaybackPosition()
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                updateWidget()
                persistPlaybackPosition()
            }

            // The three below exist for the NEXT band (round-2 canvas, F2). Up-next was picked
            // partly because it "rides an update the widget already sends", which is true of a
            // track change and false of everything else that changes what plays next: a queue
            // reorder or add (onTimelineChanged) and a shuffle or repeat toggle all move
            // nextMediaItemIndex without moving the current item, so the band would sit stale.
            //
            // They cost nothing in steady state -- all three are rare and user-initiated, and
            // widgetUpdates is CONFLATED, so a burst of them collapses to one recomposition.
            override fun onTimelineChanged(
                timeline: Timeline,
                reason: Int,
            ) {
                updateWidget()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                updateWidget()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                updateWidget()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    updateWidget()
                }
            }
        }

    private fun persistPlaybackPosition() {
        val queueIndex = player.currentMediaItemIndex
        val positionMs = player.currentPosition
        val repeatMode = player.repeatMode
        val shuffleEnabled = player.shuffleModeEnabled
        serviceScope.launch {
            savedSessionWriter.persist(queueIndex, positionMs, repeatMode, shuffleEnabled)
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

    /** Everything the widget draws, read off the player in one go so it cannot self-contradict. */
    private data class WidgetSnapshot(
        val title: String?,
        val artist: String?,
        val album: String?,
        val albumArtUri: String?,
        val isPlaying: Boolean,
        val nextTitle: String?,
    )

    // Conflated, and drained by exactly one consumer (see onCreate). Each update writes DataStore,
    // decodes album art and drives a full Glance recomposition, and this used to be a bare
    // serviceScope.launch per callback -- so a single track change started two or three of them at
    // once (onMediaItemTransition, then onIsPlayingChanged, then the state changes) with no
    // ordering between them, and whichever finished LAST won regardless of which was newest.
    //
    // That is the widget going stale: caught on device 2026-09-15 showing a Play glyph while the
    // session was PLAYING, which also makes the button lie -- the next tap pauses instead of
    // playing, which reads as "the transport did nothing". Conflating is the right shape here
    // because these are snapshots of one current state, not events: a superseded one has no value,
    // and dropping it is the point.
    private val widgetUpdates = Channel<WidgetSnapshot>(Channel.CONFLATED)

    private fun updateWidget() {
        val metadata = player.currentMediaItem?.mediaMetadata
        val title = metadata?.title?.toString()
        // Read on the player's own thread, in the same breath as the metadata: isPlaying used to be
        // read inside the coroutine, so it could describe a later moment than the title beside it.
        // nextMediaItemIndex already honours shuffle and repeat, so "what plays next" needs no
        // arithmetic of its own -- and it is read here, on the player's thread, in the same
        // breath as the title it will be shown beside.
        val nextTitle =
            player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let {
                player
                    .getMediaItemAt(it)
                    .mediaMetadata.title
                    ?.toString()
            }
        widgetUpdates.trySend(
            WidgetSnapshot(
                title = title,
                artist = metadata?.artist?.toString(),
                album = metadata?.albumTitle?.toString(),
                albumArtUri = metadata?.artworkUri?.toString(),
                isPlaying = player.isPlaying,
                nextTitle = nextTitle,
            ),
        )
    }

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    override fun onDestroy() {
        playCountTracker.detach()
        shuffleReshuffler.detach()
        unregisterCallListener()
        serviceScope.cancel()
        mediaSession.release()
        player.release()
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession =
        mediaSession
}
