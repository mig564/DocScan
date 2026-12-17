package it.example.docscan.data

/**
 * Geometria del foglio A4 con fronte e retro di una carta in scala fisica reale.
 *
 * La usano tutti e due i modi di creare il PDF, il disegno di Android
 * ([A4Composer]) e il PDF con testo selezionabile ([PdfLayout]), e
 * l'anteprima: così le carte finiscono nello stesso punto qualunque metodo si
 * scelga. Chi riceve il foglio può misurare la carta col righello e trovare
 * 85,6 mm.
 */
object CardSheet {

    /** Un millimetro in punti PostScript, a 72 dpi. */
    const val MM_TO_PT = 72f / 25.4f

    const val A4_WIDTH_MM = 210f
    const val A4_HEIGHT_MM = 297f

    /** Distanza dal bordo alto del foglio alla prima carta. */
    const val TOP_MARGIN_MM = 40f

    /** Distanza verticale fra le due facciate. */
    const val GAP_MM = 12f

    /** Rettangolo di una facciata sul foglio, in millimetri dall'angolo alto-sinistra. */
    data class Slot(val xMm: Float, val yMm: Float, val widthMm: Float, val heightMm: Float)

    /**
     * Posizione delle due facciate sul foglio, in millimetri.
     *
     * Impilate verticalmente e centrate in orizzontale, la prima a
     * [TOP_MARGIN_MM] dal bordo alto. Sotto resta spazio libero per timbri e
     * firme: 137 mm con una ID-1, 69 mm con una ID-3.
     */
    fun slots(format: CardFormat): List<Slot> {
        val x = (A4_WIDTH_MM - format.widthMm) / 2f
        val front = Slot(x, TOP_MARGIN_MM, format.widthMm, format.heightMm)
        val back = Slot(x, TOP_MARGIN_MM + format.heightMm + GAP_MM, format.widthMm, format.heightMm)
        return listOf(front, back)
    }
}
