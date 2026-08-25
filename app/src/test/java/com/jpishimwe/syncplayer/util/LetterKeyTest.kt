package com.jpishimwe.syncplayer.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The behaviour lived in three private copies before Wave 2 task 16a extracted it, so this
 * is the first time it is tested at all.
 */
class LetterKeyTest {
    @Test
    fun `uppercase letter passes through`() {
        assertEquals('A', 'A'.toLetterKey())
        assertEquals('Z', 'Z'.toLetterKey())
    }

    @Test
    fun `lowercase letter is uppercased`() {
        assertEquals('A', 'a'.toLetterKey())
        assertEquals('Q', 'q'.toLetterKey())
    }

    @Test
    fun `diacritics fold to their base letter`() {
        assertEquals('A', 'à'.toLetterKey())
        assertEquals('E', 'é'.toLetterKey())
        assertEquals('N', 'ñ'.toLetterKey())
        assertEquals('U', 'ü'.toLetterKey())
        assertEquals('O', 'Ö'.toLetterKey())
        assertEquals('C', 'ç'.toLetterKey())
    }

    @Test
    fun `digits fall to the non-letter key`() {
        assertEquals(NON_LETTER_KEY, '0'.toLetterKey())
        assertEquals(NON_LETTER_KEY, '9'.toLetterKey())
    }

    @Test
    fun `symbols and whitespace fall to the non-letter key`() {
        assertEquals(NON_LETTER_KEY, '!'.toLetterKey())
        assertEquals(NON_LETTER_KEY, '('.toLetterKey())
        assertEquals(NON_LETTER_KEY, ' '.toLetterKey())
    }

    @Test
    fun `non-latin scripts fall to the non-letter key`() {
        assertEquals(NON_LETTER_KEY, '日'.toLetterKey())
        assertEquals(NON_LETTER_KEY, 'ア'.toLetterKey())
        assertEquals(NON_LETTER_KEY, 'م'.toLetterKey())
        assertEquals(NON_LETTER_KEY, 'Я'.toLetterKey())
        assertEquals(NON_LETTER_KEY, 'Ω'.toLetterKey())
    }

    @Test
    fun `non-letter key sorts before A`() {
        // What lets the '#' bucket land at the top of an ascending letter list for free.
        assert(NON_LETTER_KEY < 'A')
    }

    @Test
    fun `string key reads the leading character`() {
        assertEquals('A', "Apple".toLetterKey())
        assertEquals('E', "Émile".toLetterKey())
    }

    @Test
    fun `empty string buckets under the non-letter key instead of throwing`() {
        assertEquals(NON_LETTER_KEY, "".toLetterKey())
    }
}

/** Task 16's sticky letter headers are built from these runs. */
class LetterRunsTest {
    private fun runsOf(vararg names: String) = names.toList().letterRuns { it.toLetterKey() }

    @Test
    fun `empty list has no runs`() {
        assertEquals(emptyList<LetterRun>(), emptyList<String>().letterRuns { it.toLetterKey() })
    }

    @Test
    fun `a single run covers the whole list`() {
        assertEquals(listOf(LetterRun('A', 0, 3)), runsOf("Ant", "Ape", "Axe"))
    }

    @Test
    fun `each change of letter starts a new run`() {
        assertEquals(
            listOf(LetterRun('A', 0, 2), LetterRun('B', 2, 1), LetterRun('C', 3, 2)),
            runsOf("Ant", "Ape", "Bee", "Cat", "Cow"),
        )
    }

    @Test
    fun `a letter that occurs twice yields two runs rather than being merged`() {
        // The whole reason this scans instead of grouping: the library sorts by raw string, so
        // "deadmau5" lands after "ZZ Top" and D genuinely heads two separate stretches. Merging
        // them would reorder the rendered list away from the list the indices address.
        assertEquals(
            listOf(LetterRun('D', 0, 1), LetterRun('Z', 1, 1), LetterRun('D', 2, 1)),
            runsOf("Doves", "ZZ Top", "deadmau5"),
        )
    }

    @Test
    fun `runs tile the list with no gap or overlap`() {
        val names = listOf("Ant", "Ape", "Bee", "9 to 5", "Cat", "cave", "Émile")
        val runs = names.letterRuns { it.toLetterKey() }

        assertEquals(0, runs.first().startIndex)
        assertEquals(names.size, runs.sumOf { it.size })
        runs.zipWithNext { left, right ->
            assertEquals(left.startIndex + left.size, right.startIndex)
        }
    }

    @Test
    fun `non-letter names bucket into their own run`() {
        assertEquals(
            listOf(LetterRun(NON_LETTER_KEY, 0, 2), LetterRun('A', 2, 1)),
            runsOf("9 to 5", "!!!", "Ant"),
        )
    }
}
