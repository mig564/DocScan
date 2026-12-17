package it.example.docscan.data

import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.TextLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Il file con le posizioni del testo di ogni pagina: se non torna uguale,
 * ricerca evidenziata e PDF selezionabile sbagliano posto senza dirlo.
 */
class PageTextFileTest {

    private val pages = listOf(
        PageText(
            imageWidth = 2000,
            imageHeight = 2828,
            lines = listOf(
                TextLine("Totale da pagare 77,70 €", 120f, 900f, 1400f, 930f, 42f),
                TextLine("Scadenza 15/01/2027", 120f, 980f, 800f, 980f, 38f),
            ),
        ),
        null,
    )

    @Test
    fun `quello che si scrive si rilegge uguale`() {
        assertEquals(pages, PageTextFile.decode(PageTextFile.encode(pages)))
    }

    @Test
    fun `una versione sconosciuta non si legge`() {
        assertNull(PageTextFile.decode("""{"v":9,"pages":[]}""".toByteArray()))
    }

    @Test
    fun `un file rovinato non si legge`() {
        assertNull(PageTextFile.decode("non è json".toByteArray()))
    }
}
