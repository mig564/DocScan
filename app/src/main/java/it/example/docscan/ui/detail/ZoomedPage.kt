package it.example.docscan.ui.detail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min

/**
 * Dove si vede la pagina adesso, con ingrandimento e spostamento. Serve a passare
 * dallo schermo alla pagina e viceversa. I punti sulla pagina si misurano in
 * larghezze di pagina, con l'origine in alto a sinistra, così valgono per
 * un'immagine di qualsiasi grandezza.
 */
internal data class ZoomedPage(val place: PagePlacement, val scale: Float, val offset: Offset) {

    // L'ingrandimento parte dal centro della pagina.
    private val topLeft: Offset
        get() = place.center + offset - Offset(place.width, place.height) * (scale / 2f)

    private val shownWidth: Float get() = place.width * scale

    /**
     * Lo spazio che risponde al dito. In colonna la pagina ingrandita copre anche le
     * vicine, e lì il tocco deve arrivare a lei.
     */
    val touchArea: Rect
        get() = Rect(
            left = min(0f, topLeft.x),
            top = min(0f, topLeft.y),
            right = max(place.viewWidth, topLeft.x + shownWidth),
            bottom = max(place.viewHeight, topLeft.y + place.height * scale),
        )

    fun toPage(onScreen: Offset): Offset = (onScreen - topLeft) / shownWidth

    fun toScreen(onPage: Offset): Offset = topLeft + onPage * shownWidth

    /** Quanto è lunga sulla pagina una distanza misurata sullo schermo. */
    fun toPage(distance: Float): Float = distance / shownWidth
}
