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
 * Il PDF con testo selezionabile: le pagine come JPEG e sopra il testo letto
 * dall'OCR. Questa è la parte che usa Android, per leggere le foto e ridurle
 * se serve. La struttura del file la scrive [PdfWriter] e le posizioni le
 * calcola [PdfLayout].
 */
object SearchablePdfBuilder {

    /** Larghezza delle pagine ridotte: circa 200 dpi su A4, come il PDF di Android. */
    private const val PAGE_WIDTH = 1654

    /** Una pagina più larga di così (circa 300 dpi su A4) si riduce; una più stretta entra intera. */
    private const val PAGE_MAX_EMBED_WIDTH = 2480

    /** Larghezza delle facciate ridotte: circa 300 dpi alle dimensioni di una carta. */
    private const val CARD_WIDTH = 1200

    /** Una facciata più larga di così si riduce. */
    private const val CARD_MAX_EMBED_WIDTH = 1800

    /** Qualità JPEG delle foto ricompresse, scelta per tenere il testo nitido e il file leggero. */
    private const val JPEG_QUALITY = 85

    private val random = SecureRandom()

    /** Il PDF delle pagine [pageUris], lette da file. Il lavoro lo fa l'altra [build]. */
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
     * Il PDF delle pagine [pages].
     *
     * Ogni pagina si legge quando serve e si libera subito, perché dieci foto
     * da qualche MB non devono stare in memoria tutte insieme. Le pagine
     * possono arrivare da file o dall'archivio, decifrate in memoria.
     *
     * @param scanMode documento a pagine, oppure carta o passaporto su A4
     * @param text il testo di ogni pagina, nell'ordine di [pages]; un null
     *   (per tutto l'elenco o per una pagina) vuol dire niente testo
     *   selezionabile
     * @return i byte del PDF, o null se non ci sono pagine o se anche una sola
     *   non si legge: un PDF con una pagina in meno sembrerebbe completo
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
     * La foto di una pagina pronta per il PDF, e un flag che dice se le si può
     * sovrapporre il testo letto dall'OCR.
     *
     * Un JPEG già adatto entra così com'è, senza perdite. Uno troppo grande, in
     * CMYK, con una compressione che il PDF non conosce o con una rotazione
     * EXIF si riduce e si ricomprime. Con la rotazione EXIF il testo non si
     * sovrappone: l'OCR ha letto l'immagine ruotata, mentre la pagina mostra i
     * pixel come sono, e il testo finirebbe nel punto sbagliato.
     *
     * @param source legge i byte della pagina; null se non si riesce
     * @param maxWidth larghezza oltre la quale la foto si riduce, in pixel
     * @param targetWidth larghezza a cui portare una foto da ridurre, in pixel
     * @return immagine e flag, o null se la pagina non si legge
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
