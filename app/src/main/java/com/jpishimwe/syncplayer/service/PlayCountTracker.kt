package com.jpishimwe.syncplayer.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.SongPlayRecorder
import com.jpishimwe.syncplayer.di.ApplicationScope
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logW
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The threshold rule for counting a play, and the small state machine that applies it once per
 * played item.
 *
 * `threshold(durationMs) = min(150s, 70% of durationMs)`, unless the duration isn't known yet (or
 * is non-positive), in which case there is no threshold to cross -- `null` means "never" for that
 * tick.
 *
 * [State.armed] tracks "this item was observed below the threshold at some point"; a count only
 * fires the first time the position is seen at or past the threshold *while armed*. That is what
 * makes a restore that lands past the threshold (see `restoreSavedSession()` in
 * `PlayerRepositoryImpl`) a no-count: it never observed the item below the threshold, so it is
 * never armed.
 */
object PlayCountPolicy {
    /** Neither armed nor counted -- the state before any item has ever been observed. */
    val INITIAL = State(armed = false, counted = false)

    data class State(
        val armed: Boolean,
        val counted: Boolean,
    )

    /** `null` means the duration is unknown (or non-positive) -- this item never counts. */
    fun threshold(durationMs: Long): Long? =
        if (durationMs <= 0) null else minOf(150_000L, durationMs * 70 / 100)

    /**
     * The state to seed right after landing on an item -- an ordinary track start, a repeat-one
     * loop, or a restore/resume at an arbitrary position. Keying this off the transition *event*
     * (not off whether the media id changed) is what makes repeat-one count every loop and a
     * duplicate queue row count on its own turn, instead of being silently ignored because the id
     * looks unchanged.
     *
     * An unknown duration leaves the item un-armed: a restored item transitions before the player
     * has loaded it, possibly already past its threshold (#207). [step] arms it on the first tick
     * that sees it below the threshold, so an ordinary start loses nothing.
     */
    fun onTransition(
        position: Long,
        durationMs: Long,
    ): State {
        val threshold = threshold(durationMs)
        val armed = threshold != null && position < threshold
        return State(armed = armed, counted = false)
    }

    /**
     * One 500ms tick. Returns the next [State] and whether this tick should count a play.
     *
     * A position below the threshold arms the item (so a later crossing counts). A position at or
     * past the threshold counts once -- only if the item was armed and hasn't counted yet -- and
     * leaves [State.counted] set so further ticks (including a seek back below the threshold and
     * then forward again) don't recount the same item.
     */
    fun step(
        state: State,
        position: Long,
        durationMs: Long,
    ): Pair<State, Boolean> {
        val threshold = threshold(durationMs) ?: return state to false
        return when {
            position < threshold -> state.copy(armed = true) to false
            state.armed && !state.counted -> state.copy(counted = true) to true
            else -> state to false
        }
    }
}

/**
 * Counts a play where playback actually happens -- the service's [Player] -- instead of where the
 * UI is. See `docs/features/daily-driver/play-count-in-service-plan.md` (#131).
 *
 * #134 / G4 made `PlayerRepositoryImpl`'s position tick single-owned, but that tick still dies
 * with the Activity that owns it. This tracker is attached to the same [Player] the service's
 * notification and session already hang off, so it lives -- and counts -- for exactly as long as
 * audio actually plays: with or without an Activity, from Android Auto, a Bluetooth button, the
 * widget's cold-start resume, or the app itself. `PlayerRepositoryImpl` no longer counts anything;
 * this is the one writer.
 *
 * Polling runs on [tickScope] (the service's `serviceScope`, i.e. the player's own `Main` looper),
 * so every read of [Player.currentPosition] / [Player.duration] is on the right thread. The write
 * itself goes to [writeScope] (`@ApplicationScope`), so a count taken just before [tickScope] is
 * cancelled (the service tearing down) is not cut off mid-write.
 */
class PlayCountTracker
    @Inject
    constructor(
        private val plays: SongPlayRecorder,
        @ApplicationScope private val writeScope: CoroutineScope,
    ) {
        private var player: Player? = null
        private var tickScope: CoroutineScope? = null
        private var pollJob: Job? = null
        private var state: PlayCountPolicy.State = PlayCountPolicy.INITIAL

        private val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) startPoll() else stopPoll()
                }

                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) {
                    val currentPlayer = player ?: return
                    state =
                        PlayCountPolicy.onTransition(
                            currentPlayer.currentPosition,
                            currentPlayer.duration,
                        )
                }
            }

        /** Idempotent: detaches from any previously attached player first. */
        fun attach(
            player: Player,
            tickScope: CoroutineScope,
        ) {
            detach()
            this.player = player
            this.tickScope = tickScope
            state = PlayCountPolicy.onTransition(player.currentPosition, player.duration)
            player.addListener(listener)
            if (player.isPlaying) startPoll()
        }

        /** Stops the poll and removes the listener. Safe to call more than once. */
        fun detach() {
            stopPoll()
            player?.removeListener(listener)
            player = null
            tickScope = null
        }

        private fun startPoll() {
            pollJob?.cancel()
            val scope = tickScope ?: return
            pollJob =
                scope.launch {
                    while (isActive) {
                        delay(500)
                        val currentPlayer = player ?: break
                        val (nextState, shouldCount) =
                            PlayCountPolicy.step(
                                state,
                                currentPlayer.currentPosition,
                                currentPlayer.duration,
                            )
                        state = nextState
                        if (shouldCount) countPlay(currentPlayer)
                    }
                }
        }

        private fun stopPoll() {
            pollJob?.cancel()
            pollJob = null
        }

        private fun countPlay(player: Player) {
            val songId = player.currentMediaItem?.mediaId?.toLongOrNull()
            if (songId == null) {
                logW(
                    LogTag.PLAYBACK,
                    "play-count threshold crossed with a non-numeric mediaId -- skipping",
                )
                return
            }
            val account = plays.recordingAccount()
            val playedAt = System.currentTimeMillis()
            writeScope.launch { plays.record(songId, playedAt, account) }
        }
    }
