package com.jpishimwe.syncplayer.util

import java.security.MessageDigest

/**
 * Computes a lower-case SHA-1 hex hash of [input].
 * Used for safe Firestore document IDs when keying by arbitrary strings (e.g. artist variants).
 */
fun sha1Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}
