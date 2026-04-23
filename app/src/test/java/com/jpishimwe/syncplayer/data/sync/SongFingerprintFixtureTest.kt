package com.jpishimwe.syncplayer.data.sync

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Authoritative conformance fixture for cross-port fingerprint implementations.
 *
 * The JSON file at `shared/fingerprint-vectors.json` is the source of truth; the JS (YTM
 * extension) and C# (MusicBee plugin) ports assert against it. This test verifies that the
 * Kotlin implementation still produces the same fingerprints for the same inputs. If the
 * fixture is missing, it is generated; if it has drifted, the test fails with a hint to run
 * `./gradlew :app:exportFingerprintVectors` to regenerate.
 *
 * Vectors cover: Turkish dotted-I folding (İstanbul), German ß (Straße), whitespace-only
 * album, leading/trailing-whitespace title + uppercase artist, the bucket-0 boundary
 * (1999ms vs 2000ms), an ASCII baseline, CJK, and a zero-duration edge case.
 */
class SongFingerprintFixtureTest {
    @Test
    fun `fixture matches computed fingerprints`() {
        val computed =
            renderJson(
                VECTORS.map {
                    it to
                        SongFingerprint.compute(it.title, it.artist, it.album, it.durationMs)
                },
            )

        check(FIXTURE_FILE.exists()) {
            "shared/fingerprint-vectors.json is missing. Run ./gradlew :app:exportFingerprintVectors to generate it."
        }

        assertEquals(
            computed,
            FIXTURE_FILE.readText(),
            "shared/fingerprint-vectors.json is stale. Run ./gradlew :app:exportFingerprintVectors to regenerate.",
        )
    }

    private data class Vector(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
    )

    private fun renderJson(entries: List<Pair<Vector, String>>): String =
        buildString {
            append("[\n")
            entries.forEachIndexed { i, (v, fp) ->
                append("  {")
                append("\"title\": ").append(escape(v.title)).append(", ")
                append("\"artist\": ").append(escape(v.artist)).append(", ")
                append("\"album\": ").append(escape(v.album)).append(", ")
                append("\"durationMs\": ").append(v.durationMs).append(", ")
                append("\"fingerprint\": ").append(escape(fp))
                append("}")
                if (i < entries.lastIndex) append(",")
                append("\n")
            }
            append("]\n")
        }

    private fun escape(s: String): String =
        buildString {
            append('"')
            for (c in s) {
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c.code < 0x20 -> append("\\u%04x".format(c.code))
                    else -> append(c)
                }
            }
            append('"')
        }

    companion object {
        private val FIXTURE_FILE = File("../shared/fingerprint-vectors.json")

        private val VECTORS =
            listOf(
                Vector("Song", "Artist", "Album", 200_000L),
                Vector("İstanbul", "a", "b", 200_000L),
                Vector("Straße", "a", "b", 200_000L),
                Vector("Björk", "Björk", "Debut", 180_000L),
                Vector(" trim me ", "A", "  ", 181_999L),
                Vector("x", "y", "z", 1_999L),
                Vector("x", "y", "z", 2_000L),
                Vector("東京", "夢", "夜明け", 240_000L),
                Vector("silent", "none", "none", 0L),
                Vector("epic", "band", "record", 600_000L),
            )
    }
}
