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
 * Scrive un PDF di immagini JPEG con sopra il loro testo, invisibile ma
 * selezionabile, come fa Adobe Scan.
 *
 * Le immagini entrano così come sono, con il filtro DCTDecode, senza essere
 * ridisegnate o ricompresse: il PDF pesa quanto le foto e si scrive in un
 * attimo. Il testo usa l'Helvetica standard, che ogni lettore PDF conosce
 * senza doverla incorporare, in modalità invisibile. A schermo si vede la
 * foto, ma il testo si può cercare, selezionare e copiare.
 *
 * Il file è un PDF 1.7 completo di indice degli oggetti, metadati, lingua e
 * identificativo del file. Firme e annotazioni usano l'identificativo per
 * riconoscere il documento quando ci aggiungono qualcosa.
 *
 * Usa solo Kotlin e java.*, senza API Android, quindi i test girano sulla JVM.
 */
object PdfWriter {

    /** Un'immagine JPEG da inserire, con le sue dimensioni in pixel. */
    class Image(val jpeg: ByteArray, val pixelWidth: Int, val pixelHeight: Int, val gray: Boolean = false)

    /** Rettangolo in punti PostScript, con l'origine in basso a sinistra come nel PDF. */
    data class Rect(val x: Float, val y: Float, val width: Float, val height: Float) {
        /** Vero se il punto ([px], [py]) sta nel rettangolo, bordi compresi. */
        fun contains(px: Float, py: Float) = px >= x && px <= x + width && py >= y && py <= y + height
    }

    /**
     * Un'immagine disegnata in [drawn]. Se c'è [clip], si vede solo la parte
     * dell'immagine che ci cade dentro. Così si ritaglia senza toccare il JPEG.
     */
    class Placement(val image: Image, val drawn: Rect, val clip: Rect? = null)

    /**
     * Una riga di testo invisibile.
     *
     * @param x inizio della linea di base, in punti
     * @param y inizio della linea di base, in punti
     * @param angleDegrees inclinazione, in senso antiorario
     * @param width lunghezza che la riga deve occupare; la larghezza dei
     *   caratteri si adatta, così la selezione copre la riga dell'immagine
     * @param size corpo del carattere, in punti
     */
    data class TextRun(val text: String, val x: Float, val y: Float, val angleDegrees: Float, val width: Float, val size: Float)

    /**
     * Una pagina del PDF.
     *
     * @property width larghezza in punti
     * @property height altezza in punti
     * @property images le immagini, disegnate nell'ordine dato
     * @property text il testo invisibile da mettere sopra
     */
    class Page(val width: Float, val height: Float, val images: List<Placement>, val text: List<TextRun> = emptyList())

