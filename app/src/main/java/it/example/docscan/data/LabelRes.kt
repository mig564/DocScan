package it.example.docscan.data

import androidx.annotation.StringRes
import it.example.docscan.R

/** Risorsa del nome tradotto di una cartella o mensola, null se il nome è dell'utente. */
@StringRes
fun folderNameRes(key: String?): Int? = when (key) {
    FolderKey.DOCUMENTS -> R.string.folder_documents
    FolderKey.CARDS -> R.string.folder_cards
    FolderKey.RECEIPTS -> R.string.folder_receipts
    FolderKey.INVOICES -> R.string.folder_invoices
    FolderKey.CONTRACTS -> R.string.folder_contracts
    FolderKey.UNSORTED -> R.string.unsorted
    FolderKey.RECENT -> R.string.shelf_recent
    FolderKey.SEARCH_RESULTS -> R.string.shelf_results
    else -> null
}

/** Risorsa dell'etichetta tradotta di un campo, null se l'etichetta è dell'utente. */
@StringRes
fun fieldLabelRes(key: String): Int? = when (key) {
    FieldKey.TAX_CODE -> R.string.field_tax_code
    FieldKey.SURNAME -> R.string.field_surname
    FieldKey.GIVEN_NAMES -> R.string.field_given_names
    FieldKey.DOCUMENT_NUMBER -> R.string.field_document_number
    FieldKey.BIRTH_DATE -> R.string.field_birth_date
    FieldKey.EXPIRY -> R.string.field_expiry
    FieldKey.NATIONALITY -> R.string.field_nationality
    FieldKey.TOTAL -> R.string.field_total
    FieldKey.TAXABLE -> R.string.field_taxable
    FieldKey.VAT -> R.string.field_vat
    FieldKey.ISSUE_DATE -> R.string.field_issue_date
    FieldKey.VAT_NUMBER -> R.string.field_vat_number
    FieldKey.IBAN -> R.string.field_iban
    else -> null
}
