package com.jpishimwe.syncplayer.data.sync

internal sealed interface PlaylistOperation {
    val id: String
    val time: Long
    val writer: String get() = ""

    data class Name(
        override val id: String,
        override val time: Long,
        val name: String,
        override val writer: String = "",
    ) : PlaylistOperation

    data class Add(
        override val id: String,
        override val time: Long,
        val fingerprint: String,
        val key: PlaylistOrderKey,
    ) : PlaylistOperation

    data class Move(
        override val id: String,
        override val time: Long,
        val entry: String,
        val key: PlaylistOrderKey,
        override val writer: String = "",
    ) : PlaylistOperation

    data class Remove(
        override val id: String,
        override val time: Long,
        val entries: Set<String>,
    ) : PlaylistOperation

    data class Delete(
        override val id: String,
        override val time: Long,
        val observed: Set<String>,
        val coversLegacy: Boolean,
    ) : PlaylistOperation
}

internal const val LEGACY_PLAYLIST_PREFIX = "old:"
