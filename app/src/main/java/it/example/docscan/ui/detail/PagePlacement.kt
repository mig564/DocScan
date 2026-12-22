package it.example.docscan.ui.detail

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.min

/**
 * Posizione della pagina, in pixel, dentro lo spazio che può usare quando è
 * ingrandita.
 */
internal data class PagePlacement(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val viewWidth: Float,
    val viewHeight: Float,
) {
    val center: Offset get() = Offset(left + width / 2f, top + height / 2f)

    /**
     * Limita lo spostamento della pagina ingrandita: se è più grande dello spazio
     * non lascia vuoti ai lati, se è più piccola non esce.
     */
    fun clamp(offset: Offset, scale: Float): Offset = Offset(
        clampAxis(offset.x, left, width, viewWidth, scale),
        clampAxis(offset.y, top, height, viewHeight, scale),
    )

    private fun clampAxis(offset: Float, start: Float, size: Float, view: Float, scale: Float): Float {
        // L'ingrandimento parte dal centro della pagina.
        val scaledStart = start - size * (scale - 1f) / 2f
        val free = view - size * scale
        return (scaledStart + offset).coerceIn(min(0f, free), max(0f, free)) - scaledStart
    }

    companion object {
        /**
         * La pagina più grande che ci sta con [margin] intorno, in alto e al centro
         * della larghezza.
         *
         * @param viewHeight null se le pagine stanno in colonna: allora lo spazio è
         *   alto quanto la pagina e il margine sopra lo mette la colonna
         * @param ratio larghezza divisa per altezza
         */
        fun fit(viewWidth: Float, viewHeight: Float?, ratio: Float, margin: Float): PagePlacement {
            val maxWidth = (viewWidth - 2 * margin).coerceAtLeast(1f)
            val width = if (viewHeight == null) {
                maxWidth
            } else {
                min(maxWidth, (viewHeight - 2 * margin).coerceAtLeast(1f) * ratio)
            }
            val height = width / ratio
            return PagePlacement(
                left = (viewWidth - width) / 2f,
                top = if (viewHeight == null) 0f else margin,
                width = width,
                height = height,
                viewWidth = viewWidth,
                viewHeight = viewHeight ?: height,
            )
        }
    }
}
