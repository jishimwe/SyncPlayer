package com.jpishimwe.syncplayer.data

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * MediaStore's [MediaStore.Audio.Media.TRACK] encodes the disc as `disc * 1000 + track`
 * (e.g. `2003` is disc 2, track 3). A value below 1000 carries no disc component, so by
 * MediaStore's own convention it is disc 1. Returns `(disc, trackNumber)`. See #96.
 */
internal fun decodeDiscAndTrack(rawTrack: Int): Pair<Int, Int> =
    if (rawTrack >= 1000) (rawTrack / 1000) to (rawTrack % 1000) else 1 to rawTrack

class MediaStoreScanner
    @Inject
    constructor(
        private val contentResolver: ContentResolver,
    ) {
        suspend fun scanSongs(): List<Song> =
            withContext(Dispatchers.IO) {
                val songs = mutableListOf<Song>()

                val projection =
                    arrayOf(
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.ALBUM_ARTIST,
                        MediaStore.Audio.Media.ALBUM,
                        MediaStore.Audio.Media.ALBUM_ID,
                        MediaStore.Audio.Media.DURATION,
                        MediaStore.Audio.Media.TRACK,
                        MediaStore.Audio.Media.YEAR,
                        MediaStore.Audio.Media.DATE_ADDED,
                        MediaStore.Audio.Media.DISPLAY_NAME,
                    )

                val selection = "${MediaStore.Audio.Media.IS_MUSIC} = 1"
                val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

                contentResolver
                    .query(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        selection,
                        null,
                        sortOrder,
                    )?.use { cursor ->
                        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                        val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                        val artistColumn =
                            cursor.getColumnIndexOrThrow(
                                MediaStore.Audio.Media.ARTIST,
                            )
                        val albumArtistColumn =
                            cursor.getColumnIndexOrThrow(
                                MediaStore.Audio.Media.ALBUM_ARTIST,
                            )
                        val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                        val albumIdColumn =
                            cursor.getColumnIndexOrThrow(
                                MediaStore.Audio.Media.ALBUM_ID,
                            )
                        val durationColumn =
                            cursor.getColumnIndexOrThrow(
                                MediaStore.Audio.Media.DURATION,
                            )
                        val trackColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                        val yearColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                        val dateAddedColumn =
                            cursor.getColumnIndexOrThrow(
                                MediaStore.Audio.Media.DATE_ADDED,
                            )
                        val displayNameColumn =
                            cursor.getColumnIndexOrThrow(
                                MediaStore.Audio.Media.DISPLAY_NAME,
                            )

                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idColumn)
                            val albumId = cursor.getLong(albumIdColumn)
                            val (disc, trackNumber) =
                                decodeDiscAndTrack(cursor.getInt(trackColumn))
                            val contentUri =
                                ContentUris
                                    .withAppendedId(
                                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                                        id,
                                    ).toString()
                            val albumArtUri =
                                ContentUris
                                    .withAppendedId(
                                        Uri.parse("content://media/external/audio/albumart"),
                                        albumId,
                                    ).toString()

                            songs.add(
                                Song(
                                    id = id,
                                    title = cursor.getString(titleColumn) ?: "Unknown",
                                    artist = cursor.getString(artistColumn) ?: "Unknown",
                                    album = cursor.getString(albumColumn) ?: "Unknown",
                                    albumArtist =
                                        cursor.getString(albumArtistColumn)
                                            ?: cursor.getString(artistColumn)
                                            ?: "Unknown",
                                    albumId = albumId,
                                    duration = cursor.getLong(durationColumn),
                                    trackNumber = trackNumber,
                                    disc = disc,
                                    year = cursor.getInt(yearColumn),
                                    dateAdded = cursor.getLong(dateAddedColumn),
                                    contentUri = contentUri,
                                    albumArtUri = albumArtUri,
                                    displayName = cursor.getString(displayNameColumn) ?: "",
                                ),
                            )
                        }
                    }

                songs
            }
    }
