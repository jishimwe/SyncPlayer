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
