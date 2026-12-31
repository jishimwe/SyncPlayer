package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import java.util.UUID
import javax.inject.Inject

class PlaylistRollbackMembers
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
    ) {
        internal suspend fun cloudId(
            playlist: PlaylistEntity,
            account: String,
        ): String? {
            if (playlist.accountHidden) return null
            val identity = db.playlistStateDao().identityForDisplay(playlist.id)
            if (identity == null) return playlist.remoteId
            return identity.playlistId.takeIf {
                !identity.localOnly && (identity.account.isEmpty() || identity.account == account)
            }
        }

        internal suspend fun isLocalOnly(displayId: Long): Boolean =
            db.playlistStateDao().identityForDisplay(displayId)?.localOnly == true

        internal suspend fun availableDisplayId(remoteId: String): String =
            if (db.playlistStateDao().hasDisplayRemoteId(
                    remoteId,
                )
            ) {
                UUID.randomUUID().toString()
            } else {
                remoteId
            }

        internal suspend fun rememberDisplay(
            account: String,
            remoteId: String,
            localId: Long,
        ) {
            db.playlistStateDao().putIdentity(
                PlaylistSyncIdentity(remoteId, account, false, localId),
            )
        }

        internal suspend fun copy(displayId: Long): Pair<String, List<FirestorePlaylistSong>>? {
            val store = db.playlistStateDao()
            val identity = store.identityForDisplay(displayId) ?: return null
            if (!identity.migratedNotes || identity.localOnly) return null
            val entries = store.entries(identity.account, identity.playlistId)
            return identity.playlistId to
                entries.map { FirestorePlaylistSong(it.fingerprint, it.position) }
        }
    }
