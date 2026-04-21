package com.jpishimwe.syncplayer.data.m3u

data class M3uEntry(
    val path: String,
    val title: String? = null,
    val durationSecs: Int? = null,
)
