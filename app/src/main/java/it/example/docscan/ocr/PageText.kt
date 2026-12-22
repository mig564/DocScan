package it.example.docscan.ocr

import kotlinx.serialization.Serializable

/**
 * Testo letto su una pagina, con la posizione di ogni riga.
 *
 * Serve al PDF con testo selezionabile, che rimette ogni riga, invisibile,
 * sopra il punto dell'immagine da cui è stata letta. Le coordinate sono in pixel
 * dell'immagine come l'ha vista l'OCR, con l'origine in alto a sinistra.
 *
 * @property imageWidth larghezza in pixel dell'immagine letta
 * @property imageHeight altezza in pixel dell'immagine letta
 * @property lines le righe, nell'ordine in cui l'OCR le ha trovate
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
 * Dal lato basso si ricavano inizio, lunghezza e inclinazione della riga.
 * Una pagina fotografata storta ha righe storte, e il testo selezionabile
 * deve seguirle.
 *
 * @property leftX estremo sinistro del lato basso, coordinata orizzontale
 * @property leftY estremo sinistro del lato basso, coordinata verticale
 * @property rightX estremo destro del lato basso, coordinata orizzontale
 * @property rightY estremo destro del lato basso, coordinata verticale
 * @property height altezza della riga, in pixel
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
