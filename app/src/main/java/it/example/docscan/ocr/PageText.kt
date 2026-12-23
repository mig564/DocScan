package it.example.docscan.ocr

import kotlinx.serialization.Serializable

/**
 * Testo di una pagina con la posizione di ogni riga, in pixel dell'immagine letta
 * dall'OCR, con l'origine in alto a sinistra.
 */
@Serializable
data class PageText(
    val imageWidth: Int,
    val imageHeight: Int,
    val lines: List<TextLine>,
)

/**
 * Una riga letta: il testo, il lato basso del suo riquadro da sinistra a destra e
 * l'altezza. Dal lato basso si ricavano anche inclinazione e lunghezza.
 */
@Serializable
data class TextLine(
    val text: String,
    val leftX: Float,
    val leftY: Float,
    val rightX: Float,
    val rightY: Float,
    val height: Float,
)

fun List<PageText?>.allLines(): List<String> = flatMap { page -> page?.lines.orEmpty().map { it.text } }

/** Il testo di tutte le pagine per la ricerca, senza righe vuote. */
fun List<PageText?>.searchText(): String =
    allLines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
