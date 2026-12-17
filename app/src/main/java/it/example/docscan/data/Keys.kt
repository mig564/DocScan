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
