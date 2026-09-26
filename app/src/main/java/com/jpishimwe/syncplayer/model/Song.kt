package com.jpishimwe.syncplayer.model

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.jpishimwe.syncplayer.data.sync.SongFingerprint
import java.util.UUID

@Entity(
    tableName = "songs",
    // Columns SongDao filters, groups or orders on: albumId (getSongsByAlbum, getAllAlbums),
    // artist / albumArtist (getSongsByArtist, getAllArtists), rating (getSongsByMinRating),
    // playCount (getMostPlayedSongs). Leading-wildcard LIKE search still needs FTS4 -- see #89.
    indices = [
        Index("albumId"),
        Index("artist"),
        Index("albumArtist"),
        Index("rating"),
        Index("playCount"),
    ],
)
data class Song(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    val trackNumber: Int,
    // MediaStore's TRACK is disc-encoded (disc * 1000 + track); the scanner splits it (#96).
    // Convention: disc omitted -> 1, raw value < 1000 -> 1.
    val disc: Int = 1,
    val year: Int,
    val dateAdded: Long,
    val contentUri: String?,
    val albumArtUri: String?,
    // MediaStore DISPLAY_NAME -- the filename. Half of the re-link match key (#91): a moved or
    // re-IDed file keeps its name while its `_ID` and RELATIVE_PATH both change.
    val displayName: String = "",
    val playCount: Int = 0,
    val rating: Int = 0,
    val lastPlayed: Long = 0,
    val lastModified: Long = 0,
    // Tombstone marker, 0 = live. Same shape as PlaylistEntity.deletedAt (MIGRATION_5_6): every
    // read query filters it out, every write ignores it, and nothing hard-deletes it (#91).
    val deletedAt: Long = 0,
    // Start of the current miss streak, 0 = not currently missing. Stamped on the first scan a
    // stored id is absent from and cleared the moment it comes back; a row only tombstones once
    // MISS_GRACE_MS has elapsed since the stamp, which is what protects removable storage.
    val firstMissedAt: Long = 0,
    // User-owned hide flag, 0 = visible (#93). Cannot reuse deletedAt: the reconciler clears that
    // for every row the scanner reports again, which would un-hide a hidden song on every scan.
    // Hiding is a browse filter, not an existence one -- sync and live lookups still see the row.
    val hiddenAt: Long = 0,
    // The hidden group's own sync clock (#150). hiddenAt resets to 0 on un-hide, so it cannot
    // carry an un-hide time itself; this is stamped on every hide *and* un-hide, and deliberately
    // never by a play or a rating, which move lastModified instead.
    val hiddenModifiedAt: Long = 0,
)

/**
 * True when every one of the 13 provider-owned columns matches -- the columns MediaStore is the
 * authority for. The four user-owned ones (`playCount`, `rating`, `lastPlayed`, `lastModified`)
 * and the two reconciliation ones (`deletedAt`, `firstMissedAt`) are deliberately excluded: a
 * scanned [Song] carries the data-class defaults for all of them, so comparing them would make
 * every row look changed and defeat the whole point.
 *
 * This is the "write nothing" branch of the reconcile diff (#92). A column missing from here is
 * a column whose changes are silently never persisted, which is why every one has its own test.
 */
fun Song.audioMetadataEquals(other: Song): Boolean =
    title == other.title &&
        artist == other.artist &&
        albumArtist == other.albumArtist &&
        album == other.album &&
        albumId == other.albumId &&
        duration == other.duration &&
        trackNumber == other.trackNumber &&
        disc == other.disc &&
        year == other.year &&
        dateAdded == other.dateAdded &&
        contentUri == other.contentUri &&
        albumArtUri == other.albumArtUri &&
        displayName == other.displayName

/**
 * The re-link match key: tags plus filename (#91, decision 7 as revised by Q1).
 *
 * [SongFingerprint] alone collides on identical tags at the same 2-second duration bucket, which
 * is exactly what a duplicated file or two pressings of one track look like. The filename makes
 * those distinguishable. It cannot be the `contentUri` basename, which is the MediaStore `_ID`
 * itself and so changes precisely when a re-ID happens; nor `RELATIVE_PATH`, which a *move*
 * changes -- and a move is the case re-link exists to handle.
 *
 * A blank `displayName` (a row stored before the v10 migration) falls back to the fingerprint
 * alone. That is still safe because re-link is strictly 1:1: an ambiguity produces no re-link
 * rather than a wrong one.
 */
