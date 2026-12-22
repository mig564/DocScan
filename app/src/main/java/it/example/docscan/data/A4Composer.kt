package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dispone fronte e retro di una carta su un foglio A4 in scala fisica reale.
 *
 * La geometria parte dai millimetri e arriva in punti PostScript, così la scala
 * 1:1 resta tale in stampa: misurando la carta stampata col righello si
 * trovano 85,6 mm.
 */
object A4Composer {

    /** Distanza dal bordo alto del foglio alla prima carta. */
    const val TOP_MARGIN_MM = CardSheet.TOP_MARGIN_MM

    /** Distanza verticale fra le due facciate. */
    const val GAP_MM = CardSheet.GAP_MM

    private const val MM_TO_PT = CardSheet.MM_TO_PT
    private const val A4_WIDTH_MM = CardSheet.A4_WIDTH_MM
    private const val A4_HEIGHT_MM = CardSheet.A4_HEIGHT_MM

    /** Larghezza di campionamento: circa 300 dpi alle dimensioni di una carta. */
    private const val RENDER_WIDTH = 1200

    /**
     * Posizione delle due facciate sul foglio, in millimetri: vedi
     * [CardSheet.slots].
     *
     * @return due posizioni: prima il fronte, poi il retro
     */
    fun slots(format: CardFormat): List<CardSheet.Slot> = CardSheet.slots(format)

    /**
     * Le stesse posizioni di [slots], espresse come frazioni da 0 a 1 del foglio.
     *
     * Le usa l'anteprima, che così disegna con la stessa geometria del PDF
     * invece di avere numeri suoi che col tempo si allontanerebbero.
     *
     * @return due rettangoli; con una ID-1 il fronte va da 0,30 a 0,70 della
     *   larghezza
     */
    fun slotFractions(format: CardFormat): List<CardSheet.Fraction> = slots(format).map {
        CardSheet.Fraction(
            it.xMm / A4_WIDTH_MM,
            it.yMm / A4_HEIGHT_MM,
            (it.xMm + it.widthMm) / A4_WIDTH_MM,
            (it.yMm + it.heightMm) / A4_HEIGHT_MM,
        )
    }

    /** Larghezza divisa per altezza del foglio A4 verticale, circa 0,71. */
    val a4AspectRatio: Float get() = A4_WIDTH_MM / A4_HEIGHT_MM

    /**
     * Compone il PDF A4 a pagina singola.
     *
     * Basta una facciata: se l'utente si ferma dopo il fronte, il foglio esce
     * con il solo fronte al suo posto. Dalla terza facciata in poi le immagini
     * si ignorano, perché sul foglio non c'è posto.
     *
     * @param pageUris fronte e, se c'è, retro, nell'ordine di acquisizione
     * @param format ID-1 per le tessere, ID-3 per il passaporto
     * @param fitMode come inserire l'immagine nel riquadro della carta
     * @return i byte del PDF, o null se non ci sono pagine, se una facciata non
     *   si legge o se la composizione fallisce. Un riquadro bianco al posto di
     *   una facciata sembrerebbe un documento riuscito
     */
    suspend fun build(
        context: Context,
        pageUris: List<Uri>,
        format: CardFormat,
        fitMode: FitMode,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (pageUris.isEmpty()) return@withContext null

        val widthPt = (A4_WIDTH_MM * MM_TO_PT).roundToInt()
        val heightPt = (A4_HEIGHT_MM * MM_TO_PT).roundToInt()

        val doc = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder(widthPt, heightPt, 1).create()
            val page = doc.startPage(info)
            page.canvas.drawColor(Color.WHITE)

            val paint = Paint().apply { isFilterBitmap = true; isAntiAlias = true }
            val positions = slots(format)

            pageUris.take(positions.size).forEachIndexed { index, uri ->
                val bmp = Images.decodeSampled(context, uri, RENDER_WIDTH)
                    ?: return@withContext null
                val slot = positions[index]
                val target = RectF(
                    slot.xMm * MM_TO_PT,
                    slot.yMm * MM_TO_PT,
                    (slot.xMm + slot.widthMm) * MM_TO_PT,
                    (slot.yMm + slot.heightMm) * MM_TO_PT,
                )
                drawInto(page.canvas, bmp, target, fitMode, paint)
                bmp.recycle()
            }

            doc.finishPage(page)
            ByteArrayOutputStream().use { out ->
                doc.writeTo(out)
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            doc.close()
        }
    }

    /**
     * Disegna una facciata nel suo rettangolo.
     *
     * TRUE_SCALE: l'immagine entra nel rettangolo mantenendo le proporzioni. Un
     * ritaglio impreciso lascia margini bianchi, ma nessuna misura è falsata.
     * FILL: dall'immagine si toglie al centro la parte in eccesso, in larghezza o
     * in altezza, finché ha le proporzioni del rettangolo; la scala non è più
     * garantita.
     *
     * @param target dove disegnare, in punti
     */
    private fun drawInto(canvas: Canvas, bmp: Bitmap, target: RectF, fitMode: FitMode, paint: Paint) {
        when (fitMode) {
            FitMode.TRUE_SCALE -> {
                val scale = min(
                    target.width() / bmp.width.toFloat(),
                    target.height() / bmp.height.toFloat(),
                )
                val w = bmp.width * scale
                val h = bmp.height * scale
                val left = target.left + (target.width() - w) / 2f
                val top = target.top + (target.height() - h) / 2f
                canvas.drawBitmap(bmp, null, RectF(left, top, left + w, top + h), paint)
            }

            FitMode.FILL -> {
                val targetRatio = target.width() / target.height()
                val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat()
                val src = if (bmpRatio > targetRatio) {
                    val cropW = (bmp.height * targetRatio).roundToInt()
                    val x = (bmp.width - cropW) / 2
                    Rect(x, 0, x + cropW, bmp.height)
                } else {
                    val cropH = (bmp.width / targetRatio).roundToInt()
                    val y = (bmp.height - cropH) / 2
                    Rect(0, y, bmp.width, y + cropH)
                }
                canvas.drawBitmap(bmp, src, target, paint)
            }
        }
    }
}
