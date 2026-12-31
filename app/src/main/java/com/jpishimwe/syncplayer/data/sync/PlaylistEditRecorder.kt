package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEditDao
import com.jpishimwe.syncplayer.data.local.PlaylistEditNote
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncChangeDao
import com.jpishimwe.syncplayer.model.PlaylistOccurrenceMove
import java.util.UUID
import javax.inject.Inject

internal data class PlaylistEdit(
    val operation: String,
    val value: String? = null,
    val songId: Long? = null,
)

class PlaylistEditRecorder
    @Inject
    constructor(
        private val changes: SyncChangeDao,
        private val notes: PlaylistEditDao,
        private val modern: PlaylistStateEdits? = null,
    ) {
        internal suspend fun prepareEdit(playlistId: Long): Boolean =
            modern?.prepareEdit(playlistId) ?: true

        internal suspend fun moveOccurrence(
            playlistId: Long,
            move: PlaylistOccurrenceMove,
        ): Boolean {
            if (!prepareEdit(playlistId)) return false
            if (modern?.contains(playlistId, move.occurrenceId) != true) return false
            val value =
                listOf(
                    move.occurrenceId,
                    move.before.orEmpty(),
                    move.after.orEmpty(),
                ).joinToString("|")
            record(playlistId, "move", value)
            return true
        }

        /** Called in the same transaction as the playlist write. */
        suspend fun record(
            playlistId: Long,
            operation: String,
            value: String? = null,
        ) = record(playlistId, listOf(PlaylistEdit(operation, value)))

        internal suspend fun record(
            playlistId: Long,
            operations: List<PlaylistEdit>,
            retainForJoin: Boolean = false,
        ) {
            val key = playlistId.toString()
            changes.record(SyncChange.PLAYLIST, key)
            val revision = checkNotNull(changes.get(SyncChange.PLAYLIST, key)).changed
            for ((operation, value) in operations) {
                notes.insert(
                    PlaylistEditNote(
                        playlistId = playlistId,
                        revision = revision,
                        operation = operation,
                        value = value,
                        retainedForJoin = retainForJoin,
                        operationId = UUID.randomUUID().toString(),
                    ),
                )
            }
            if (!retainForJoin) modern?.capture(playlistId, operations, revision)
        }
    }
