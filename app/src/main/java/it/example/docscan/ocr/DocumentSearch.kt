package it.example.docscan.ocr

import it.example.docscan.data.PdfWriter
import java.text.Normalizer
import kotlin.math.hypot

/** Un'occorrenza: pagina, riga e caratteri [start, end) nel testo originale della riga. */
data class SearchHit(val page: Int, val line: Int, val start: Int, val end: Int)

sealed interface SearchResult {
    /** Il documento non ha le posizioni del testo e va riletto per cercarci dentro. */
    data object NotAvailable : SearchResult

    data class Hits(val hits: List<SearchHit>) : SearchResult
}

/**
 * Quadrilatero da evidenziare, in pixel dell'immagine letta dall'OCR. I
 * vertici vanno in senso orario dal basso a sinistra: basso sinistra, alto
 * sinistra, alto destra, basso destra.
 */
data class Quad(
    val x0: Float, val y0: Float,
    val x1: Float, val y1: Float,
    val x2: Float, val y2: Float,
    val x3: Float, val y3: Float,
)

/**
 * Ricerca dentro un documento aperto, senza distinguere maiuscole, accenti e spazi
 * ripetuti. Le posizioni si riferiscono al testo originale della riga.
 */
object DocumentSearch {

    /**
     * Cerca [query] riga per riga, senza sovrapposizioni. Un testo spezzato fra due
     * righe non si trova.
     */
    fun find(pages: List<PageText?>?, query: String): SearchResult {
        if (pages == null) return SearchResult.NotAvailable
        val needle = normalize(query).text.trim()
        if (needle.isEmpty()) return SearchResult.Hits(emptyList())
        val hits = mutableListOf<SearchHit>()
        pages.forEachIndexed { p, page ->
            page?.lines?.forEachIndexed { l, line ->
                val norm = normalize(line.text)
                var from = norm.text.indexOf(needle)
                while (from >= 0) {
                    val last = from + needle.length - 1
                    hits += SearchHit(p, l, norm.origin[from], norm.origin[last] + 1)
                    from = norm.text.indexOf(needle, from + needle.length)
                }
            }
        }
        return SearchResult.Hits(hits)
    }

    /**
     * Il riquadro dei caratteri [start, end) di [line], con l'inclinazione della
     * riga.
     */
    fun highlight(line: TextLine, start: Int, end: Int): Quad {
        val dx = line.rightX - line.leftX
        val dy = line.rightY - line.leftY
        val t0 = position(line.text, start)
        val t1 = position(line.text, end)
        val bx0 = line.leftX + dx * t0
        val by0 = line.leftY + dy * t0
        val bx1 = line.leftX + dx * t1
        val by1 = line.leftY + dy * t1
        // Direzione verso l'alto, perpendicolare alla linea di base. La y
        // cresce verso il basso, quindi per una riga dritta vale (0, -1).
        val norm = hypot(dx, dy).takeIf { it > 0f } ?: 1f
        val ux = dy / norm * line.height
        val uy = -dx / norm * line.height
        return Quad(bx0, by0, bx0 + ux, by0 + uy, bx1 + ux, by1 + uy, bx1, by1)
    }

    /**
     * A che punto della riga comincia il carattere [index]: 0 è il bordo sinistro, 1 il
     * destro. L'OCR non lo dice, quindi si stima con le larghezze dell'Helvetica: una
     * "i" occupa meno di una "m", e fra un carattere tipografico e l'altro cambia poco.
     */
    fun position(text: String, index: Int): Float {
        val whole = PdfWriter.helveticaWidth(PdfWriter.winAnsi(text))
        if (whole == 0) return 0f
        return PdfWriter.helveticaWidth(PdfWriter.winAnsi(text.substring(0, index))) / whole.toFloat()
    }

    /** Testo confrontabile e, per ogni suo carattere, l'indice nel testo originale. */
    private class Normalized(val text: String, val origin: IntArray)

    private val MARKS = Regex("\\p{Mn}+")

    /** Minuscole, niente accenti, un solo spazio: "Perché NO" diventa "perche no". */
    private fun normalize(raw: String): Normalized {
        val out = StringBuilder()
        val origin = ArrayList<Int>(raw.length)
        raw.forEachIndexed { i, c ->
            if (c.isWhitespace()) {
                if (out.lastOrNull() != ' ') {
                    out.append(' ')
                    origin += i
                }
            } else {
                Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
                    .replace(MARKS, "")
                    .lowercase()
                    .forEach { f ->
                        out.append(f)
                        origin += i
                    }
            }
        }
        return Normalized(out.toString(), origin.toIntArray())
    }
}
