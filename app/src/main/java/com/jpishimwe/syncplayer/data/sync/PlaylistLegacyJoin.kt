package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import javax.inject.Inject

class PlaylistLegacyJoin
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val projection: PlaylistStateProjection,
    ) {
        /** The network read happened before this transaction. */
        suspend fun join(
            account: String,
            legacy: Map<String, FirestorePlaylist>,
        ) {
            val store = db.playlistStateDao()
            for ((id, cloud) in legacy) {
                val old = cloud.operations()
                store.put(
                    PlaylistStateRow(
                        account,
                        id,
                        PLAYLIST_LEGACY_WRITER,
                        PlaylistOperationCodec.encode(old),
                    ),
                )
            }
            val resolver = projection.resolver(account)
            for (identity in store.identities()) {
                if (identity.account.isNotEmpty() && identity.account != account) continue
                if (identity.localOnly) continue
                val id = identity.playlistId
                val localScope = identity.account
                val existing = store.authored(localScope, id, PLAYLIST_LOCAL_WRITER)
                if (existing != null && localScope != account) {
                    store.put(existing.copy(account = account))
                    store.removeState(localScope, id, PLAYLIST_LOCAL_WRITER)
                }
                if (!identity.migratedNotes) {
                    val retained = migrateNotes(identity, legacy[id], resolver)
                    if (retained != null) {
                        store.put(
                            PlaylistStateRow(
                                account,
                                id,
                                PLAYLIST_LOCAL_WRITER,
                                PlaylistOperationCodec.encode(retained.first),
                                retained.second,
                            ),
                        )
                    }
                }
                if (localScope != account) {
                    store.removeIdentity(localScope, id)
                    store.clearEntries(localScope, id)
                }
                store.putIdentity(identity.copy(account = account, migratedNotes = true))
            }
            for ((id, cloud) in legacy) {
                val owned = store.authored(account, id, PLAYLIST_LOCAL_WRITER)
                val durable =
                    store
                        .forPlaylist(account, id)
                        .filterNot {
                            it.writer ==
                                PLAYLIST_LEGACY_WRITER
                        }.decoded()
                val complete = canonicalPlaylistOperations(durable + cloud.operations())
                val missing =
                    complete.filter {
                        it.id.startsWith(LEGACY_PLAYLIST_PREFIX) &&
                            it !in durable
                    }
                if (missing.isEmpty()) continue
                val local = owned?.let { listOf(it).decoded() }.orEmpty()
                val payload =
                    PlaylistOperationCodec.encode(
                        canonicalPlaylistOperations(
                            local + missing,
                        ),
                    )
                store.put(
                    PlaylistStateRow(
                        account,
                        id,
                        PLAYLIST_LOCAL_WRITER,
                        payload,
                        owned?.revision ?: 0,
                    ),
                )
            }
            reconcileDisplayCopies(account)
        }

        suspend fun reconcileDisplayCopies(account: String) {
            db.reconcileLegacyPlaylistCopies(account, projection)
        }

        private suspend fun migrateNotes(
            identity: PlaylistSyncIdentity,
            legacy: FirestorePlaylist?,
            resolver: PlaylistFileResolver,
        ): Pair<List<PlaylistOperation>, Long>? {
            val id = identity.displayId ?: return null
            val display = db.playlistStateDao().display(id) ?: return null
            val notes = db.playlistEditDao().forPlaylist(id)
            val songs =
                db.songSyncDao().getPlaylistNoteRows(id).map {
                    SongFingerprint.compute(it.title, it.artist, it.album, it.duration)
                }
            // Legacy notes describe edits observed in the old layout. They must not tombstone
            // unrelated additions that another device has already made in the new layout.
            val seed =
                if (legacy == null) {
                    FirestorePlaylist(
                        name = display.name,
                        createdAt = display.createdAt,
                        lastModified = display.lastModified,
                        deletedAt = display.deletedAt,
                        songs =
                            songs.mapIndexed {
                                position,
                                fingerprint,
                                ->
                                FirestorePlaylistSong(fingerprint, position)
                            },
                    ).operations()
                } else {
                    emptyList()
                }
            val edits =
                PlaylistOperationEdits(
                    legacy?.operations().orEmpty(),
                    maxOf(1, display.lastModified),
                    resolver,
                )
            if (legacy != null) {
                notes.forEach {
                    val retainedAddition = it.retainedForJoin && it.operation == "add"
                    if (!(retainedAddition && it.value?.let(edits::contains) == true)) {
                        val noteIdentity =
                            it.operationId ?: "${identity.playlistId}:note:${it.id}:${it.revision}"
                        edits.apply(PlaylistEdit(it.operation, it.value), noteIdentity)
                    }
                }
                if (display.lastModified > legacy.lastModified && notes.isEmpty()) {
                    val older =
                        legacy.songs
                            .groupingBy { it.fingerprint }
                            .eachCount()
                            .toMutableMap()
                    val replay = "${identity.playlistId}:inferred:${display.lastModified}"
                    for ((index, song) in songs.withIndex()) {
                        val remaining = older.getOrDefault(song, 0)
                        if (remaining >
                            0
                        ) {
                            older[song] = remaining - 1
                        } else {
                            edits.apply(PlaylistEdit("add", song), "$replay:add:$index")
                        }
                    }
                    edits.apply(PlaylistEdit("rename", display.name), "$replay:rename")
                    edits.apply(PlaylistEdit("order", songs.joinToString(",")), "$replay:order")
                    if (display.deletedAt > 0) edits.apply(PlaylistEdit("delete"), "$replay:delete")
                }
            }
            val revision = db.syncChangeDao().get(SyncChange.PLAYLIST, id.toString())?.changed ?: 0
            val migrated = seed + edits.added
            return (migrated to revision).takeIf { migrated.isNotEmpty() || revision > 0 }
        }
    }

private fun FirestorePlaylist.operations(): List<PlaylistOperation> =
    buildList {
        val time = maxOf(createdAt, lastModified, deletedAt ?: 0) / 1000
        add(PlaylistOperation.Name("${LEGACY_PLAYLIST_PREFIX}name", time, name))
        val seen = mutableMapOf<String, Int>()
        for (song in songs.sortedBy { it.position }) {
            if (!song.fingerprint.matches(SONG_FINGERPRINT)) continue
            val occurrence = seen.getOrDefault(song.fingerprint, 0) + 1
            seen[song.fingerprint] = occurrence
            add(
                PlaylistOperation.Add(
                    "$LEGACY_PLAYLIST_PREFIX${song.fingerprint}:$occurrence",
                    time,
                    song.fingerprint,
                    PlaylistOrderKey.initial(song.position),
                ),
            )
        }
        if (isDeleted) {
            add(
                PlaylistOperation.Delete(
                    "${LEGACY_PLAYLIST_PREFIX}delete",
                    time,
                    mapTo(mutableSetOf()) { it.id },
                    coversLegacy = true,
                ),
            )
        }
    }
