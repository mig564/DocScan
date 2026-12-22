package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder

/** Eliminazione in attesa di conferma. */
sealed interface DeleteRequest {
    /** Nel cestino, da cui si può ripristinare. */
    data class Documents(val records: List<DocumentRecord>) : DeleteRequest

    /** Per sempre, dal cestino. */
    data class Forever(val records: List<DocumentRecord>) : DeleteRequest

    /** [documentCount] documenti verranno spostati in "Da ordinare". */
    data class Folder(val folder: DocFolder, val documentCount: Int) : DeleteRequest

    /** [files] sono quelli contati nel dialogo, così si elimina solo ciò che l'utente ha visto. */
    data class Unreadable(val files: List<String>) : DeleteRequest
}
