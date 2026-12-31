package com.jpishimwe.syncplayer.data.sync

import java.math.BigDecimal
import java.math.BigInteger

/**
 * An exact, variable-length fractional rank. A key can be inserted even when concurrent edits
 * produced the same rank, because the occurrence id participates in the ordering.
 */
internal data class PlaylistOrderKey(
    val parts: List<BigDecimal>,
) {
    init {
        require(parts.isNotEmpty())
    }

    internal fun rank(entry: String): List<BigDecimal> {
        // Fixed-width digits preserve the string's lexicographic order, including prefixes.
        val digits =
            entry.fold(BigInteger.ZERO) { value, character ->
                value.shiftLeft(ID_DIGIT_BITS).add(BigInteger.valueOf(character.code.toLong() + 1))
            }
        val denominator = BigInteger.ONE.shiftLeft(entry.length * ID_DIGIT_BITS)
        return parts + BigDecimal(digits).divide(BigDecimal(denominator))
    }

    override fun toString(): String =
        parts.joinToString(":") {
            it.stripTrailingZeros().toPlainString()
        }

    companion object {
        private const val ID_DIGIT_BITS = 17
        private val DECIMAL = Regex("-?[0-9]+(?:\\.[0-9]+)?")

        fun initial(position: Int): PlaylistOrderKey =
            PlaylistOrderKey(listOf(position.toBigDecimal()))

        fun decode(value: String): PlaylistOrderKey? {
            val parts =
                value.split(':').map {
                    if (!it.matches(DECIMAL)) return null
                    it.toBigDecimalOrNull() ?: return null
                }
            return PlaylistOrderKey(parts)
        }

        fun between(
            before: PlaylistEntry?,
            after: PlaylistEntry?,
        ): PlaylistOrderKey {
            if (before == null) {
                return PlaylistOrderKey(
                    listOf(
                        (after?.key?.parts?.first() ?: BigDecimal.ONE) - BigDecimal.ONE,
                    ),
                )
            }
            if (after ==
                null
            ) {
                return PlaylistOrderKey(listOf(before.key.parts.first() + BigDecimal.ONE))
            }

            val lower = before.key.rank(before.id)
            val upper = after.key.rank(after.id)
            require(compareRanks(lower, upper) < 0)
            val prefix = mutableListOf<BigDecimal>()
            for (index in 0 until maxOf(lower.size, upper.size)) {
                val a = lower.getOrElse(index) { BigDecimal.ZERO }
                val b = upper.getOrElse(index) { BigDecimal.ZERO }
                if (a.compareTo(b) == 0) {
                    prefix += a
                } else {
                    return PlaylistOrderKey(prefix + (a + b).divide(BigDecimal.valueOf(2)))
                }
            }
            error("Different entries must have different ranks")
        }
    }
}

internal fun compareRanks(
    left: List<BigDecimal>,
    right: List<BigDecimal>,
): Int {
    for (index in 0 until maxOf(left.size, right.size)) {
        val compared =
            left
                .getOrElse(index) { BigDecimal.ZERO }
                .compareTo(right.getOrElse(index) { BigDecimal.ZERO })
        if (compared != 0) return compared
    }
    return 0
}
