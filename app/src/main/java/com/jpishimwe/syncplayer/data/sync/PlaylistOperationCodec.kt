package com.jpishimwe.syncplayer.data.sync

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal object PlaylistOperationCodec {
    fun encode(operations: Collection<PlaylistOperation>): String =
        JSONArray()
            .apply {
                operations.sortedBy { it.id }.forEach { put(it.toJson()) }
            }.toString()

    fun decode(encoded: String): List<PlaylistOperation>? {
        return try {
            val array = JSONArray(encoded)
            (0 until array.length()).map { array.getJSONObject(it).toOperation() ?: return null }
        } catch (_: JSONException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun PlaylistOperation.toJson(): JSONObject =
        JSONObject().put("id", id).put("time", time).apply {
            when (val operation = this@toJson) {
                is PlaylistOperation.Name ->
                    put("type", "name").put("name", operation.name).put("writer", operation.writer)
                is PlaylistOperation.Add ->
                    put(
                        "type",
                        "add",
                    ).put("fingerprint", operation.fingerprint).put("key", operation.key.toString())
                is PlaylistOperation.Move ->
                    put(
                        "type",
                        "move",
                    ).put("entry", operation.entry)
                        .put("key", operation.key.toString())
                        .put("writer", operation.writer)
                is PlaylistOperation.Remove ->
                    put(
                        "type",
                        "remove",
                    ).put("entries", JSONArray(operation.entries.sorted()))
                is PlaylistOperation.Delete ->
                    put("type", "delete")
                        .put("observed", JSONArray(operation.observed.sorted()))
                        .put("coversLegacy", operation.coversLegacy)
            }
        }

    private fun JSONObject.toOperation(): PlaylistOperation? {
        val id = getString("id")
        val time = getLong("time")
        if (id.isEmpty() || time < 0) return null
        return when (getString("type")) {
            "name" -> PlaylistOperation.Name(id, time, getString("name"), optString("writer"))
            "add" -> {
                val fingerprint = getString("fingerprint")
                if (!fingerprint.matches(SONG_FINGERPRINT)) return null
                val key = PlaylistOrderKey.decode(getString("key")) ?: return null
                PlaylistOperation.Add(id, time, fingerprint, key)
            }
            "move" -> {
                val key = PlaylistOrderKey.decode(getString("key")) ?: return null
                PlaylistOperation.Move(id, time, getString("entry"), key, optString("writer"))
            }
            "remove" -> PlaylistOperation.Remove(id, time, getJSONArray("entries").strings())
            "delete" ->
                PlaylistOperation.Delete(
                    id,
                    time,
                    getJSONArray("observed").strings(),
                    getBoolean("coversLegacy"),
                )
            else -> null
        }
    }

    private fun JSONArray.strings(): Set<String> =
        (0 until length()).mapTo(mutableSetOf(), ::getString)
}
