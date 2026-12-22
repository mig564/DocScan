package it.example.docscan.data

/**
 * Chiavi dei nomi tradotti di cartelle e mensole. Quelle delle cartelle sono
 * salvate nell'archivio e non vanno cambiate.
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

    const val SEARCH_RESULTS = "shelf_results"
}
