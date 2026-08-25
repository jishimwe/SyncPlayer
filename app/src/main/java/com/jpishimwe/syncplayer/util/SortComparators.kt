package com.jpishimwe.syncplayer.util

import java.text.Collator

/**
 * A fresh, locale-aware, case-insensitive [Comparator] for the library's text sorts.
 *
 * Comparing raw `String`s compares UTF-16 code units, so every uppercase initial sorts before
 * every lowercase one ("deadmau5" lands after "ZZ Top") and an accented initial sorts past 'z'
 * entirely. Since task 16g the letter headers render the list honestly, so that comparator bug
 * surfaces as a second run of the same letter near the bottom of the list — a bug in the
 * comparators, not the headers.
 *
 * Strength is pinned to [Collator.SECONDARY] explicitly, rather than relying on the platform
 * default: it treats case as insignificant (so "deadmau5" and "ZZ Top" compare by letter, not by
 * case) while keeping accents distinct from their base letter (so an accented initial still sorts
 * as itself, not folded onto the plain letter the way [toLetterKey] deliberately folds it for
 * grouping).
 *
 * `Collator` instances are **not thread-safe**, so this returns a new instance on every call
 * rather than sharing one mutable instance across the concurrent flows that sort with it. Callers
 * should call it once per sort, not hoist the result into a shared `val`.
 */
fun localeAwareComparator(): Comparator<String> {
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
    return Comparator { left, right -> collator.compare(left, right) }
}

/**
 * Sorts by [selector] with [localeAwareComparator], so the eleven text-sort call sites this
 * replaces read as one line each instead of re-deriving `sortedWith(compareBy(...))` per site.
 */
fun <T> Iterable<T>.sortedByLocale(selector: (T) -> String): List<T> =
    sortedWith(compareBy(localeAwareComparator(), selector))
