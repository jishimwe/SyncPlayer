package com.jpishimwe.syncplayer.model

data class QueueItem(
    val song: Song,
    val index: Int,
    // Identifies this *slot* in the queue, independent of the song it holds -- two copies of the
    // same track get two different ids. Callers must supply a stable one (see
    // PlayerRepositoryImpl): it is stamped onto the MediaItem's extras at insert time and read
    // back on every syncQueueState() rebuild, so it neither collides across duplicates nor
    // changes on a rebuild that touched nothing (QUE-01).
    val id: String,
)
