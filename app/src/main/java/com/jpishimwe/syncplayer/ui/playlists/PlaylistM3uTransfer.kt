package com.jpishimwe.syncplayer.ui.playlists

import android.content.ContentResolver
import android.net.Uri
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.data.PlaylistRepository
import com.jpishimwe.syncplayer.data.m3u.M3uParser
import com.jpishimwe.syncplayer.data.m3u.M3uSafUtils
import com.jpishimwe.syncplayer.data.m3u.M3uSongResolver
import com.jpishimwe.syncplayer.di.IoDispatcher
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Reads an M3U file into a new playlist, and writes a playlist out to one. */
class PlaylistM3uTransfer
    @Inject
    constructor(
        private val playlistRepository: PlaylistRepository,
        private val contentResolver: ContentResolver,
        private val m3uSongResolver: M3uSongResolver,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        suspend fun import(uri: Uri): M3uResult {
            val name = M3uSafUtils.displayName(contentResolver, uri) ?: "Imported Playlist"
            val baseDir = M3uSafUtils.deriveBaseDirectory(uri)
            val entries =
                withContext(ioDispatcher) {
                    runCatching {
                        contentResolver.openInputStream(uri)?.use { M3uParser.parse(it) }
                    }.onFailure { logE(LogTag.M3U, "Reading the playlist file failed", it) }
                        .getOrNull()
                }
            if (entries == null) return M3uResult.Failed(R.string.m3u_import_unreadable)
            if (entries.isEmpty()) return M3uResult.Failed(R.string.m3u_import_empty_file)

            val resolverResult = m3uSongResolver.resolve(entries, baseDir)
            if (resolverResult.resolved.isEmpty()) {
                return M3uResult.NothingMatched(
                    fileName = name,
                    songCount = resolverResult.unresolved.size,
                )
            }
            val playlistId =
                playlistRepository.importM3uPlaylist(
                    name,
                    resolverResult.resolved.map { it.second },
                )
            // A name already in use is saved as "Name (2)", so read back what it became.
            val savedName = playlistRepository.getPlaylistById(playlistId).first()?.name ?: name
            return M3uResult.Imported(
                playlistName = savedName,
                resolvedCount = resolverResult.resolved.size,
                unresolvedCount = resolverResult.unresolved.size,
            )
        }

        suspend fun export(
            playlistId: Long,
            uri: Uri,
        ): M3uResult {
            val songIds = playlistRepository.getSongIdsForPlaylist(playlistId)
            if (songIds.isEmpty()) return M3uResult.Failed(R.string.m3u_export_empty_playlist)

            val baseDir = M3uSafUtils.deriveBaseDirectory(uri)
            val entries = m3uSongResolver.getEntriesForSongIds(songIds, baseDir)
            val success =
                withContext(ioDispatcher) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            M3uParser.write(out, entries)
                            true
                        } ?: false
                    }.onFailure { logE(LogTag.M3U, "Writing the playlist file failed", it) }
                        .getOrDefault(false)
                }
            return if (success) {
                M3uResult.Exported(songCount = entries.size)
            } else {
                M3uResult.Failed(R.string.m3u_export_unwritable)
            }
        }
    }
