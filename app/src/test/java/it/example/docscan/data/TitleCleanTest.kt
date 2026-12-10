package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pulizia dei titoli, che diventano anche nomi di file.
 *
 * Il titolo finisce nel nome del PDF esportato e condiviso: un carattere
 * vietato lì fa fallire l'esportazione o crea una sottocartella inattesa.
 */
class TitleCleanTest {

    @Test
    fun `i caratteri vietati nei nomi file diventano trattini bassi`() {
        assertEquals("Fattura 2026_07", ArchiveRules.cleanTitle("Fattura 2026/07"))
        assertEquals("a_b_c_d_e_f_g_h_i", ArchiveRules.cleanTitle("a/b\\c:d*e?f\"g<h>i"))
        assertEquals("riga_due", ArchiveRules.cleanTitle("riga\ndue"))
    }

    @Test
    fun `spazi ai bordi via, vuoto se non resta nulla`() {
        assertEquals("Bolletta", ArchiveRules.cleanTitle("  Bolletta  "))
        assertEquals("", ArchiveRules.cleanTitle("   "))
    }

    @Test
    fun `la lunghezza si ferma al limite senza lasciare spazi in coda`() {
        val lungo = "x".repeat(59) + " " + "y".repeat(100)
        assertEquals("x".repeat(59), ArchiveRules.cleanTitle(lungo, maxLength = 60))
        assertTrue(ArchiveRules.cleanTitle("z".repeat(500)).length <= ArchiveRules.MAX_TITLE_LENGTH)
    }

    @Test
    fun `un titolo pulito numerato resta valido`() {
        val taken = setOf("fattura 2026_07")
        assertEquals("Fattura 2026_07 (2)", ArchiveRules.uniqueTitle(ArchiveRules.cleanTitle("Fattura 2026/07"), taken))
    }
}
