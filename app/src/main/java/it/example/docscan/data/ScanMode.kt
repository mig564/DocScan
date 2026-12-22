package it.example.docscan.data

import androidx.annotation.StringRes
import it.example.docscan.R

/**
 * Come viene composto il PDF.
 *
 * Carta d'identità, tessera sanitaria, patente e bancomat hanno tutte la forma
 * ID-1 e producono lo stesso foglio, quindi hanno una sola modalità. Di quale
 * carta si tratti lo capisce l'OCR: una MRZ indica una CIE, un codice fiscale
 * una tessera sanitaria.
 *
 * Il passaporto ha un preset suo perché è l'unico con forma diversa: ID-3.
 */
enum class ScanMode(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    val format: CardFormat?,
) {
    DOCUMENT(R.string.mode_document, R.string.mode_document_desc, null),
    CARD(R.string.mode_card, R.string.mode_card_desc, CardFormat.ID_1),
    PASSPORT(R.string.mode_passport, R.string.mode_passport_desc, CardFormat.ID_3);

    /** Le modalità a due facciate compongono un A4, il documento normale no. */
    val isTwoSided: Boolean get() = format != null
}

/**
 * Misure fisiche in millimetri, secondo ISO/IEC 7810.
 *
 * Le misure partono dai millimetri perché il PDF è scritto in punti PostScript
 * (1 mm = 72/25,4 pt) e così la scala 1:1 resta tale in stampa. Un JPEG non ha
 * unità fisiche, e stampandolo la scala si perde.
 */
enum class CardFormat(
    val label: String,
    val widthMm: Float,
    val heightMm: Float,
) {
    /** Carta d'identità elettronica, tessera sanitaria, patente, carte bancarie. */
    ID_1("ID-1", 85.60f, 53.98f),

    /** Pagina dati del passaporto, che è un libretto e non una tessera. */
    ID_3("ID-3", 125.00f, 88.00f),
}

/** Come sistemare l'immagine acquisita dentro il rettangolo della carta. */
enum class FitMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    /**
     * L'immagine entra nel rettangolo esatto della carta mantenendo le
     * proporzioni. Se il ritaglio è impreciso restano margini bianchi, ma la
     * carta non si deforma e la misura stampata resta giusta.
     */
    TRUE_SCALE(R.string.fit_true_scale, R.string.fit_true_scale_desc),

    /** L'immagine riempie il rettangolo e l'eccesso viene ritagliato. Scala non garantita. */
    FILL(R.string.fit_fill, R.string.fit_fill_desc),
}
