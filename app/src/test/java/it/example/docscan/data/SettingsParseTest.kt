package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsParseTest {

    @Test
    fun oldReadingChoicesTurnTheSwitchOn() {
        assertTrue(parseReadText("FULL"))
        assertTrue(parseReadText("TEXT_ONLY"))
    }

    @Test
    fun missingOrUnknownValueKeepsTheDefault() {
        assertTrue(parseReadText(null))
        assertTrue(parseReadText("boh"))
    }

    @Test
    fun offStaysOff() {
        assertFalse(parseReadText("OFF"))
    }

    @Test
    fun switchIsSavedAsValuesOlderVersionsRead() {
        assertEquals("FULL", readTextPref(true))
        assertEquals("OFF", readTextPref(false))
    }

    @Test
    fun `scorrimento pagine - orizzontale se manca o non si riconosce`() {
        assertEquals(PageScroll.HORIZONTAL, parsePageScroll(null))
        assertEquals(PageScroll.HORIZONTAL, parsePageScroll("boh"))
        assertEquals(PageScroll.VERTICAL, parsePageScroll("VERTICAL"))
    }
}
