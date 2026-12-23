package it.example.docscan.data

/**
 * Geometria del foglio A4 con fronte e retro di una carta in scala fisica reale.
 *
 * La usano sia l'anteprima sia il PDF ([PdfLayout]), così le carte finiscono
 * nello stesso punto.
 */
object CardSheet {

    /** Un millimetro in punti PostScript, a 72 dpi. */
    const val MM_TO_PT = 72f / 25.4f

    private const val A4_WIDTH_MM = 210f
    private const val A4_HEIGHT_MM = 297f

    private const val TOP_MARGIN_MM = 40f

    private const val GAP_MM = 12f

    /** Rettangolo di una facciata sul foglio, in millimetri dall'angolo alto-sinistra. */
    data class Slot(val xMm: Float, val yMm: Float, val widthMm: Float, val heightMm: Float)

    /**
     * Rettangolo di una facciata in frazioni da 0 a 1 del foglio, dall'angolo
     * alto-sinistra. Non è un RectF di Android, così i test girano sul computer.
     */
    data class Fraction(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * Posizione delle due facciate, prima il fronte: una sopra l'altra, centrate,
     * la prima a [TOP_MARGIN_MM] dal bordo alto.
     */
    fun slots(format: CardFormat): List<Slot> {
        val x = (A4_WIDTH_MM - format.widthMm) / 2f
        val front = Slot(x, TOP_MARGIN_MM, format.widthMm, format.heightMm)
        val back = Slot(x, TOP_MARGIN_MM + format.heightMm + GAP_MM, format.widthMm, format.heightMm)
        return listOf(front, back)
    }

    /** Le stesse posizioni di [slots] come frazioni del foglio, per l'anteprima. */
    fun slotFractions(format: CardFormat): List<Fraction> = slots(format).map {
        Fraction(
            it.xMm / A4_WIDTH_MM,
            it.yMm / A4_HEIGHT_MM,
            (it.xMm + it.widthMm) / A4_WIDTH_MM,
            (it.yMm + it.heightMm) / A4_HEIGHT_MM,
        )
    }

    const val A4_ASPECT_RATIO = A4_WIDTH_MM / A4_HEIGHT_MM
}
