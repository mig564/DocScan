package it.example.docscan.data

import java.io.ByteArrayOutputStream
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.Deflater
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Scrive un PDF fatto di immagini JPEG con sopra il loro testo, invisibile ma
 * selezionabile: come Adobe Scan.
 *
 * Le immagini entrano così come sono, con il filtro DCTDecode: niente
 * ridisegno né ricompressione, quindi il PDF pesa quanto le foto e si scrive in
 * un attimo. Il testo usa l'Helvetica standard, che ogni lettore PDF conosce
 * senza doverla incorporare, in modalità di disegno invisibile: si vede la
 * foto, ma il testo si cerca, si seleziona e si copia.
 *
 * Il file è un PDF 1.7 completo: indice degli oggetti, metadati, lingua e
 * identificativo del file, che servono a firme e annotazioni per riconoscere il
 * documento quando ci si aggiunge qualcosa.
 *
 * Solo Kotlin e java.*: nessuna API Android, quindi si prova sulla JVM.
 */
object PdfWriter {

    /** Un'immagine JPEG da inserire, con le sue dimensioni in pixel. */
    class Image(val jpeg: ByteArray, val pixelWidth: Int, val pixelHeight: Int, val gray: Boolean = false)

    /** Rettangolo in punti PostScript, con l'origine in basso a sinistra come nel PDF. */
    data class Rect(val x: Float, val y: Float, val width: Float, val height: Float) {
        fun contains(px: Float, py: Float) = px >= x && px <= x + width && py >= y && py <= y + height
    }

    /**
     * Un'immagine disegnata in [drawn]. Se c'è [clip], si vede solo la parte
     * dell'immagine che ci cade dentro: così si ritaglia senza toccare il JPEG.
     */
    class Placement(val image: Image, val drawn: Rect, val clip: Rect? = null)

    /**
     * Una riga di testo invisibile.
     *
     * @param x inizio della linea di base, in punti
     * @param y inizio della linea di base, in punti
     * @param angleDegrees inclinazione, in senso antiorario
     * @param width lunghezza che la riga deve occupare: la larghezza dei
     *   caratteri si adatta, così la selezione copre la riga dell'immagine
     * @param size corpo del carattere, in punti
     */
    data class TextRun(val text: String, val x: Float, val y: Float, val angleDegrees: Float, val width: Float, val size: Float)

    class Page(val width: Float, val height: Float, val images: List<Placement>, val text: List<TextRun> = emptyList())

