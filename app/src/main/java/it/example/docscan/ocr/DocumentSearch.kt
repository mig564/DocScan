package it.example.docscan.ocr

import java.text.Normalizer
import kotlin.math.hypot

/** Un'occorrenza: pagina, riga e caratteri [start, end) nel testo originale della riga. */
data class SearchHit(val page: Int, val line: Int, val start: Int, val end: Int)

/** Esito della ricerca in un documento. */
sealed interface SearchResult {
    /** Il documento non ha le posizioni del testo e va riletto per cercarci dentro. */
    data object NotAvailable : SearchResult

    /** Le occorrenze, in ordine di pagina e di riga; vuoto se non ce ne sono. */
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
 * Ricerca dentro un documento aperto.
 *
 * Il confronto ignora maiuscole, accenti e spazi ripetuti, come si aspetta
 * chi cerca. Le posizioni restituite si riferiscono al testo originale della
 * riga, così l'evidenziazione cade sulle lettere giuste.
 */
object DocumentSearch {

    /**
     * Cerca [query] in tutte le pagine.
     *
     * Pagina per pagina e riga per riga trova ogni occorrenza, senza
     * sovrapposizioni: in "aaaa" la ricerca di "aa" dà due risultati. Un testo
     * spezzato fra due righe non si trova.
     *
     * @param pages il testo delle pagine, o null se il documento non ha le
     *   posizioni
     * @return i risultati con gli indici sul testo originale; elenco vuoto se
     *   [query] è vuota, [SearchResult.NotAvailable] se [pages] è null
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
     * Il riquadro dei caratteri [start, end) di [line]. Si prende la porzione
     * della linea di base che corrisponde a quei caratteri, in proporzione, e
     * la si alza dell'altezza della riga, perpendicolarmente alla sua
     * inclinazione.
     *
     * @param start primo carattere da evidenziare
     * @param end il carattere dopo l'ultimo
     * @return i quattro vertici, in pixel dell'immagine letta
     */
    fun highlight(line: TextLine, start: Int, end: Int): Quad {
        val length = line.text.length.coerceAtLeast(1).toFloat()
        val dx = line.rightX - line.leftX
        val dy = line.rightY - line.leftY
        // Inizio e fine come frazioni della riga: 0 è il bordo sinistro, 1 il destro.
        val t0 = start / length
        val t1 = end / length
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

    /** Testo confrontabile e, per ogni suo carattere, l'indice nel testo originale. */
    private class Normalized(val text: String, val origin: IntArray)

    private val MARKS = Regex("\\p{Mn}+")

    /**
     * Prepara [raw] per il confronto: minuscole, niente accenti, un solo spazio
     * al posto di più spazi. "Perché NO" diventa "perche no".
     *
     * @return il testo preparato, con la posizione di ogni carattere in [raw]
     */
    private fun normalize(raw: String): Normalized {
        val out = StringBuilder()
        val origin = ArrayList<Int>(raw.length)
        raw.forEachIndexed { i, c ->
            if (c.isWhitespace()) {
                // Gli spazi di seguito contano come uno.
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
