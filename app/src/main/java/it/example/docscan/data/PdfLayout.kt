package it.example.docscan.data

import it.example.docscan.data.PdfWriter.Rect
import it.example.docscan.data.PdfWriter.TextRun
import it.example.docscan.ocr.PageText
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Dove vanno immagini e testo nelle pagine del PDF con testo selezionabile.
 *
 * Segue le stesse regole del PDF disegnato da Android ([PdfBuilder] e
 * [A4Composer]) per pagina, posizioni e scala. Cambia solo il modo di
 * scrivere il file, quindi a vista i due metodi danno pagine identiche.
 *
 * Contiene solo calcoli, e i test girano sulla JVM.
 */
object PdfLayout {

    // A4 in punti PostScript, a 72 dpi, arrotondato come nel PDF di Android.
    const val A4_SHORT = 595f
    const val A4_LONG = 842f

    /**
     * Altezza della linea di base sopra il lato basso del riquadro letto, in
     * frazioni dell'altezza del riquadro. Sotto la linea di base scendono le
     * gambe di g, p, q.
     */
    private const val BASELINE_RISE = 0.2f

    /** Sotto questa inclinazione, in gradi, una riga si scrive intera e inclinata. */
    private const val WHOLE_LINE_MAX_ANGLE = 1f

    /**
     * Fino a questa inclinazione una riga si scrive una parola alla volta, con
     * ogni parola dritta e messa lungo la riga. Molti programmi che estraggono
     * il testo (Poppler, e quindi molti lettori su Linux e molte ricerche nei
     * file) spezzano in lettere sparse un testo inclinato di pochi gradi,
     * mentre ricompongono in una riga parole dritte e vicine. Oltre questa
     * soglia la pagina è proprio ruotata, e la riga si scrive intera con il
     * suo angolo.
     */
    private const val WORD_BY_WORD_MAX_ANGLE = 20f

    /** Dove si disegna un'immagine, ed eventualmente dove la si ritaglia. */
    data class Frame(val drawn: Rect, val clip: Rect? = null)

    /** Una pagina con la sua immagine. */
    data class PageFrame(val width: Float, val height: Float, val frame: Frame)

    /**
     * La pagina A4 di un documento. Segue l'orientamento dell'immagine, che
     * entra intera e centrata: una scansione orizzontale dentro un A4
     * verticale sprecherebbe mezzo foglio.
     *
     * La scala è la più piccola fra quella che riempie la larghezza e quella che
     * riempie l'altezza. Una foto di 3000 × 2000 pixel va su una pagina di 842 ×
     * 595 punti e occupa 842 × 561, con 17 punti bianchi sopra e sotto.
     *
     * @return dimensioni della pagina e rettangolo dell'immagine, in punti
     */
    fun documentPage(imageWidth: Int, imageHeight: Int): PageFrame {
        val landscape = imageWidth > imageHeight
        val pw = if (landscape) A4_LONG else A4_SHORT
        val ph = if (landscape) A4_SHORT else A4_LONG
        val scale = min(pw / imageWidth, ph / imageHeight)
        val w = imageWidth * scale
        val h = imageHeight * scale
        return PageFrame(pw, ph, Frame(Rect((pw - w) / 2f, (ph - h) / 2f, w, h)))
    }

    /**
     * Dove va ogni facciata di una carta sul foglio A4 verticale.
     *
     * TRUE_SCALE: l'immagine entra nel riquadro mantenendo le proporzioni. Un
     * ritaglio impreciso lascia margini bianchi, ma nessuna misura è falsata.
     * FILL: l'immagine copre tutto il riquadro e si ritaglia al centro; la scala
     * non è più garantita.
     *
     * @param sides dimensioni in pixel di fronte e retro; dalla terza facciata
     *   in poi non c'è posto sul foglio
     * @return un riquadro per ogni facciata, in punti; con FILL anche il
     *   rettangolo di ritaglio
     */
    fun cardSheet(format: CardFormat, fitMode: FitMode, sides: List<Pair<Int, Int>>): List<Frame> =
        CardSheet.slots(format).zip(sides) { slot, (w, h) ->
            val target = Rect(
                x = slot.xMm * CardSheet.MM_TO_PT,
                y = A4_LONG - (slot.yMm + slot.heightMm) * CardSheet.MM_TO_PT,
                width = slot.widthMm * CardSheet.MM_TO_PT,
                height = slot.heightMm * CardSheet.MM_TO_PT,
            )
            val scale = when (fitMode) {
                FitMode.TRUE_SCALE -> min(target.width / w, target.height / h)
                FitMode.FILL -> max(target.width / w, target.height / h)
            }
            val dw = w * scale
            val dh = h * scale
            val drawn = Rect(target.x + (target.width - dw) / 2f, target.y + (target.height - dh) / 2f, dw, dh)
            Frame(drawn, clip = if (fitMode == FitMode.FILL) target else null)
        }