    /**
     * Il PDF con [pages], in ordine.
     *
     * @param title titolo nei metadati, quello che il lettore mostra in alto
     * @param language lingua del testo, per esempio "it-IT": la usano la sintesi
     *   vocale e la ricerca
     * @param createdAt quando è stato creato, in millisecondi
     * @param fileId 16 byte che identificano il file: casuali, uno per documento
     */
    fun write(
        pages: List<Page>,
        title: String?,
        language: String?,
        createdAt: Long,
        timeZone: TimeZone,
        fileId: ByteArray,
    ): ByteArray {
        require(pages.isNotEmpty()) { "A PDF needs at least one page" }
        val out = Output()
        out.raw("%PDF-1.7\n")
        // Byte oltre il 127 nel commento: dicono ai programmi che il file è binario.
        out.bytes(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        // Numeri fissi per gli oggetti comuni, poi quelli delle pagine.
        val catalog = 1
        val pageTree = 2
        val font = 3
        val info = 4
        var next = 5
        val pageIds = pages.map { next++ }
        val contentIds = pages.map { next++ }
        val imageIds = pages.map { page -> page.images.map { next++ } }
        val total = next

        out.obj(catalog) {
            val lang = language?.let { " /Lang ${textString(it)}" }.orEmpty()
            "<< /Type /Catalog /Pages $pageTree 0 R$lang >>"
        }
        out.obj(pageTree) {
            "<< /Type /Pages /Count ${pages.size} /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] >>"
        }
        out.obj(font) { "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>" }
        out.obj(info) {
            val date = pdfDate(createdAt, timeZone)
            val titleEntry = title?.takeIf { it.isNotBlank() }?.let { " /Title ${textString(it)}" }.orEmpty()
            "<<$titleEntry /Producer (DocScan) /Creator (DocScan) /CreationDate ($date) /ModDate ($date) >>"
        }

        pages.forEachIndexed { p, page ->
            val xObjects = imageIds[p].mapIndexed { i, id -> "/Im$i $id 0 R" }.joinToString(" ")
            val fontEntry = if (page.text.isNotEmpty()) " /Font << /F1 $font 0 R >>" else ""
            out.obj(pageIds[p]) {
                "<< /Type /Page /Parent $pageTree 0 R /MediaBox [0 0 ${n(page.width)} ${n(page.height)}]" +
                    " /Resources << /XObject << $xObjects >>$fontEntry >> /Contents ${contentIds[p]} 0 R >>"
            }
            out.stream(contentIds[p], deflate(content(page)), "/Filter /FlateDecode")
            page.images.forEachIndexed { i, placed ->
                val image = placed.image
                val color = if (image.gray) "/DeviceGray" else "/DeviceRGB"
                out.stream(
                    imageIds[p][i],
                    image.jpeg,
                    "/Type /XObject /Subtype /Image /Width ${image.pixelWidth} /Height ${image.pixelHeight}" +
                        " /ColorSpace $color /BitsPerComponent 8 /Filter /DCTDecode",
                )
            }
        }

        val xref = out.size
        out.raw("xref\n0 $total\n0000000000 65535 f \n")
        for (id in 1 until total) out.raw(String.format(Locale.ROOT, "%010d 00000 n \n", out.offsetOf(id)))
        val hexId = fileId.joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }
        out.raw("trailer\n<< /Size $total /Root $catalog 0 R /Info $info 0 R /ID [<$hexId> <$hexId>] >>\n")
        out.raw("startxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    /** Il contenuto di una pagina: prima le immagini, poi il testo invisibile sopra. */
    private fun content(page: Page): ByteArray {
        val c = StringBuilder()
        page.images.forEachIndexed { i, placed ->
            c.append("q\n")
            placed.clip?.let { c.append("${n(it.x)} ${n(it.y)} ${n(it.width)} ${n(it.height)} re W n\n") }
            val d = placed.drawn
            c.append("${n(d.width)} 0 0 ${n(d.height)} ${n(d.x)} ${n(d.y)} cm /Im$i Do\nQ\n")
        }
        val bytes = ByteArrayOutputStream()
        bytes.write(c.toString().toByteArray(Charsets.US_ASCII))
        if (page.text.isNotEmpty()) {
            // Modo 3: il testo non si disegna, ma c'è.
            bytes.write("BT\n3 Tr\n".toByteArray(Charsets.US_ASCII))
            for (run in page.text) {
                val encoded = winAnsi(run.text)
                val natural = helveticaWidth(encoded) * run.size / 1000f
                if (encoded.isEmpty() || natural <= 0f || run.size <= 0f) continue
                val scale = (run.width / natural * 100f).coerceIn(1f, 1000f)
                val rad = Math.toRadians(run.angleDegrees.toDouble())
                val cs = cos(rad).toFloat()
                val sn = sin(rad).toFloat()
                bytes.write(
                    ("/F1 ${n(run.size)} Tf ${n(scale)} Tz " +
                        "${n(cs)} ${n(sn)} ${n(-sn)} ${n(cs)} ${n(run.x)} ${n(run.y)} Tm ").toByteArray(Charsets.US_ASCII),
                )
                bytes.write(literal(encoded))
                bytes.write(" Tj\n".toByteArray(Charsets.US_ASCII))
            }
            bytes.write("ET\n".toByteArray(Charsets.US_ASCII))
        }
        return bytes.toByteArray()
    }

    // --------------------------------------------------------------- Testo

    /**
     * [text] nella codifica WinAnsi dell'Helvetica standard. Le lettere che non
     * ci sono perdono l'accento ("Ş" diventa "S"); quello che resta senza
     * equivalente diventa "?", così la riga conserva la sua lunghezza.
     */
    fun winAnsi(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (ch in text) {
            val code = winAnsiCode(ch)
                ?: Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).firstOrNull()?.let(::winAnsiCode)
                ?: '?'.code
            out.write(code)
        }
        return out.toByteArray()
    }

    private val WIN_ANSI_EXTRA = mapOf(
        '€' to 0x80, '‚' to 0x82, 'ƒ' to 0x83, '„' to 0x84, '…' to 0x85, '†' to 0x86, '‡' to 0x87,
        'ˆ' to 0x88, '‰' to 0x89, 'Š' to 0x8A, '‹' to 0x8B, 'Œ' to 0x8C, 'Ž' to 0x8E, '‘' to 0x91,
        '’' to 0x92, '“' to 0x93, '”' to 0x94, '•' to 0x95, '–' to 0x96, '—' to 0x97, '˜' to 0x98,
        '™' to 0x99, 'š' to 0x9A, '›' to 0x9B, 'œ' to 0x9C, 'ž' to 0x9E, 'Ÿ' to 0x9F,
    )

    private fun winAnsiCode(ch: Char): Int? = when {
        ch == '\t' -> ' '.code
        ch.code in 0x20..0x7E -> ch.code
        ch.code in 0xA0..0xFF -> ch.code
        else -> WIN_ANSI_EXTRA[ch]
    }

    /** Larghezza di [encoded] in Helvetica, in millesimi del corpo. */
    fun helveticaWidth(encoded: ByteArray): Int = encoded.sumOf { glyphWidth(it.toInt() and 0xFF) }

    /** Larghezze dell'Helvetica dai dati metrici standard Adobe, da 32 a 126. */
    private val ASCII_WIDTHS = intArrayOf(
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
    )

    private val EXTRA_WIDTHS = mapOf(
        0x80 to 556, 0x85 to 1000, 0x91 to 222, 0x92 to 222, 0x93 to 333, 0x94 to 333, 0x95 to 350,
        0x96 to 556, 0x97 to 1000, 0xA0 to 278, 0xB0 to 400, 0xAB to 556, 0xBB to 556, 0xB7 to 278,
        0xD7 to 584, 0xF7 to 584, 0xDF to 611, 0xE6 to 889, 0xC6 to 1000, 0xA9 to 737, 0xAE to 737,
    )

    /**
     * La larghezza di un carattere WinAnsi. Per le lettere accentate vale quella
     * della lettera senza accento, che nell'Helvetica è la stessa.
     */
    private fun glyphWidth(code: Int): Int {
        if (code in 32..126) return ASCII_WIDTHS[code - 32]
        EXTRA_WIDTHS[code]?.let { return it }
        if (code >= 0xC0) {
            val base = Normalizer.normalize(code.toChar().toString(), Normalizer.Form.NFD).first().code
            if (base in 32..126) return ASCII_WIDTHS[base - 32]
        }
        return 556
    }

    /** Stringa letterale PDF: parentesi e barre rovesciate protette, controlli in ottale. */
    private fun literal(encoded: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write('('.code)
        for (b in encoded) {
            val v = b.toInt() and 0xFF
            when {
                v == '('.code || v == ')'.code || v == '\\'.code -> {
                    out.write('\\'.code)
                    out.write(v)
                }
                v < 0x20 -> out.write(String.format(Locale.ROOT, "\\%03o", v).toByteArray(Charsets.US_ASCII))
                else -> out.write(v)
            }
        }
        out.write(')'.code)
        return out.toByteArray()
    }

    /** Stringa di testo dei metadati, in UTF-16 con il segno d'ordine: vale per qualunque lingua. */
    private fun textString(text: String): String =
        "<FEFF" + text.toByteArray(Charsets.UTF_16BE).joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) } + ">"

    /** Data nel formato del PDF: D:AAAAMMGGhhmmss+hh'mm'. */
    private fun pdfDate(epochMs: Long, zone: TimeZone): String {
        val cal = Calendar.getInstance(zone, Locale.ROOT).apply { timeInMillis = epochMs }
        val offsetMinutes = zone.getOffset(epochMs) / 60_000
        val sign = if (offsetMinutes < 0) '-' else '+'
        return String.format(
            Locale.ROOT,
            "D:%04d%02d%02d%02d%02d%02d%c%02d'%02d'",
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND),
            sign, abs(offsetMinutes) / 60, abs(offsetMinutes) % 60,
        )
    }

    /** Numero per il PDF: punto decimale, al più tre cifre, senza zeri inutili. */
    private fun n(value: Float): String {
        val s = String.format(Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.')
        return if (s == "-0") "0" else s
    }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        return try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    /** Il file in costruzione, con la posizione di ogni oggetto per l'indice finale. */
    private class Output {
        private val buffer = ByteArrayOutputStream()
        private val offsets = HashMap<Int, Int>()

        val size: Int get() = buffer.size()

        fun raw(text: String) = buffer.write(text.toByteArray(Charsets.US_ASCII))

        fun bytes(data: ByteArray) = buffer.write(data)

        fun offsetOf(id: Int): Int = offsets.getValue(id)

        fun obj(id: Int, body: () -> String) {
            offsets[id] = size
            raw("$id 0 obj\n${body()}\nendobj\n")
        }

        fun stream(id: Int, data: ByteArray, dictionary: String) {
            offsets[id] = size
            raw("$id 0 obj\n<< $dictionary /Length ${data.size} >>\nstream\n")
            buffer.write(data)
            raw("\nendstream\nendobj\n")
        }

        fun toByteArray(): ByteArray = buffer.toByteArray()
    }
}
