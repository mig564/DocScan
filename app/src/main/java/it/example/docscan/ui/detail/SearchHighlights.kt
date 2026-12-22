package it.example.docscan.ui.detail

import it.example.docscan.ocr.DocumentSearch
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.Quad
import it.example.docscan.ocr.SearchHit

/**
 * [quads] sono nelle coordinate dell'immagine letta, larga [imageWidth]; [current]
 * è l'indice del risultato attuale.
 */
data class PageHighlights(val imageWidth: Int, val quads: List<Quad>, val current: Int?)

/**
 * I riquadri dei risultati, raggruppati per pagina. Un risultato su una pagina o
 * una riga inesistente si salta.
 */
fun searchHighlights(texts: List<PageText?>?, hits: List<SearchHit>, current: Int): Map<Int, PageHighlights> {
    if (texts == null) return emptyMap()
    return hits.withIndex().groupBy { it.value.page }.mapNotNull { (page, pageHits) ->
        val text = texts.getOrNull(page) ?: return@mapNotNull null
        val drawn = pageHits.mapNotNull { (i, h) ->
            text.lines.getOrNull(h.line)?.let { i to DocumentSearch.highlight(it, h.start, h.end) }
        }
        if (drawn.isEmpty()) return@mapNotNull null
        val currentOnPage = drawn.indexOfFirst { it.first == current }.takeIf { it >= 0 }
        page to PageHighlights(text.imageWidth, drawn.map { it.second }, currentOnPage)
    }.toMap()
}
