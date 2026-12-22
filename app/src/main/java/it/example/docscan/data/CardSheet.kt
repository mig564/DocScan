package it.example.docscan.data

/**
 * Geometria del foglio A4 con fronte e retro di una carta in scala fisica reale.
 *
 * La usano l'anteprima e i due modi di creare il PDF, cioè il disegno di
 * Android ([A4Composer]) e il PDF con testo selezionabile ([PdfLayout]).
 * Così le carte finiscono nello stesso punto con qualunque metodo, e
 * misurandole col righello sul foglio stampato si trovano 85,6 mm.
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
     * Rettangolo di una facciata in frazioni da 0 a 1 del foglio, dall'angolo
     * alto-sinistra. Non è un RectF di Android, così i test girano sul computer.
     */
    data class Fraction(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * Posizione delle due facciate sul foglio, in millimetri.
     *
     * Le facciate sono una sopra l'altra, centrate in orizzontale, con la
     * prima a [TOP_MARGIN_MM] dal bordo alto. Sotto restano 137 mm liberi con
     * una ID-1 e 69 mm con una ID-3, per timbri e firme.
     *
     * Con una ID-1 le facciate cominciano a 62,2 mm dal bordo sinistro, il fronte
     * a 40 mm dall'alto e il retro a 105,98 mm.
     *
     * @return due posizioni: prima il fronte, poi il retro
     */
    fun slots(format: CardFormat): List<Slot> {
        val x = (A4_WIDTH_MM - format.widthMm) / 2f
        val front = Slot(x, TOP_MARGIN_MM, format.widthMm, format.heightMm)
        val back = Slot(x, TOP_MARGIN_MM + format.heightMm + GAP_MM, format.widthMm, format.heightMm)
        return listOf(front, back)
    }
}
