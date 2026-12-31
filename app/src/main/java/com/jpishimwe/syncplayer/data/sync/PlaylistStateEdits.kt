package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEntryRow
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import javax.inject.Inject

class PlaylistStateEdits
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val projection: PlaylistStateProjection,
    ) {
        internal suspend fun canEdit(localId: Long): Boolean {
            val store = db.playlistStateDao()
            val display = store.display(localId) ?: return false
            if (display.accountHidden) return false
            val account = store.identityForDisplay(localId)?.account.orEmpty()
            return account.isEmpty() || account == db.songStateDao().displayedAccount()
        }

        /** Called before the display write so the first edit sees the original occurrences. */
        internal suspend fun prepareEdit(localId: Long): Boolean {
            if (!canEdit(localId)) return false
            val store = db.playlistStateDao()
            val identity = store.identityForDisplay(localId)
            if (identity?.localOnly != true || identity.migratedNotes) return true
            val display = checkNotNull(store.display(localId))
            val originals = store.displayEntries(localId)
            val operations =
                buildList {
                    add(PlaylistOperation.Name("display:name", display.lastModified, display.name))
                    for ((index, entry) in originals.withIndex()) {
                        add(
                            PlaylistOperation.Add(
                                "display:${entry.id}",
                                display.lastModified,
                                entry.fingerprint,
                                PlaylistOrderKey.initial(index),
                            ),
                        )
                    }
                }
            store.put(
                PlaylistStateRow(
                    identity.account,
                    identity.playlistId,
                    PLAYLIST_LOCAL_WRITER,
                    PlaylistOperationCodec.encode(operations),
                ),
            )
            store.putEntries(
                operations.filterIsInstance<PlaylistOperation.Add>().zip(
                    originals,
                ) { operation, original ->
                    PlaylistEntryRow(
                        identity.account,
                        identity.playlistId,
                        operation.id,
                        operation.fingerprint,
                        operation.key.toString(),
                        original.position,
                        original.songId,
                        preferredSongId = original.songId,
                    )
                },
            )
            store.putIdentity(identity.copy(migratedNotes = true))
            return true
        }

        internal suspend fun contains(
            localId: Long,
            occurrenceId: String,
        ): Boolean {
            val store = db.playlistStateDao()
            val identity = store.identityForDisplay(localId) ?: return false
            return mergePlaylist(store.forPlaylist(identity.account, identity.playlistId).decoded())
                .entries
                .any { it.id == occurrenceId }
        }

        internal suspend fun capture(
            localId: Long,
            operations: List<PlaylistEdit>,
            revision: Long,
        ) {
            if (!canEdit(localId)) return
            val store = db.playlistStateDao()
            val display = store.display(localId) ?: return
            val identity = store.identityForDisplay(localId)
            val playlistId = identity?.playlistId ?: display.remoteId ?: return
            // Until an existing list joins, the edit notes are the source for replay against
            // its legacy cloud copy. Creating a list can start from an empty state immediately.
            if (identity?.migratedNotes != true &&
                operations.none { it.operation == "create" }
            ) {
                return
            }
            val scope = identity?.account ?: db.songStateDao().displayedAccount().orEmpty()
            val known = store.forPlaylist(scope, playlistId).decoded()
            val local = store.authored(scope, playlistId, PLAYLIST_LOCAL_WRITER)
            val recorded =
                PlaylistOperationEdits(
                    known,
                    System.currentTimeMillis(),
                    projection.resolver(scope),
                    db
                        .historySyncDao()
                        .device()
                        ?.deviceId
                        .orEmpty(),
                )
            val addedFiles = mutableMapOf<String, Long>()
            val localEntries =
                if (identity?.localOnly ==
                    true
                ) {
                    store.entries(scope, playlistId)
                } else {
                    emptyList()
                }
            for (edit in operations) {
                if (identity?.localOnly == true &&
                    edit.operation == "remove" &&
                    edit.songId != null
                ) {
                    val removed = localEntries.filter { it.songId == edit.songId }
                    recorded.removeKnownEntries(removed.mapTo(mutableSetOf()) { it.entryId })
                    continue
                }
                if (identity?.localOnly == true && edit.operation == "order") {
                    val bound =
                        localEntries
                            .mapNotNull { entry ->
                                entry.songId?.let {
                                    entry.entryId to
                                        it
                                }
                            }.toMap()
                    recorded.reorderFiles(
                        store.displayEntries(localId).map { it.songId },
                        bound + addedFiles,
                    )
                    continue
                }
                recorded.apply(edit)
                if (identity?.localOnly == true && edit.operation == "add" && edit.songId != null) {
                    addedFiles[recorded.added.last().id] = edit.songId
                }
            }
            val previous =
                local
                    ?.let {
                        checkNotNull(
                            PlaylistOperationCodec.decode(it.operations),
                        )
                    }.orEmpty()
            store.put(
                PlaylistStateRow(
                    scope,
                    playlistId,
                    PLAYLIST_LOCAL_WRITER,
                    PlaylistOperationCodec.encode(previous + recorded.added),
                    revision,
                ),
            )
            store.putIdentity(
                PlaylistSyncIdentity(
                    playlistId,
                    scope,
                    true,
                    localId,
                    localOnly =
                        identity?.localOnly == true,
                ),
            )
            projection.refreshPlaylist(
                scope,
                playlistId,
                rewriteDisplay = true,
                addedFiles = addedFiles,
            )
        }
    }
