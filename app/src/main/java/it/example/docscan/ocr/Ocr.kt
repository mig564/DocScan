package it.example.docscan.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import it.example.docscan.data.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot

/**
 * Riconoscimento del testo, interamente sul dispositivo.
 *
 * Il modello text-recognition è dentro l'APK: nessuna chiamata di rete, funziona
 * in modalità aereo. Il manifest non dichiara il permesso INTERNET, il che rende
 * la cosa verificabile dall'esterno.
 */
class Ocr {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Righe riconosciute con la loro posizione, nell'ordine in cui compaiono
     * sulla pagina.
     *
     * Su una fattura etichetta e valore stanno sulla stessa riga
     * ("Totale   € 2.480,00"): appiattire la pagina in una stringa butta via il
     * segnale più affidabile e costringe a indovinare con le regex. La
     * posizione serve al testo selezionabile del PDF.
     */
    suspend fun readPage(context: Context, imageUri: Uri): PageText =
        read(withContext(Dispatchers.IO) { InputImage.fromFilePath(context, imageUri) })

    /** Come l'altra [readPage], per una pagina già in memoria: le pagine salvate non passano mai da un file in chiaro. */
    suspend fun readPage(bitmap: Bitmap): PageText = read(InputImage.fromBitmap(bitmap, 0))

    private suspend fun read(image: InputImage): PageText =
        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val lines = visionText.textBlocks
                        .flatMap { block -> block.lines }
                        .mapNotNull(::toTextLine)
                    cont.resume(PageText(image.width, image.height, lines))
                }
                .addOnFailureListener { cont.resumeWithException(it) }
        }

    /**
     * La riga con il lato basso del suo riquadro. I quattro angoli arrivano in
     * senso orario dall'alto a sinistra e seguono l'inclinazione della riga; se
     * mancano si usa il riquadro dritto.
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

    /**
     * Righe lette da più pagine, e quante pagine non si sono potute leggere.
     *
     * @property pages una per pagina, nell'ordine delle pagine; null dove la
     *   lettura è fallita
     */
    data class Pages(val lines: List<String>, val failedPages: Int, val pages: List<PageText?>)

    /**
     * Righe di tutte le pagine, nell'ordine di scansione. Una pagina che non si
     * legge non ferma le altre e conta in [Pages.failedPages]: "nessun testo" e
     * "lettura fallita" sono due cose diverse.
     */
    suspend fun readAllLines(context: Context, imageUris: List<Uri>): Pages {
        val pages = imageUris.map { uri -> runCatchingCancellable { readPage(context, uri) }.getOrNull() }
        return Pages(
            lines = pages.flatMap { page -> page?.lines.orEmpty().map { it.text } },
            failedPages = pages.count { it == null },
            pages = pages,
        )
    }

    /** Rilascia il riconoscitore. Da chiamare quando il ViewModel viene distrutto. */
    fun close() = recognizer.close()
}
