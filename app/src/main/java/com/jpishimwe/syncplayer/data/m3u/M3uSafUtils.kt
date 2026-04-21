package com.jpishimwe.syncplayer.data.m3u

import android.net.Uri
import android.provider.DocumentsContract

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
}
