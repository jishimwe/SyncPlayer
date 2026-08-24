package com.jpishimwe.syncplayer.util

import java.text.Normalizer

/** The bucket everything without a Latin A–Z base falls into. Sorts before 'A' naturally (35 < 65). */
const val NON_LETTER_KEY: Char = '#'

/**
 * Groups a leading character under the A–Z letter a reader would look for it under.
 *
 * NFD decomposition strips diacritics (à→A, é→E, ñ→N, ü→U) before uppercasing, so accented
 * characters land on their base letter. Anything without a Latin A–Z base — CJK, Arabic,
 * digits, symbols — falls to [NON_LETTER_KEY].
 *
 * Callers pass `name.first()`, which throws on an empty string. That predates this
 * extraction and is left alone; new call sites should use `firstOrNull() ?: NON_LETTER_KEY`.
 */
fun Char.toLetterKey(): Char {
    val base =
        Normalizer
            .normalize(toString(), Normalizer.Form.NFD)
            .firstOrNull { it.category != CharCategory.NON_SPACING_MARK }
            ?.uppercaseChar() ?: NON_LETTER_KEY
    return if (base in 'A'..'Z') base else NON_LETTER_KEY
}
