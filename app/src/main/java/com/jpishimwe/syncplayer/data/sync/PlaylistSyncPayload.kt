package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.Song

internal fun PlaylistEntity.toFirestorePlaylist(songs: List<Song>): FirestorePlaylist =
    FirestorePlaylist(
        name = name,
        createdAt = createdAt,
        lastModified = lastModified,
        deletedAt = deletedAt,
        songs =
            songs.mapIndexed { position, song ->
                FirestorePlaylistSong(
                    fingerprint =
                        SongFingerprint.compute(
                            song.title,
                            song.artist,
                            song.album,
                            song.duration,
                        ),
                    position = position,
                )
            },
    )
