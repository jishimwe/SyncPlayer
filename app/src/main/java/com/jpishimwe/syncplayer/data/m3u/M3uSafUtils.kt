package com.jpishimwe.syncplayer.data.m3u

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logW

object M3uSafUtils {
    fun deriveBaseDirectory(uri: Uri): String? {
        if (uri.authority != "com.android.externalstorage.documents") return null
        return runCatching {
            val docId = DocumentsContract.getDocumentId(uri) ?: return@runCatching null
            val colonIdx = docId.indexOf(':')
            if (colonIdx < 0) return@runCatching null
            val volume = docId.substring(0, colonIdx)
            val relative = docId.substring(colonIdx + 1)
            val root =
                when (volume) {
                    "primary" -> "/storage/emulated/0"
                    else -> "/storage/$volume"
                }
            val parentRelative = relative.substringBeforeLast('/', "")
            if (parentRelative.isEmpty()) root else "$root/$parentRelative"
        }.getOrNull()
    }

    /** The file's name without its extension, or null if the provider does not give one. */
    fun displayName(
        resolver: ContentResolver,
        uri: Uri,
    ): String? {
        val name =
            runCatching {
                resolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.onFailure { logW(LogTag.M3U, "The playlist file's name could not be read", it) }
                .getOrNull() ?: return null
        return name.substringBeforeLast('.').takeIf { it.isNotBlank() } ?: name
    }
}
