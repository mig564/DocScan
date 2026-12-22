package it.example.docscan.ui

import it.example.docscan.ui.detail.A4_RATIO
import kotlin.math.abs

/** Quanto le proporzioni possono scostarsi dall'A4 senza che il ritaglio si noti. */
private const val A4_TOLERANCE = 0.1f

/** Parte della larghezza del riquadro occupata da una pagina molto lunga. */
internal const val LONG_PAGE_WIDTH = 2f / 3f

/** Come una pagina sta nel riquadro della miniatura, che ha la forma di un A4. */
enum class ThumbFit {
    /** Un A4 riempie il riquadro. */
    FILL,

    /** Una tessera o una foto si vede intera, con il grigio intorno. */
    WHOLE,

    /** Di uno scontrino lungo si vede la parte alta: intero sarebbe una striscia. */
    TOP,
}

/** Sceglie il modo dalle dimensioni della pagina. */
fun thumbFit(width: Int, height: Int): ThumbFit {
    if (width <= 0 || height <= 0) return ThumbFit.WHOLE
    val ratio = width.toFloat() / height
    return when {
        abs(ratio / A4_RATIO - 1f) <= A4_TOLERANCE -> ThumbFit.FILL
        ratio < A4_RATIO * LONG_PAGE_WIDTH -> ThumbFit.TOP
        else -> ThumbFit.WHOLE
    }
}
