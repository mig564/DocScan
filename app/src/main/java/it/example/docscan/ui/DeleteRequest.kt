package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder

/**
 * Eliminazione in attesa di conferma.
 *
 * Un documento o un file illeggibile cancellato non torna indietro: l'archivio
 * è cifrato con una chiave che non esce dal telefono, quindi non c'è un cestino
 * né un backup da cui recuperarlo. Eliminare una cartella invece sposta i suoi
 * documenti in "Da ordinare".
 */
sealed interface DeleteRequest {
    data class Document(val record: DocumentRecord) : DeleteRequest
    data class Folder(val folder: DocFolder, val documentCount: Int) : DeleteRequest

    /** [files] sono quelli contati nel dialogo: si elimina quello che l'utente ha visto. */
    data class Unreadable(val files: List<String>) : DeleteRequest
}
