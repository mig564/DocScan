package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsParseTest {

    @Test
    fun `il valore salvato acceso si rilegge acceso`() {
        assertTrue(parseReadText(readTextPref(true)))
    }

    @Test
    fun `il valore salvato spento si rilegge spento`() {
        assertFalse(parseReadText(readTextPref(false)))
    }

    @Test
    fun `un valore mancante o sconosciuto lascia il predefinito`() {
        assertTrue(parseReadText(null))
        assertTrue(parseReadText("boh"))
    }

    @Test
    fun `i valori salvati restano quelli gia scritti sui telefoni`() {
        // Cambiarli spegnerebbe o accenderebbe la lettura a chi aggiorna l'app.
        assertEquals("FULL", readTextPref(true))
        assertEquals("OFF", readTextPref(false))
    }
}
