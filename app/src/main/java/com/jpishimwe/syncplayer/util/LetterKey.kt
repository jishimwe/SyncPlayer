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
 * extraction and is left alone; new call sites should use the [String] overload instead.
 */
fun Char.toLetterKey(): Char {
    val base =
        Normalizer
            .normalize(toString(), Normalizer.Form.NFD)
            .firstOrNull { it.category != CharCategory.NON_SPACING_MARK }
            ?.uppercaseChar() ?: NON_LETTER_KEY
    return if (base in 'A'..'Z') base else NON_LETTER_KEY
}

/** The letter key of the leading character. Empty names are rare but legal, and bucket under '#'. */
fun String.toLetterKey(): Char = firstOrNull()?.toLetterKey() ?: NON_LETTER_KEY

/** One unbroken stretch of a list whose items share a letter key. */
data class LetterRun(
    val letter: Char,
    val startIndex: Int,
    val size: Int,
)

/**
 * Walks the list once and records every stretch over which [letterKey] holds steady.
 *
 * **Deliberately a scan and not a `groupBy`.** Grouping assumes each key occupies one contiguous
 * stretch, and the library's sorts do not guarantee that: they order by raw string, so every
 * uppercase initial precedes every lowercase one ("deadmau5" after "ZZ Top"), and an accented
 * initial sorts past 'z' while [toLetterKey] folds it back onto A–Z. `groupBy` would silently
 * stitch those separated stretches together, so the rendered order would no longer match the list
 * it was built from and positions taken from it would address the wrong items. A scan preserves
 * the list exactly; a letter that really does occur twice simply yields two runs, which is the
 * truth about the order.
 *
 * Runs tile the list: `startIndex` of the first is 0, each subsequent one starts where the last
 * ended, and the sizes sum to `size`.
 */
fun <T> List<T>.letterRuns(letterKey: (T) -> Char): List<LetterRun> {
    val items = this
    if (items.isEmpty()) return emptyList()
    return buildList {
        var letter = letterKey(items[0])
        var start = 0
        for (index in 1..items.lastIndex) {
            val next = letterKey(items[index])
            if (next != letter) {
                add(LetterRun(letter, start, index - start))
                letter = next
                start = index
            }
        }
        add(LetterRun(letter, start, items.size - start))
    }
}
