package com.buildplan.preview

import com.buildplan.preview.ui.KeyEditing
import com.buildplan.preview.ui.Shift
import com.buildplan.preview.ui.TextChange
import com.buildplan.preview.ui.backspacePause
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1415: what a key of the cost card's own keyboard does to a text. */
class KeyEditingTest {
    private fun insert(text: String, at: Int, typed: String, max: Int = 120, to: Int = at) =
        KeyEditing.insert(text, at, to, typed, max)?.let { it.on(text) to it.caret }

    @Test
    fun `a letter goes in at the caret, or in place of the selection`() {
        assertEquals("ława" to 1, insert("awa", 0, "ł"))
        assertEquals("ławy" to 2, insert("ływy", 1, "a", to = 2))
        // a selection made backwards is the same selection
        assertEquals("ła" to 2, KeyEditing.insert("ływy", 4, 1, "a", 120)?.let { it.on("ływy") to it.caret })
    }

    @Test
    fun `a full field takes nothing more and never half a character`() {
        for (max in listOf(120, 40, 1000)) {
            val full = "a".repeat(max)
            assertNull(insert(full, max, "b", max))
            assertEquals(max, insert(full, 0, "b", max, to = 1)!!.first.length)
            assertEquals(max, insert(full.dropLast(3), 5, "wklejone", max)!!.first.length)
        }
        assertNull("an emoji is two units and only one is left", insert("abcd", 4, "🧱", 5))
        assertEquals("abcd🧱" to 6, insert("abcd", 4, "🧱🧱", 7))
    }

    @Test
    fun `backspace takes one whole character`() {
        fun back(text: String, at: Int = text.length, to: Int = at) = KeyEditing.backspace(text, at, to)?.on(text)
        assertNull(back(""))
        assertNull(back("abc", 0))
        assertEquals("cegł", back("cegła"))
        assertEquals("mur ", back("mur 🧱"))
        assertEquals("one character written as a letter and its mark", "z", back("zz\u0307"))
        assertEquals("ac", back("abbc", 1, 3))
    }

    @Test
    fun `a long backspace takes words`() {
        assertEquals("Klej do ", KeyEditing.deleteWord("Klej do pustaków  ", 18, 18)!!.on("Klej do pustaków  "))
        assertNull(KeyEditing.deleteWord("Klej", 0, 0))
        val pauses = (1..18).map(::backspacePause)
        assertTrue("it only ever quickens", pauses.zipWithNext().all { (a, b) -> b <= a })
        assertEquals(35L, pauses.last())
    }

    @Test
    fun `the caret steps over whole characters and stops at the ends`() {
        assertEquals(3, KeyEditing.step("a🧱b", 1, 1))
        assertEquals(1, KeyEditing.step("a🧱b", 3, -1))
        assertEquals(4, KeyEditing.step("a🧱b", 0, 99))
        assertEquals(0, KeyEditing.step("a🧱b", 4, -99))
        assertEquals(0, KeyEditing.step("", 0, 1))
    }

    @Test
    fun `a sentence starts with a capital, an abbreviation does not end one`() {
        fun starts(text: String) = KeyEditing.sentenceStart(text, text.length)
        assertTrue(starts(""))
        assertTrue(starts("  "))
        assertTrue(starts("Zapłacone. "))
        assertTrue(starts("Zapłacone!\n"))
        assertTrue(starts("Czy z VAT? „"))
        assertFalse(starts("Zapłacone."))
        assertFalse(starts("pustaki "))
        assertFalse(starts("100 szt. "))
        assertFalse(starts("np. "))
        assertTrue("the caret put back at the start", KeyEditing.sentenceStart("pustaki", 0))
    }

    @Test
    fun `shift is on for one letter, off, or locked by a second tap`() {
        assertEquals(Shift.ONCE, KeyEditing.shiftTap(Shift.OFF, again = false))
        assertEquals("the automatic capital can be refused", Shift.OFF, KeyEditing.shiftTap(Shift.ONCE, again = false))
        assertEquals(Shift.LOCK, KeyEditing.shiftTap(Shift.OFF, again = true))
        assertEquals(Shift.LOCK, KeyEditing.shiftTap(Shift.ONCE, again = true))
        assertEquals(Shift.OFF, KeyEditing.shiftTap(Shift.LOCK, again = false))
        assertEquals(Shift.OFF, KeyEditing.shiftTap(Shift.LOCK, again = true))
    }

    @Test
    fun `a unit stands off its figure`() {
        fun unit(text: String, unit: String, max: Int = 120) = KeyEditing.unit(text, text.length, text.length, unit, max)?.on(text)
        assertEquals("Pustaki 25 cm", unit("Pustaki 25", "cm"))
        assertEquals("Pustaki 25 cm", unit("Pustaki 25 ", "cm"))
        assertEquals("m²", unit("", "m²"))
        assertNull("no half of a unit", unit("12345", "m²", 7))
    }

    @Test
    fun `a quantity is typed as figures with one comma and three places`() {
        fun type(keys: String) = keys.fold("") { text, key -> KeyEditing.figure(text, text.length, text.length, key, 16)?.on(text) ?: text }
        assertEquals("2,5", type("2,5"))
        assertEquals("0,125", type(",1259"))
        assertEquals("5", type("05"))
        assertEquals("0,5", type("0,,5"))
        assertEquals("123456789012", type("1234567890123"))
        assertNull(KeyEditing.figure("2.5", 3, 3, ',', 16))
    }

    @Test
    fun `an overlong paste loses its own end, not the text around it`() {
        // "ab" + pasted "XXXX" + "cd" in a field of 6
        assertEquals(4 until 6, KeyEditing.overflow("abXXXXcd", 2, 6, 2))
        assertNull(KeyEditing.overflow("ab", 0, 2, 0))
        assertEquals("never half an emoji", 0 until 2, KeyEditing.overflow("🧱cd", 0, 2, 1))
        assertEquals(TextChange(1, 2, "x"), KeyEditing.insert("abc", 1, 2, "x", 3))
    }
}
