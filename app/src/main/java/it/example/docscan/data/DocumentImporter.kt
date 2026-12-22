package it.example.docscan.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Trasforma PDF e foto di altre app in pagine JPEG, pronte per la revisione come
 * quelle dello scanner.
 *
 * Un PDF diventa un'immagine per pagina: il suo testo originale si perde e lo
 * rilegge l'OCR. Le pagine stanno in chiaro nella cache dell'app
 * ([ScanCache.IMPORT_DIR]) finché la scansione non si salva o si scarta.
 */
class DocumentImporter(private val context: Context) {

    /**
     * Esito di un'importazione.
     *
     * @property pages i file JPEG, nell'ordine dei documenti ricevuti
     * @property title nome da proporre, preso dal file se è un solo PDF; vuoto
     *   per le foto, che hanno nomi come "IMG_2041"
     * @property skipped quanti file non si sono potuti leggere
     * @property truncated vero se le pagine erano più di [MAX_PAGES]
     */
    data class Result(val pages: List<Uri>, val title: String, val skipped: Int, val truncated: Boolean)

    /**
     * Importa [uris]. Un file che non si legge si salta per intero, senza
     * lasciarne solo alcune pagine, e si conta in [Result.skipped].
     */
    suspend fun import(uris: List<Uri>): Result = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, ScanCache.IMPORT_DIR).apply { mkdirs() }
        val pages = mutableListOf<File>()
        var title = ""
        var skipped = 0
        var truncated = false
        try {
            for (uri in uris) {
                ensureActive()
                if (pages.size >= MAX_PAGES) {
                    truncated = true
                    break
                }
                val before = pages.size
                val source = File(dir, "${UUID.randomUUID()}.tmp")
                try {
                    copy(uri, source)
                    if (isPdf(source)) {
                        val complete = renderPdf(source, dir, pages) { ensureActive() }
                        if (!complete) truncated = true
                        if (uris.size == 1) title = fileName(uri)
                    } else {
                        if (source.length() > MAX_IMAGE_BYTES) throw IOException("image too large")
                        pages += writePage(dir, Images.importJpeg(source.readBytes()))
                    }
                } catch (e: Throwable) {
                    // Anche OutOfMemoryError: un file troppo grande non deve chiudere l'app.
                    ensureActive()
                    logProblem("file not imported", e)
                    while (pages.size > before) pages.removeAt(pages.lastIndex).delete()
                    skipped++
                } finally {
                    source.delete()
                }
            }
        } catch (e: Throwable) {
            pages.forEach { it.delete() }
            throw e
        }
        Result(pages.map(Uri::fromFile), title, skipped, truncated)
    }

    /**
     * Copia [uri] in [target], perché PdfRenderer vuole un file su cui spostarsi.
     *
     * Accetta solo Uri `content` di altre app. Chi condivide un file sceglie la
     * Uri, e una che punta ai file privati di DocScan farebbe leggere all'app i
     * propri dati per conto di qualcun altro.
     */
    private fun copy(uri: Uri, target: File) {
        val own = uri.authority.orEmpty().substringAfterLast('@').startsWith(context.packageName)
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || own) throw IOException("address refused")
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("file not opened")
        input.use { from ->
            target.outputStream().use { to ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = from.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) throw IOException("file too large")
                    to.write(buffer, 0, read)
                }
            }
        }
    }

    /** Riconosce un PDF dal contenuto, perché il tipo dichiarato dall'altra app può essere sbagliato. */
    private fun isPdf(file: File): Boolean {
        val head = ByteArray(1024)
        val read = file.inputStream().use { it.read(head) }
        return read > 0 && String(head, 0, read, Charsets.ISO_8859_1).contains("%PDF-")
    }

    /**
     * Disegna ogni pagina del PDF [file] su fondo bianco e la aggiunge a [pages].
     *
     * @param checkActive si chiama prima di ogni pagina, per fermarsi se il
     *   lavoro è stato annullato
     * @return falso se il PDF aveva più pagine di quante ce ne stanno
     * @throws Exception se il PDF è rovinato o protetto da password
     */
    private fun renderPdf(file: File, dir: File, pages: MutableList<File>, checkActive: () -> Unit): Boolean {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { pdf ->
                if (pdf.pageCount == 0) throw IOException("empty PDF")
                val count = min(pdf.pageCount, MAX_PAGES - pages.size)
                for (i in 0 until count) {
                    checkActive()
                    pdf.openPage(i).use { page ->
                        val (width, height) = renderSize(page.width, page.height)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            pages += writePage(dir, Images.toJpeg(bitmap))
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                return count == pdf.pageCount
            }
        }
    }

    private fun writePage(dir: File, jpeg: ByteArray): File =
        File(dir, "${UUID.randomUUID()}.jpg").apply { writeBytes(jpeg) }

    /** Il nome del file di [uri] senza estensione, o una stringa vuota se non si conosce. */
    private fun fileName(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
        return ArchiveRules.cleanTitle(name.replace(PDF_EXTENSION, ""))
    }

    companion object {
        /** Pagine al massimo per importazione: l'OCR le legge tutte, e oltre l'attesa diventa lunga. */
        const val MAX_PAGES = 50

        private const val MAX_FILE_BYTES = 200L * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 60L * 1024 * 1024
        private const val DPI = 200f
        private const val MAX_SIDE = 3508

        private val PDF_EXTENSION = Regex("""\.pdf$""", RegexOption.IGNORE_CASE)

        /**
         * Misure in pixel di una pagina PDF disegnata a 200 dpi, con il lato
         * lungo di [MAX_SIDE] pixel al massimo. Un A4 di 595 × 842 punti diventa
         * 1653 × 2339.
         *
         * @param widthPt larghezza in punti
         * @param heightPt altezza in punti
         */
        fun renderSize(widthPt: Int, heightPt: Int): Pair<Int, Int> {
            val scale = min(DPI / 72f, MAX_SIDE / max(widthPt, heightPt).coerceAtLeast(1).toFloat())
            return (widthPt * scale).roundToInt().coerceAtLeast(1) to (heightPt * scale).roundToInt().coerceAtLeast(1)
        }
    }
}
