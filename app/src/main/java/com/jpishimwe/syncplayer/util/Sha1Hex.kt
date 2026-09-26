package com.jpishimwe.syncplayer.util

import java.security.MessageDigest

/**
 * Lower-case SHA-1 hex of [input]. Keys Firestore documents by an arbitrary string -- an artist
 * variant can hold `/`, `.`, `#`, `[` or `]`, all illegal or awkward in a document id.
 */
fun sha1Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}
