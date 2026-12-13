package it.example.docscan.data

/**
 * Chiavi dei nomi tradotti di cartelle e mensole.
 *
 * Una cartella con `nameKey` mostra il nome tradotto della chiave; una senza
 * mostra il nome scritto dall'utente. Le chiavi delle cartelle sono salvate
 * nell'archivio e non vanno cambiate; quelle delle mensole virtuali stanno
 * solo in memoria. La traduzione sta in [folderNameRes].
 */
object FolderKey {
    const val DOCUMENTS = "folder_documents"
    const val CARDS = "folder_cards"
    const val RECEIPTS = "folder_receipts"
    const val INVOICES = "folder_invoices"
    const val CONTRACTS = "folder_contracts"
    const val UNSORTED = "unsorted"

    /** Mensola virtuale delle scansioni recenti: non esiste su disco. */
    const val RECENT = "shelf_recent"

    /** Mensola virtuale degli esiti della ricerca: non esiste su disco. */
    const val SEARCH_RESULTS = "shelf_results"
}

/**
 * Chiavi dei campi estratti dall'OCR.
 *
 * `ExtractedField.label` contiene una di queste chiavi, oppure il testo
 * scritto dall'utente per un campo aggiunto a mano. Le chiavi sono salvate
 * nell'archivio: non vanno cambiate. La traduzione sta in [fieldLabelRes].
 */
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
