package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder

/**
 * Eliminazione in attesa di conferma.
 *
 * Tutte e tre cancellano qualcosa che non torna indietro: l'archivio è cifrato
 * con una chiave che non esce dal telefono, quindi non c'è un cestino né un
 * backup da cui recuperare.
 */
sealed interface DeleteRequest {
    data class Document(val record: DocumentRecord) : DeleteRequest
    data class Folder(val folder: DocFolder, val documentCount: Int) : DeleteRequest
    data object Unreadable : DeleteRequest
}
