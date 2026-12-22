package it.example.docscan.data

import androidx.annotation.StringRes
import it.example.docscan.R

/**
 * Come viene composto il PDF. Carta d'identità, tessera sanitaria, patente e
 * bancomat hanno la stessa forma (ID-1), quindi una sola modalità.
 */
enum class ScanMode(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    val format: CardFormat?,
) {
    DOCUMENT(R.string.mode_document, R.string.mode_document_desc, null),
    CARD(R.string.mode_card, R.string.mode_card_desc, CardFormat.ID_1),
    PASSPORT(R.string.mode_passport, R.string.mode_passport_desc, CardFormat.ID_3);

    val isTwoSided: Boolean get() = format != null
}

/** Misure in millimetri, secondo ISO/IEC 7810. */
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

enum class FitMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    /**
     * Mantiene le proporzioni: può lasciare margini bianchi, ma la misura stampata
     * resta giusta.
     */
    TRUE_SCALE(R.string.fit_true_scale, R.string.fit_true_scale_desc),

    /** Riempie il rettangolo e ritaglia l'eccesso. */
    FILL(R.string.fit_fill, R.string.fit_fill_desc),
}
