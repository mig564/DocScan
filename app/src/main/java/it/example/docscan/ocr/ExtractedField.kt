package it.example.docscan.ocr

/**
 * Un campo letto dal documento, usato solo per proporre nome e tipo: non si mostra
 * e non si salva. [confidence] dice quanto il valore è verificato.
 */
data class ExtractedField(
    val label: String,
    val value: String,
    val confidence: Float = 1f,
)

object FieldKey {
    const val TAX_CODE = "field_tax_code"
    const val SURNAME = "field_surname"
    const val GIVEN_NAMES = "field_given_names"
    const val DOCUMENT_NUMBER = "field_document_number"
    const val BIRTH_DATE = "field_birth_date"
    const val EXPIRY = "field_expiry"
    const val NATIONALITY = "field_nationality"
    const val TOTAL = "field_total"
    const val TAXABLE = "field_taxable"
    const val VAT = "field_vat"
    const val ISSUE_DATE = "field_issue_date"
    const val VAT_NUMBER = "field_vat_number"
    const val IBAN = "field_iban"
}
