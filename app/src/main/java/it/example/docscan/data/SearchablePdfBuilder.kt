package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import it.example.docscan.ocr.PageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.TimeZone

/**
 * Crea il PDF con il testo selezionabile. Qui si preparano le foto; le posizioni le
 * calcola [PdfLayout] e il file lo scrive [PdfWriter].
 */
object SearchablePdfBuilder {

    /** Larghezza delle pagine ridotte: circa 200 dpi su A4. */
    private const val PAGE_WIDTH = 1654

    /** Una pagina più larga di così (circa 300 dpi su A4) si riduce; una più stretta entra intera. */
    private const val PAGE_MAX_EMBED_WIDTH = 2480

    /** Larghezza delle facciate ridotte: circa 300 dpi alle dimensioni di una carta. */
    private const val CARD_WIDTH = 1200

    private const val CARD_MAX_EMBED_WIDTH = 1800

    private const val JPEG_QUALITY = 85

    private val random = SecureRandom()

    suspend fun build(
        context: Context,
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        text: List<PageText?>?,
        title: String?,
        language: String?,
    ): ByteArray? = build(
        pages = pageUris.map { uri ->
            { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
        },
        scanMode = scanMode,
        fitMode = fitMode,
        text = text,
        title = title,
        language = language,
    )

    /**
     * Le pagine si leggono una alla volta, perché dieci foto non stiano in memoria
     * insieme. Null se anche una sola non si legge: un PDF con una pagina in meno
     * sembrerebbe completo.
     *
     * @param pages funzioni che leggono i byte di ogni pagina
     * @param text testo di ogni pagina, null dove non c'è
     */
    suspend fun build(
        pages: List<() -> ByteArray?>,
        scanMode: ScanMode,
        fitMode: FitMode,
        text: List<PageText?>?,
        title: String?,
        language: String?,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val format = scanMode.format
        val maxWidth = if (format != null) CARD_MAX_EMBED_WIDTH else PAGE_MAX_EMBED_WIDTH
        val targetWidth = if (format != null) CARD_WIDTH else PAGE_WIDTH
        // Dalla terza facciata in poi non c'è posto sul foglio.
        val sources = if (format != null) pages.take(2) else pages
        val prepared = sources.mapIndexed { i, source ->
            val (image, keepsText) = prepare(source, maxWidth, targetWidth) ?: return@withContext null
            image to text?.getOrNull(i)?.takeIf { keepsText }
        }
        if (prepared.isEmpty()) return@withContext null

        val pdfPages = if (format != null) {
            val frames = PdfLayout.cardSheet(format, fitMode, prepared.map { (image, _) -> image.pixelWidth to image.pixelHeight })
            val placements = prepared.zip(frames) { (image, _), frame -> PdfWriter.Placement(image, frame.drawn, frame.clip) }
            val runs = prepared.zip(frames) { (_, pageText), frame ->
                pageText?.let { PdfLayout.textRuns(it, frame) }.orEmpty()
            }.flatten()
            listOf(PdfWriter.Page(PdfLayout.A4_SHORT, PdfLayout.A4_LONG, placements, runs))
        } else {
            prepared.map { (image, pageText) ->
                val page = PdfLayout.documentPage(image.pixelWidth, image.pixelHeight)
                PdfWriter.Page(
                    width = page.width,
                    height = page.height,
                    images = listOf(PdfWriter.Placement(image, page.frame.drawn)),
                    text = pageText?.let { PdfLayout.textRuns(it, page.frame) }.orEmpty(),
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
     * La foto di una pagina pronta per il PDF, e se le si può sovrapporre il testo.
     *
     * Un JPEG adatto entra così com'è; gli altri si riducono e si ricomprimono. Con
     * una rotazione EXIF il testo non si sovrappone: l'OCR ha letto l'immagine
     * ruotata, e finirebbe nel punto sbagliato.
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
