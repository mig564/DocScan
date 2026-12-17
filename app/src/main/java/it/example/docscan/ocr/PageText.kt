package it.example.docscan.ocr

import kotlinx.serialization.Serializable

/**
 * Testo letto su una pagina, con la posizione di ogni riga.
 *
 * Serve al PDF con testo selezionabile: ogni riga si rimette, invisibile, sopra
 * il punto dell'immagine da cui è stata letta. Le coordinate sono in pixel
 * dell'immagine come l'ha vista l'OCR, con l'origine in alto a sinistra.
 */
@Serializable
data class PageText(
    val imageWidth: Int,
    val imageHeight: Int,
    val lines: List<TextLine>,
)

/**
 * Una riga letta: il testo, il lato basso del suo riquadro da sinistra a
 * destra e l'altezza.
 *
 * Il lato basso dà insieme dove comincia la riga, quanto è lunga e quanto è
 * inclinata: una pagina fotografata storta ha righe storte, e il testo
 * selezionabile deve seguirle.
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

/** Il testo di tutte le righe, pagina dopo pagina; le pagine non lette non danno righe. */
fun List<PageText?>.allLines(): List<String> = flatMap { page -> page?.lines.orEmpty().map { it.text } }
