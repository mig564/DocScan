package it.example.docscan.ui.detail

import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.SearchHit
import it.example.docscan.ocr.TextLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Riquadri da disegnare per i risultati di una ricerca, pagina per pagina. */
class SearchHighlightsTest {

    private fun page(vararg lines: String) =
        PageText(1000, 1414, lines.map { TextLine(it, 0f, 100f, 200f, 100f, 20f) })

    private val texts = listOf(page("Scadenza", "Totale"), null, page("Scadenza due volte scadenza"))

    private val hits = listOf(SearchHit(0, 0, 0, 8), SearchHit(2, 0, 0, 8), SearchHit(2, 0, 19, 27))

    @Test
    fun `ogni pagina ha i suoi riquadri e il risultato attuale e quello giusto`() {
        val map = searchHighlights(texts, hits, current = 2)
        assertEquals(setOf(0, 2), map.keys)
        assertEquals(1, map.getValue(0).quads.size)
        assertNull(map.getValue(0).current)
        assertEquals(2, map.getValue(2).quads.size)
        assertEquals(1, map.getValue(2).current)
        assertEquals(1000, map.getValue(2).imageWidth)
    }

    @Test
    fun `senza testo o senza risultati non si evidenzia nulla`() {
        assertTrue(searchHighlights(null, hits, current = 0).isEmpty())
        assertTrue(searchHighlights(texts, emptyList(), current = 0).isEmpty())
    }

    @Test
    fun `un risultato su una riga che non c'e si salta senza spostare l'attuale`() {
        val map = searchHighlights(texts, listOf(SearchHit(2, 9, 0, 3), SearchHit(2, 0, 0, 8)), current = 1)
        assertEquals(1, map.getValue(2).quads.size)
        assertEquals(0, map.getValue(2).current)
    }
}
