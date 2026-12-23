package it.example.docscan.ocr

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Una parola: la riga, contata dall'alto, e i suoi caratteri [start, end) dentro la riga. */
data class WordSpot(val line: Int, val start: Int, val end: Int) : Comparable<WordSpot> {
    override fun compareTo(other: WordSpot): Int = compareValuesBy(this, other, { it.line }, { it.start })
}

/**
 * Il testo scelto su una pagina, dalla parola [first] alla parola [last] comprese.
 *
 * @param everything vero per "Seleziona tutto"
 */
data class TextSelection(val first: WordSpot, val last: WordSpot, val everything: Boolean = false) {
    companion object {
        /** Le due parole possono arrivare in qualsiasi ordine. */
        fun between(a: WordSpot, b: WordSpot) = TextSelection(minOf(a, b), maxOf(a, b))
    }
}

/**
 * Il testo di una pagina da scegliere con il dito. Si sceglie a parole intere perché
 * dentro una riga la posizione dei caratteri è solo stimata. Punti e distanze sono
 * in pixel dell'immagine letta dall'OCR.
 */
class SelectableText(page: PageText) {

    val imageWidth: Int = page.imageWidth

    /** L'OCR non legge sempre dall'alto in basso, quindi le righe si riordinano. */
    private val lines: List<PlacedLine> = inReadingOrder(page.lines.filter { it.text.isNotBlank() })

    /** La parola nel punto toccato, o null se lì intorno, entro [slack], non c'è testo. */
    fun wordAt(x: Float, y: Float, slack: Float): WordSpot? =
        closestWord(x, y) { it.along <= slack && it.across <= slack }

    /** La parola più vicina al punto, a qualsiasi distanza. Null se la pagina è senza testo. */
    fun nearestWord(x: Float, y: Float): WordSpot? = closestWord(x, y) { true }

    /** Tutto il testo della pagina, o null se non ce n'è. */
    fun all(): TextSelection? {
        if (lines.isEmpty()) return null
        return TextSelection(wordsOf(0).first(), wordsOf(lines.lastIndex).last(), everything = true)
    }

    /** Un riquadro per ogni riga scelta, nell'ordine di lettura. */
    fun quads(selection: TextSelection): List<Quad> =
        parts(selection) { line, start, end -> DocumentSearch.highlight(line, start, end) }

    /** Il testo da copiare, con le righe divise da un a capo. */
    fun text(selection: TextSelection): String =
        parts(selection) { line, start, end -> line.text.substring(start, end) }.joinToString("\n")

    /**
     * Chiama [use] su ogni riga scelta, con l'inizio e la fine della parte scelta. Se
     * la selezione comincia e finisce nella stessa colonna, le righe delle colonne
     * accanto restano fuori.
     */
    private fun <T> parts(selection: TextSelection, use: (TextLine, Int, Int) -> T): List<T> {
        val (first, last) = selection
        val left = min(lines[first.line].left, lines[last.line].left)
        val right = max(lines[first.line].right, lines[last.line].right)
        return (first.line..last.line)
            .filter { selection.everything || lines[it].left < right && lines[it].right > left }
            .map { index ->
                val line = lines[index].line
                val start = if (index == first.line) first.start else 0
                val end = if (index == last.line) last.end else line.text.length
                use(line, start, end)
            }
    }

    private fun closestWord(x: Float, y: Float, accept: (Distance) -> Boolean): WordSpot? {
        val (index, distance) = lines
            .mapIndexed { i, placed -> i to distance(placed.line, x, y) }
            .filter { accept(it.second) }
            .minByOrNull { hypot(it.second.along, it.second.across * ACROSS_WEIGHT) }
            ?: return null
        val text = lines[index].line.text
        return wordsOf(index).minByOrNull {
            outside(distance.position, DocumentSearch.position(text, it.start), DocumentSearch.position(text, it.end))
        }
    }

    private fun wordsOf(line: Int): List<WordSpot> =
        WORD.findAll(lines[line].line.text).map { WordSpot(line, it.range.first, it.range.last + 1) }.toList()

    /**
     * Una riga con il suo posto sulla pagina raddrizzata: [left] e [right] nel verso
     * della scrittura, [middle] dall'alto in basso.
     */
    private class PlacedLine(val line: TextLine, val left: Float, val right: Float, val middle: Float)

    /**
     * Quanto un punto è fuori dalla riga, nel verso della scrittura ([along]) e
     * nell'altro ([across]). [position] è il punto della riga: 0 l'inizio, 1 la fine.
     */
    private class Distance(val along: Float, val across: Float, val position: Float)

    private companion object {
        val WORD = Regex("\\S+")

        // Trascinando, una riga alla stessa altezza del dito vince su una più vicina
        // ma più in alto o più in basso.
        const val ACROSS_WEIGHT = 8f

        /** Dall'alto in basso e, alla stessa altezza, da sinistra a destra. */
        fun inReadingOrder(lines: List<TextLine>): List<PlacedLine> {
            // La direzione della scrittura in tutta la pagina, che può essere storta.
            val dx = lines.sumOf { (it.rightX - it.leftX).toDouble() }.toFloat()
            val dy = lines.sumOf { (it.rightY - it.leftY).toDouble() }.toFloat()
            val length = hypot(dx, dy)
            val ux = if (length > 0f) dx / length else 1f
            val uy = if (length > 0f) dy / length else 0f
            val placed = lines.map {
                val centerX = (it.leftX + it.rightX) / 2f
                val centerY = (it.leftY + it.rightY) / 2f
                PlacedLine(
                    line = it,
                    left = it.leftX * ux + it.leftY * uy,
                    right = it.rightX * ux + it.rightY * uy,
                    middle = centerY * ux - centerX * uy - it.height / 2f,
                )
            }
            val rows = mutableListOf<MutableList<PlacedLine>>()
            placed.sortedBy { it.middle }.forEach { next ->
                val row = rows.lastOrNull()
                if (row != null && next.middle - row.first().middle < row.first().line.height / 2f) {
                    row += next
                } else {
                    rows += mutableListOf(next)
                }
            }
            return rows.flatMap { row -> row.sortedBy { it.left } }
        }

        /** Segue l'inclinazione della riga, quindi vale anche per una pagina storta. */
        fun distance(line: TextLine, x: Float, y: Float): Distance {
            val dx = line.rightX - line.leftX
            val dy = line.rightY - line.leftY
            val length = hypot(dx, dy).coerceAtLeast(1f)
            val px = x - line.leftX
            val py = y - line.leftY
            val along = (px * dx + py * dy) / length
            val up = (px * dy - py * dx) / length
            return Distance(outside(along, 0f, length), outside(up, 0f, line.height), along / length)
        }

        /** Di quanto [value] esce dall'intervallo, 0 se è dentro. */
        fun outside(value: Float, from: Float, to: Float): Float = max(0f, max(from - value, value - to))
    }
}
