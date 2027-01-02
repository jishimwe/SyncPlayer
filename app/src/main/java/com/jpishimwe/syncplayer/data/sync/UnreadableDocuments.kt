package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logW

/**
 * The cloud documents of one collection that one run could not read: one release line with a count,
 * however many there are. Ids are hashes, generated ids or fingerprints, never names.
 */
internal class UnreadableDocuments(
    private val collection: String,
) {
    private val ids = linkedSetOf<String>()

    fun add(id: String) {
        ids += id
    }

    /** Writes the line, if there is anything to say, and starts over for the next run. */
    fun report() {
        if (ids.isEmpty()) return
        logW(LogTag.SYNC, "$collection: ${ids.size} unreadable, first ${ids.first()}")
        ids.clear()
    }
}
