package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder

/**
 * Eliminazione in attesa di conferma.
 *
 * Un documento eliminato va nel cestino e si può ripristinare. Un documento
 * tolto dal cestino o un file illeggibile cancellato non si recupera: l'archivio
 * è cifrato con una chiave che non lascia il telefono, e non c'è backup.
 * Eliminare una cartella sposta i suoi documenti in "Da ordinare".
 */
sealed interface DeleteRequest {
    /** Mettere [records] nel cestino. */
    data class Documents(val records: List<DocumentRecord>) : DeleteRequest

    /** Cancellare per sempre [records], che sono nel cestino. */
    data class Forever(val records: List<DocumentRecord>) : DeleteRequest

    /**
     * Eliminare una cartella. [documentCount] è il numero di documenti che
     * verranno spostati.
     */
    data class Folder(val folder: DocFolder, val documentCount: Int) : DeleteRequest

    /** [files] sono quelli contati nel dialogo, così si elimina solo ciò che l'utente ha visto. */
    data class Unreadable(val files: List<String>) : DeleteRequest
}