    /**
     * Il PDF con [pages], in ordine.
     *
     * Scrive prima gli oggetti comuni (catalogo, elenco delle pagine, carattere,
     * metadati), poi pagine e immagini, infine l'indice con la posizione in byte
     * di ogni oggetto, che il lettore usa per trovarli.
     *
     * @param title titolo nei metadati, quello che il lettore mostra in alto
     * @param language lingua del testo, per esempio "it-IT", usata dalla sintesi
     *   vocale e dalla ricerca
     * @param createdAt quando è stato creato, in millisecondi
     * @param fileId 16 byte casuali che identificano il file, diversi per ogni documento
     * @return i byte del file, pronti da salvare
     * @throws IllegalArgumentException se [pages] è vuoto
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
        // Un commento con byte oltre il 127 dice ai programmi che il file è binario.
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

        // Indice finale: una riga di 20 byte per oggetto, con la sua posizione.
        val xref = out.size
        out.raw("xref\n0 $total\n0000000000 65535 f \n")
        for (id in 1 until total) out.raw(String.format(Locale.ROOT, "%010d 00000 n \n", out.offsetOf(id)))
        val hexId = fileId.joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }
        out.raw("trailer\n<< /Size $total /Root $catalog 0 R /Info $info 0 R /ID [<$hexId> <$hexId>] >>\n")
        out.raw("startxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    /**
     * Il contenuto di una pagina: prima le immagini, poi il testo invisibile
     * sopra.
     *
     * Per ogni riga di testo calcola di quanto allargare o stringere i caratteri:
     * la larghezza voluta divisa per quella naturale in Helvetica, in
     * percentuale. Così la selezione è lunga quanto la riga nella foto.
     *
     * @return i comandi di disegno del PDF, non ancora compressi
     */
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
            // Modo di disegno 3: il testo è presente ma invisibile.
            bytes.write("BT\n3 Tr\n".toByteArray(Charsets.US_ASCII))
            for (run in page.text) {
                val encoded = winAnsi(run.text)
                val natural = helveticaWidth(encoded) * run.size / 1000f
                if (encoded.isEmpty() || natural <= 0f || run.size <= 0f) continue
                // Percentuale di larghezza dei caratteri: 100 vuol dire normale.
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
     * [text] nella codifica WinAnsi dell'Helvetica standard. Le lettere che la
     * codifica non ha perdono l'accento ("Ş" diventa "S"); un carattere senza
     * equivalente diventa "?", così la riga conserva la sua lunghezza.
     *
     * @return un byte per ogni carattere di [text]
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

    /** Il codice WinAnsi di [ch], o null se la codifica non lo ha. */
    private fun winAnsiCode(ch: Char): Int? = when {
        ch == '\t' -> ' '.code
        ch.code in 0x20..0x7E -> ch.code
        ch.code in 0xA0..0xFF -> ch.code
        else -> WIN_ANSI_EXTRA[ch]
    }

    /**
     * Larghezza di un testo in Helvetica: la somma delle larghezze dei suoi
     * caratteri. "Ciao" è largo 2056, cioè 24,7 punti con un corpo di 12.
     *
     * @param encoded il testo già passato da [winAnsi]
     * @return la larghezza in millesimi del corpo del carattere
     */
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
     *
     * @param code codice WinAnsi, da 0 a 255
     * @return la larghezza in millesimi del corpo; 556, un valore medio, se il
     *   carattere non è in tabella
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

    /**
     * Stringa letterale PDF, con parentesi e barre rovesciate protette e
     * caratteri di controllo in ottale.
     *
     * @return il testo fra parentesi tonde, come lo vuole il comando `Tj`
     */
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

    /**
     * Stringa di testo dei metadati, in UTF-16 con il segno d'ordine, così va
     * bene per qualunque lingua.
     *
     * @return la stringa in esadecimale, per esempio "<FEFF0041>" per "A"
     */
    private fun textString(text: String): String =
        "<FEFF" + text.toByteArray(Charsets.UTF_16BE).joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) } + ">"

    /**
     * Data nel formato del PDF: D:AAAAMMGGhhmmss+hh'mm'.
     *
     * @return per esempio "D:20261222103000+01'00'" per le 10:30 del 22 dicembre
     *   2026 in Italia
     */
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

    /**
     * Numero per il PDF: punto decimale, al massimo tre cifre dopo il punto,
     * senza zeri inutili.
     *
     * Per esempio 12.5 diventa "12.5" e 3.0 diventa "3".
     */
    private fun n(value: Float): String {
        val s = String.format(Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.')
        return if (s == "-0") "0" else s
    }

    /**
     * Comprime [data] con l'algoritmo che il PDF chiama FlateDecode.
     *
     * @return i byte compressi
     */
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

        /** Aggiunge [text] così com'è. Accetta solo caratteri ASCII. */
        fun raw(text: String) = buffer.write(text.toByteArray(Charsets.US_ASCII))

        /** Aggiunge [data] senza modificarli. */
        fun bytes(data: ByteArray) = buffer.write(data)

        /** Posizione in byte da cui comincia l'oggetto [id], per l'indice finale. */
        fun offsetOf(id: Int): Int = offsets.getValue(id)

        /**
         * Scrive l'oggetto numero [id] con il contenuto di [body] e ne segna la
         * posizione.
         */
        fun obj(id: Int, body: () -> String) {
            offsets[id] = size
            raw("$id 0 obj\n${body()}\nendobj\n")
        }

        /**
         * Scrive un oggetto che contiene dati binari, come un'immagine, e ne
         * segna la posizione.
         *
         * @param dictionary le proprietà dei dati; la lunghezza si aggiunge qui
         */
        fun stream(id: Int, data: ByteArray, dictionary: String) {
            offsets[id] = size
            raw("$id 0 obj\n<< $dictionary /Length ${data.size} >>\nstream\n")
            buffer.write(data)
            raw("\nendstream\nendobj\n")
        }

        /** Il file scritto finora. */
        fun toByteArray(): ByteArray = buffer.toByteArray()
    }
}
