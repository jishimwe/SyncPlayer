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
}
