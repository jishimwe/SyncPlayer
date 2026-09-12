package com.jpishimwe.syncplayer.ui.player

enum class PlaybackState {
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR,
    READY,
}

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

/**
 * The set of playback failures SyncPlayer can explain to a listener in one line.
 *
 * ExoPlayer reports dozens of [androidx.media3.common.PlaybackException] error codes and its own
 * message is developer copy (a codec class name, "Source error"). `playbackErrorFor` collapses the
 * codes into these buckets; the Now Playing screen maps each to a localized sentence.
 */
enum class PlaybackError {
    FILE_NOT_FOUND,
    NO_PERMISSION,
    UNSUPPORTED_FORMAT,
    NETWORK,
    UNKNOWN,
}

// ── Transport enablement — pure predicates, unit-tested in PlaybackStateTest ──

/**
 * Whether a skip can do anything from this state.
 *
 * [PlaybackState.IDLE] is the only state with nothing loaded to skip past. [PlaybackState.ERROR]
 * deliberately counts as skippable: the queue behind a track that will not open is intact, and
 * skipping off it is the listener's way out -- for a local player, a file deleted underneath the
 * library is the ordinary case rather than an edge one. `PlayerRepositoryImpl` re-prepares the
 * player on a skip taken from an error, so the skip recovers rather than moving a dead queue.
 */
val PlaybackState.allowsSkip: Boolean
    get() = this != PlaybackState.IDLE

/**
 * Whether play/pause can do anything from this state.
 *
 * Narrower than [allowsSkip] by exactly one state: pressing play cannot reopen a track that failed
 * to open, so the block goes dead and `NowPlayingStateLabel` says why in words instead.
 */
val PlaybackState.allowsPlayPause: Boolean
    get() = allowsSkip && this != PlaybackState.ERROR
