package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.PageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.TimeZone

/**
 * Il PDF con testo selezionabile: le pagine come JPEG, con sopra il testo letto
 * dall'OCR. La parte Android: legge le foto e, se serve, le riduce; la
 * struttura del file la scrive [PdfWriter], le posizioni le calcola [PdfLayout].
 */
object SearchablePdfBuilder {

    /** Larghezza delle pagine ridotte: circa 200 dpi su A4, come il PDF di Android. */
    private const val PAGE_WIDTH = 1654

    /** Una pagina più larga di così si riduce; sotto entra intera. Circa 300 dpi su A4. */
    private const val PAGE_MAX_EMBED_WIDTH = 2480

    /** Larghezza delle facciate ridotte: circa 300 dpi alle dimensioni di una carta. */
    private const val CARD_WIDTH = 1200

    /** Una facciata più larga di così si riduce. */
    private const val CARD_MAX_EMBED_WIDTH = 1800

    /** Qualità delle foto ricompresse: il testo resta nitido e il file leggero. */
    private const val JPEG_QUALITY = 85

    private val random = SecureRandom()

    /** Il PDF delle pagine [pageUris], lette da file: vedi l'altra [build]. */
    suspend fun build(
        context: Context,
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        text: List<PageText?>?,
        hideCardNumbers: Boolean,
        title: String?,
        language: String?,
    ): ByteArray? = build(
        pages = pageUris.map { uri ->
            { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
        },
        scanMode = scanMode,
        fitMode = fitMode,
        text = text,
        hideCardNumbers = hideCardNumbers,
        title = title,
        language = language,
    )

    /**
     * Il PDF delle pagine [pages].
     *
     * Ogni pagina si legge quando serve e si lascia andare subito: con dieci
     * foto da qualche MB non devono stare in memoria tutte insieme. Le pagine
     * possono venire da file o dall'archivio, decifrate in memoria.
     *
     * @param scanMode documento a pagine, oppure carta o passaporto su A4
     * @param text il testo di ogni pagina, nell'ordine di [pages]; null, o
     *   null per una pagina, vuol dire una pagina senza testo selezionabile
     * @param hideCardNumbers se vero, i numeri di carta nel testo selezionabile
     *   restano visibili solo con le ultime quattro cifre
     * @return i byte del PDF, o null se nessuna pagina è leggibile
     */
    suspend fun build(
        pages: List<() -> ByteArray?>,
        scanMode: ScanMode,
        fitMode: FitMode,
        text: List<PageText?>?,
        hideCardNumbers: Boolean,
        title: String?,
        language: String?,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val format = scanMode.format
        val maxWidth = if (format != null) CARD_MAX_EMBED_WIDTH else PAGE_MAX_EMBED_WIDTH
        val targetWidth = if (format != null) CARD_WIDTH else PAGE_WIDTH
        // Le facciate oltre la seconda non hanno posto sul foglio.
        val sources = if (format != null) pages.take(2) else pages
        val prepared = sources.mapIndexedNotNull { i, source ->
            prepare(source, maxWidth, targetWidth)?.let { (image, keepsText) ->
                image to text?.getOrNull(i)?.takeIf { keepsText }
            }
        }
        if (prepared.isEmpty()) return@withContext null

        val transform: (String) -> String =
            if (hideCardNumbers) FieldExtractor::redactPaymentNumbers else { s -> s }
        val pdfPages = if (format != null) {
            val frames = PdfLayout.cardSheet(format, fitMode, prepared.map { (image, _) -> image.pixelWidth to image.pixelHeight })
            val placements = prepared.zip(frames) { (image, _), frame -> PdfWriter.Placement(image, frame.drawn, frame.clip) }
            val runs = prepared.zip(frames) { (_, pageText), frame ->
                pageText?.let { PdfLayout.textRuns(it, frame, transform) }.orEmpty()
            }.flatten()
            listOf(PdfWriter.Page(PdfLayout.A4_SHORT, PdfLayout.A4_LONG, placements, runs))
        } else {
            prepared.map { (image, pageText) ->
                val page = PdfLayout.documentPage(image.pixelWidth, image.pixelHeight)
                PdfWriter.Page(
                    width = page.width,
                    height = page.height,
                    images = listOf(PdfWriter.Placement(image, page.frame.drawn)),
                    text = pageText?.let { PdfLayout.textRuns(it, page.frame, transform) }.orEmpty(),
                )
            }
        }
        PdfWriter.write(
            pages = pdfPages,
            title = title,
            language = language,
            createdAt = System.currentTimeMillis(),
            timeZone = TimeZone.getDefault(),
            fileId = ByteArray(16).also(random::nextBytes),
        )
    }

    /**
     * La foto di una pagina pronta per il PDF, e se il testo letto dall'OCR le
     * si può sovrapporre.
     *
     * Un JPEG già adatto entra così com'è, senza perdere nulla. Uno troppo
     * grande, in CMYK, con una compressione che il PDF non conosce o con una
     * rotazione EXIF si riduce e si ricomprime. Nel caso della rotazione il
     * testo non si sovrappone: l'OCR ha letto l'immagine ruotata, la pagina
     * mostra i pixel come sono, e il testo finirebbe nel punto sbagliato.
     */
    private fun prepare(source: () -> ByteArray?, maxWidth: Int, targetWidth: Int): Pair<PdfWriter.Image, Boolean>? {
        val bytes = source() ?: return null
        val info = JpegInfo.read(bytes)
        val upright = info == null || info.orientation <= 1
        if (info != null && info.pdfCompatible && upright && info.width <= maxWidth) {
            return PdfWriter.Image(bytes, info.width, info.height, gray = info.components == 1) to true
        }
        val bitmap = Images.decodeSampled(bytes, targetWidth) ?: return null
        return try {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) return null
            PdfWriter.Image(out.toByteArray(), bitmap.width, bitmap.height) to upright
        } finally {
            bitmap.recycle()
        }
    }
}
