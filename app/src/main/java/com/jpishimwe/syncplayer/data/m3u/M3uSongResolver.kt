package com.jpishimwe.syncplayer.data.m3u

import android.content.ContentResolver
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import kotlin.math.abs

class M3uSongResolver
    @Inject
    constructor(
        private val contentResolver: ContentResolver,
    ) {
        data class Result(
            val resolved: List<Pair<M3uEntry, Long>>,
            val unresolved: List<M3uEntry>,
        )

        suspend fun resolve(
            entries: List<M3uEntry>,
            baseDir: String? = null,
        ): Result =
            withContext(Dispatchers.IO) {
                val resolved = mutableListOf<Pair<M3uEntry, Long>>()
                val unresolved = mutableListOf<M3uEntry>()

                for (entry in entries) {
                    val normalized = normalizePath(entry.path, baseDir)
                    val songId =
                        matchByData(normalized)
                            ?: matchByFilename(normalized, entry.durationSecs)
                    if (songId != null) {
                        resolved += entry to songId
                    } else {
                        unresolved += entry
                    }
                }
                Result(resolved, unresolved)
            }

        suspend fun getEntriesForSongIds(
            songIds: List<Long>,
            baseDir: String? = null,
        ): List<M3uEntry> =
            withContext(Dispatchers.IO) {
                if (songIds.isEmpty()) return@withContext emptyList()

                val idToData = mutableMapOf<Long, Triple<String, String?, Long>>()
                val projection =
                    arrayOf(
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.DATA,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.DURATION,
                    )
                val placeholders = songIds.joinToString(",") { "?" }
                val selection = "${MediaStore.Audio.Media._ID} IN ($placeholders)"
                val args = songIds.map { it.toString() }.toTypedArray()

                contentResolver
                    .query(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        selection,
                        args,
                        null,
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                        val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idCol)
                            val data = cursor.getString(dataCol) ?: continue
                            val title = cursor.getString(titleCol)
                            val duration = cursor.getLong(durCol)
                            idToData[id] = Triple(data, title, duration)
                        }
                    }

                songIds.mapNotNull { id ->
                    val entry = idToData[id] ?: return@mapNotNull null
                    val (data, title, durationMs) = entry
                    val path = relativizePath(data, baseDir)
                    M3uEntry(
                        path = path,
                        title = title,
                        durationSecs = (durationMs / 1000).toInt(),
                    )
                }
            }

        private fun matchByData(absolutePath: String): Long? {
            val projection = arrayOf(MediaStore.Audio.Media._ID)
            val selection = "${MediaStore.Audio.Media.DATA} = ?"
            return contentResolver
                .query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    arrayOf(absolutePath),
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
                    } else {
                        null
                    }
                }
        }

        private fun matchByFilename(
            normalizedPath: String,
            durationSecs: Int?,
        ): Long? {
            val filename =
                normalizedPath.substringAfterLast('/').takeIf { it.isNotEmpty() } ?: return null
            val projection =
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DURATION,
                )
            val selection = "${MediaStore.Audio.Media.DISPLAY_NAME} = ?"
            return contentResolver
                .query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    arrayOf(filename),
                    null,
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                    if (durationSecs == null) {
                        return@use cursor.getLong(idCol)
                    }

                    var bestId: Long? = null
                    var bestDelta = Long.MAX_VALUE
                    do {
                        val id = cursor.getLong(idCol)
                        val dMs = cursor.getLong(durCol)
                        val delta = abs(dMs / 1000 - durationSecs.toLong())
                        if (delta < bestDelta) {
                            bestDelta = delta
                            bestId = id
                        }
                    } while (cursor.moveToNext())

                    if (bestDelta <= DURATION_TOLERANCE_SECS) bestId else null
                }
        }

        companion object {
            private const val DURATION_TOLERANCE_SECS = 2L

            internal fun normalizePath(
                raw: String,
                baseDir: String?,
            ): String {
                var p = raw.trim()
                if (p.startsWith("file://")) {
                    p = p.removePrefix("file://")
                    p = runCatching { URLDecoder.decode(p, StandardCharsets.UTF_8) }.getOrDefault(p)
                }
                p = p.replace('\\', '/')
                if (!p.startsWith('/') && baseDir != null) {
                    val base = baseDir.trimEnd('/')
                    p = "$base/$p"
                }
                return collapsePath(p)
            }

            internal fun relativizePath(
                absolutePath: String,
                baseDir: String?,
            ): String {
                if (baseDir.isNullOrEmpty()) return absolutePath
                val base = baseDir.trimEnd('/') + "/"
                return if (absolutePath.startsWith(base)) {
                    absolutePath.removePrefix(base)
                } else {
                    absolutePath
                }
            }

            private fun collapsePath(path: String): String {
                val isAbsolute = path.startsWith('/')
                val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
                val stack = mutableListOf<String>()
                for (part in parts) {
                    if (part == "..") {
                        if (stack.isNotEmpty() && stack.last() != "..") {
                            stack.removeAt(stack.lastIndex)
                        } else if (!isAbsolute) {
                            stack += part
                        }
                    } else {
                        stack += part
                    }
                }
                return (if (isAbsolute) "/" else "") + stack.joinToString("/")
            }
        }
    }
