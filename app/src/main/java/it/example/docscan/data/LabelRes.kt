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

