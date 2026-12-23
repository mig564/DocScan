package it.example.docscan.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import it.example.docscan.data.runCatchingCancellable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Riconoscimento del testo sul dispositivo. Il modello è dentro l'APK, quindi
 * funziona anche senza rete.
 */
class Ocr {

    /** Si carica alla prima lettura: all'avvio rallenterebbe l'apertura dell'app. */
    private val recognizer = lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /**
     * Le righe della pagina con la loro posizione, che serve a trovare i campi
     * (etichetta e valore stanno sulla stessa riga) e al testo selezionabile del
     * PDF.
     */
    suspend fun readPage(context: Context, imageUri: Uri): PageText =
        read(withContext(Dispatchers.IO) { InputImage.fromFilePath(context, imageUri) })

    /** Per una pagina già in memoria: le pagine salvate non passano mai da un file in chiaro. */
    suspend fun readPage(bitmap: Bitmap): PageText = read(InputImage.fromBitmap(bitmap, 0))

    /** ML Kit risponde con delle callback, qui trasformate in una funzione sospesa. */
    private suspend fun read(image: InputImage): PageText =
        suspendCancellableCoroutine { cont ->
            recognizer.value.process(image)
                .addOnSuccessListener { visionText ->
                    val lines = visionText.textBlocks
                        .flatMap { block -> block.lines }
                        .mapNotNull(::toTextLine)
                    cont.resume(PageText(image.width, image.height, lines))
                }
                .addOnFailureListener { cont.resumeWithException(it) }
        }

    /**
     * La riga con il lato basso del suo riquadro. Gli angoli arrivano in senso
     * orario dall'alto a sinistra; se mancano si usa il riquadro dritto.
     */
    private fun toTextLine(line: Text.Line): TextLine? {
        val text = line.text.trim()
        if (text.isBlank()) return null
        val corners = line.cornerPoints
        if (corners != null && corners.size == 4) {
            val (topLeft, _, bottomRight, bottomLeft) = corners
            return TextLine(
                text = text,
                leftX = bottomLeft.x.toFloat(),
                leftY = bottomLeft.y.toFloat(),
                rightX = bottomRight.x.toFloat(),
                rightY = bottomRight.y.toFloat(),
                height = hypot((bottomLeft.x - topLeft.x).toFloat(), (bottomLeft.y - topLeft.y).toFloat()),
            )
        }
        val box = line.boundingBox ?: return null
        return TextLine(
            text = text,
            leftX = box.left.toFloat(),
            leftY = box.bottom.toFloat(),
            rightX = box.right.toFloat(),
            rightY = box.bottom.toFloat(),
            height = box.height().toFloat(),
        )
    }

    /** Il testo di ogni pagina, null dove la lettura è fallita. */
    data class Pages(val failedPages: Int, val pages: List<PageText?>)

    /** Una pagina che non si legge non ferma le altre e si conta in [Pages.failedPages]. */
    suspend fun readPages(context: Context, imageUris: List<Uri>): Pages {
        val pages = imageUris.map { uri -> runCatchingCancellable { readPage(context, uri) }.getOrNull() }
        return Pages(failedPages = pages.count { it == null }, pages = pages)
    }

    fun close() {
        if (recognizer.isInitialized()) recognizer.value.close()
    }
}