fun Song.relinkKey(): String {
    val fingerprint = SongFingerprint.compute(title, artist, album, duration)
    return if (displayName.isBlank()) fingerprint else "$fingerprint|${displayName.lowercase()}"
}

enum class Rating(
    val value: Int,
) {
    NONE(0),
    POOR(1),
    FAIR(2),
    GOOD(3),
    GREAT(4),
    EXCELLENT(5),
    ;

    /**
     * True once a song is rated at or above [threshold]. Faves is a rating range, not a state of
     * its own -- there is no separate favourite flag (#97).
     */
    fun isInFaves(threshold: Rating = FAVES_THRESHOLD): Boolean =
        this != NONE && value >= threshold.value

    companion object {
        fun fromInt(value: Int): Rating = entries.find { it.value == value } ?: NONE

        /** The rating at which a song enters Faves. A constant until the settings row exists. */
        val FAVES_THRESHOLD: Rating = GREAT
    }
}

class RatingConverter {
    @TypeConverter
    fun toInt(rating: Rating): Int = rating.value

    @TypeConverter
    fun fromInt(value: Int): Rating = Rating.fromInt(value)
}

// Keys for fields MediaMetadata has no first-class slot for. Extras survive the
// MediaController IPC round trip, so the queue can be rebuilt from the controller
// without losing them (see PlayerRepositoryImpl.syncQueueState).
private const val EXTRA_ALBUM_ID = "com.jpishimwe.syncplayer.ALBUM_ID"
private const val EXTRA_DATE_ADDED = "com.jpishimwe.syncplayer.DATE_ADDED"
private const val EXTRA_CONTENT_URI = "com.jpishimwe.syncplayer.CONTENT_URI"

// The queue slot's identity (see QueueItem.id), not the song's. `mediaId` stays `song.id`
// so MediaItem.toSong() and the existing round-trip tests are untouched -- two queued copies
// of one track share a mediaId but carry distinct queue-item ids here, which is what lets the
// queue list, its reorder handle and PlayerEvent.RemoveFromQueue/ReorderQueue key on the slot
// instead of the song (QUE-01).
private const val EXTRA_QUEUE_ITEM_ID = "com.jpishimwe.syncplayer.QUEUE_ITEM_ID"

fun Song.toMediaItem(queueItemId: String = UUID.randomUUID().toString()): MediaItem =
    MediaItem
        .Builder()
        .setMediaId(id.toString())
        .setUri(contentUri)
        .setMediaMetadata(
            MediaMetadata
                .Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumArtist(albumArtist)
                .setAlbumTitle(album)
                .setArtworkUri(albumArtUri?.toUri())
                .setDurationMs(duration)
                .apply {
                    if (trackNumber > 0) setTrackNumber(trackNumber)
                    if (year > 0) setReleaseYear(year)
                }.setExtras(
                    Bundle().apply {
                        putLong(EXTRA_ALBUM_ID, albumId)
                        putLong(EXTRA_DATE_ADDED, dateAdded)
                        contentUri?.let { putString(EXTRA_CONTENT_URI, it) }
                        putString(EXTRA_QUEUE_ITEM_ID, queueItemId)
                    },
                ).build(),
        ).build()

/** The queue-item id stamped by [Song.toMediaItem], or null for a MediaItem that never carried one. */
fun MediaItem.queueItemId(): String? = mediaMetadata.extras?.getString(EXTRA_QUEUE_ITEM_ID)

fun MediaItem.toSong(): Song? {
    val id = mediaId.toLongOrNull() ?: return null
    val extras = mediaMetadata.extras
    return Song(
        id = id,
        title = mediaMetadata.title.toString(),
        artist = mediaMetadata.artist.toString(),
        albumArtist = mediaMetadata.albumArtist.toString(),
        album = mediaMetadata.albumTitle.toString(),
        albumId = extras?.getLong(EXTRA_ALBUM_ID) ?: 0L,
        albumArtUri = mediaMetadata.artworkUri?.toString(),
        duration = mediaMetadata.durationMs ?: 0,
        trackNumber = mediaMetadata.trackNumber ?: 0,
        year = mediaMetadata.releaseYear ?: 0,
        contentUri =
            extras?.getString(EXTRA_CONTENT_URI)
                ?: localConfiguration?.uri?.toString()
                ?: "",
        dateAdded = extras?.getLong(EXTRA_DATE_ADDED) ?: 0,
    )
}