    /**
     * Le righe di [text] come testo invisibile sopra l'immagine disegnata in
     * [frame], nel punto e con l'inclinazione da cui sono state lette. Una riga
     * vuota si salta, come una riga che cade fuori dal ritaglio.
     *
     * Le coordinate passano dai pixel ai punti e la y si capovolge, perché
     * l'immagine ha l'origine in alto e il PDF in basso. Il testo si alza un poco
     * dal lato basso della riga ([BASELINE_RISE]), dove poggiano le lettere.
     *
     * @return le righe da scrivere; una riga poco inclinata ne dà una per parola
     */
    fun textRuns(text: PageText, frame: Frame): List<TextRun> {
        if (text.imageWidth <= 0 || text.imageHeight <= 0) return emptyList()
        val d = frame.drawn
        val sx = d.width / text.imageWidth
        val sy = d.height / text.imageHeight
        return text.lines.mapNotNull { line ->
            val shown = line.text.trim()
            if (shown.isEmpty()) return@mapNotNull null
            // Dall'immagine, con l'origine in alto, alla pagina, con l'origine in basso.
            val x0 = d.x + line.leftX * sx
            val y0 = d.y + d.height - line.leftY * sy
            val x1 = d.x + line.rightX * sx
            val y1 = d.y + d.height - line.rightY * sy
            val length = hypot(x1 - x0, y1 - y0)
            val height = line.height * sy
            if (length <= 0f || height <= 0f) return@mapNotNull null
            if (frame.clip != null && !frame.clip.contains((x0 + x1) / 2f, (y0 + y1) / 2f)) return@mapNotNull null

            // Direzione della riga, e la perpendicolare che punta verso l'alto.
            val ux = (x1 - x0) / length
            val uy = (y1 - y0) / length
            val baseX = x0 - uy * height * BASELINE_RISE
            val baseY = y0 + ux * height * BASELINE_RISE
            val angle = Math.toDegrees(atan2(uy.toDouble(), ux.toDouble())).toFloat()
            if (abs(angle) < WHOLE_LINE_MAX_ANGLE || abs(angle) > WORD_BY_WORD_MAX_ANGLE) {
                listOf(TextRun(shown, baseX, baseY, angle, length, height))
            } else {
                wordByWord(shown, baseX, baseY, ux, uy, length, height)
            }
        }.flatten()
    }

    /**
     * Una riga inclinata scritta una parola alla volta, ognuna dritta e nel
     * punto della riga in cui cade. La posizione di ogni parola segue la
     * larghezza dei caratteri che la precedono, scalata sulla lunghezza letta.
     *
     * @param line il testo della riga
     * @param baseX inizio della linea di base, in punti
     * @param baseY inizio della linea di base, in punti
     * @param ux direzione della riga in orizzontale, da -1 a 1
     * @param uy direzione della riga in verticale, da -1 a 1
     * @param length lunghezza della riga, in punti
     * @param size corpo del carattere, in punti
     * @return un elemento per parola, tutti con inclinazione zero
     */
    private fun wordByWord(
        line: String,
        baseX: Float,
        baseY: Float,
        ux: Float,
        uy: Float,
        length: Float,
        size: Float,
    ): List<TextRun> {
        val natural = PdfWriter.helveticaWidth(PdfWriter.winAnsi(line)).toFloat()
        if (natural <= 0f) return emptyList()
        return Regex("""\S+""").findAll(line).map { word ->
            // Larghezza del testo prima della parola, riportata alla lunghezza vera.
            val start = PdfWriter.helveticaWidth(PdfWriter.winAnsi(line.substring(0, word.range.first))) / natural * length
            val width = PdfWriter.helveticaWidth(PdfWriter.winAnsi(word.value)) / natural * length
            TextRun(word.value, baseX + ux * start, baseY + uy * start, 0f, width, size)
        }.toList()
    }
}
