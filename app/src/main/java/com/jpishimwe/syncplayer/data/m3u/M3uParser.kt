package com.jpishimwe.syncplayer.data.m3u

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

object M3uParser {
    private const val EXTM3U_HEADER = "#EXTM3U"
    private const val EXTINF_PREFIX = "#EXTINF:"

    fun parse(input: InputStream): List<M3uEntry> {
        val entries = mutableListOf<M3uEntry>()
        var pendingDuration: Int? = null
        var pendingTitle: String? = null

        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).useLines { lines ->
            for (raw in lines) {
                val line = raw.trim().removePrefix("\uFEFF")
                if (line.isEmpty()) continue
                if (line.startsWith("#")) {
                    if (line.startsWith(EXTINF_PREFIX)) {
                        parseExtInf(line.removePrefix(EXTINF_PREFIX))?.let { (dur, title) ->
                            pendingDuration = dur
                            pendingTitle = title
                        }
                    }
                    continue
                }
                entries +=
                    M3uEntry(
                        path = line,
                        title = pendingTitle,
                        durationSecs = pendingDuration,
                    )
                pendingDuration = null
                pendingTitle = null
            }
        }
        return entries
    }

    fun write(
        output: OutputStream,
        entries: List<M3uEntry>,
    ) {
        OutputStreamWriter(output, StandardCharsets.UTF_8).use { writer ->
            writer.appendLine(EXTM3U_HEADER)
            for (entry in entries) {
                val duration = entry.durationSecs ?: -1
                val title =
                    entry.title?.takeIf { it.isNotBlank() } ?: entry.path.substringAfterLast('/')
                writer.appendLine("$EXTINF_PREFIX$duration,$title")
                writer.appendLine(entry.path)
            }
            writer.flush()
        }
    }

    private fun parseExtInf(payload: String): Pair<Int?, String?>? {
        val commaIdx = payload.indexOf(',')
        return if (commaIdx < 0) {
            val dur = payload.trim().toIntOrNull()
            dur?.let { it to null }
        } else {
            val dur = payload.substring(0, commaIdx).trim().toIntOrNull()
            val title = payload.substring(commaIdx + 1).trim().takeIf { it.isNotEmpty() }
            dur to title
        }
    }
}
