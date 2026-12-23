package it.example.docscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class PageTextTest {

    private fun page(vararg texts: String) = PageText(
        imageWidth = 100,
        imageHeight = 100,
        lines = texts.map { TextLine(it, 0f, 0f, 10f, 0f, 5f) },
    )

    @Test
    fun `le righe di tutte le pagine si leggono in ordine`() {
        val pages = listOf(page("uno", "due"), page("tre"))
        assertEquals(listOf("uno", "due", "tre"), pages.allLines())
    }

    @Test
    fun `le pagine non lette si saltano`() {
        val pages = listOf(page("uno"), null, page("due"))
        assertEquals(listOf("uno", "due"), pages.allLines())
    }

    @Test
    fun `il testo per la ricerca non ha righe vuote`() {
        val pages = listOf(page(" uno ", "  "), null, page("due"))
        assertEquals("uno\ndue", pages.searchText())
    }
}
