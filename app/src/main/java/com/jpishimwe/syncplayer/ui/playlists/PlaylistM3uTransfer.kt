package com.jpishimwe.syncplayer.ui.playlists

import android.content.ContentResolver
import android.net.Uri
import com.jpishimwe.syncplayer.data.PlaylistRepository
import com.jpishimwe.syncplayer.data.m3u.M3uParser
import com.jpishimwe.syncplayer.data.m3u.M3uSafUtils
import com.jpishimwe.syncplayer.data.m3u.M3uSongResolver
import com.jpishimwe.syncplayer.di.IoDispatcher
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CoroutineDispatcher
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
            if (entries == null) return M3uResult.Failed("Couldn't read the M3U file")
            if (entries.isEmpty()) return M3uResult.Failed("The M3U file is empty")

            val resolverResult = m3uSongResolver.resolve(entries, baseDir)
            if (resolverResult.resolved.isNotEmpty()) {
                playlistRepository.importM3uPlaylist(name, resolverResult.resolved.map { it.second })
            }
            return M3uResult.Imported(
                playlistName = name,
                resolvedCount = resolverResult.resolved.size,
                unresolvedCount = resolverResult.unresolved.size,
            )
        }

        suspend fun export(
            playlistId: Long,
            uri: Uri,
        ): M3uResult {
            val songIds = playlistRepository.getSongIdsForPlaylist(playlistId)
            if (songIds.isEmpty()) return M3uResult.Failed("Playlist is empty")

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
                M3uResult.Failed("Couldn't write the M3U file")
            }
        }
    }
