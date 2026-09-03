package com.jpishimwe.syncplayer.data

import androidx.media3.common.PlaybackException
import com.jpishimwe.syncplayer.ui.player.PlaybackError

/**
 * Collapses an ExoPlayer [PlaybackException] error code into the small set of causes SyncPlayer can
 * put into words for a listener.
 *
 * [PlaybackException.getMessage] is developer-facing -- a codec class name, "Source error" -- so it
 * never reaches the UI. This enum does, and the Now Playing screen maps it to a localized line.
 */
internal fun playbackErrorFor(errorCode: Int): PlaybackError =
    when (errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        -> PlaybackError.FILE_NOT_FOUND

        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        -> PlaybackError.NO_PERMISSION

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> PlaybackError.UNSUPPORTED_FORMAT

        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        -> PlaybackError.NETWORK

        else -> PlaybackError.UNKNOWN
    }
