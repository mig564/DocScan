package it.example.docscan.ui.detail

import it.example.docscan.ocr.DocumentSearch
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.Quad
import it.example.docscan.ocr.SearchHit

/**
 * Riquadri da evidenziare su una pagina, nelle coordinate dell'immagine letta.
 *
 * @param imageWidth larghezza dell'immagine a cui si riferiscono i riquadri
 * @param current indice in [quads] del risultato attuale, disegnato più marcato
 */
data class PageHighlights(val imageWidth: Int, val quads: List<Quad>, val current: Int?)

/**
 * I riquadri dei risultati di ricerca, raggruppati per pagina.
 *
 * Un risultato su una pagina o una riga inesistente si salta. L'indice del
 * risultato attuale si calcola sui riquadri disegnati, così resta giusto.
 *
 * @param current indice in [hits] del risultato attuale
 * @param texts il testo delle pagine, o null se il documento non ha le posizioni
 * @return i riquadri per numero di pagina, da 0; una pagina senza risultati non
 *   compare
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
