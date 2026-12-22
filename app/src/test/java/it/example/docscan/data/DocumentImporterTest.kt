package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Misure delle pagine di un PDF importato: troppo piccole non si leggono, troppo grandi riempiono la memoria. */
class DocumentImporterTest {

    @Test
    fun `un A4 si disegna a 200 dpi`() {
        assertEquals(1653 to 2339, DocumentImporter.renderSize(595, 842))
    }

    @Test
    fun `una pagina enorme si riduce senza deformarsi`() {
        assertEquals(1754 to 3508, DocumentImporter.renderSize(5000, 10000))
    }

    @Test
    fun `una striscia sottilissima resta larga almeno un pixel`() {
        val (width, height) = DocumentImporter.renderSize(1, 14400)
        assertTrue(width >= 1)
        assertEquals(3508, height)
    }
}
