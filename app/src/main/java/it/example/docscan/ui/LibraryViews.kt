package it.example.docscan.ui

import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderKey

/** Finestra di "Scansioni recenti". */
private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Una mensola della libreria: una cartella, vera o virtuale, con i suoi documenti. */
typealias Shelf = Pair<Folder, List<DocumentRecord>>

private val recentShelf = Folder(FOLDER_RECENT, "", -1, FolderKey.RECENT)
private val resultsShelf = Folder(FOLDER_SEARCH, "", -1, FolderKey.SEARCH_RESULTS)

/**
 * Le mensole visibili nella libreria.
 *
 * Senza ricerca: "Scansioni recenti" (virtuale, gli ultimi documenti di ogni
 * cartella) seguita dalle cartelle, ridotte a quella filtrata se c'è un filtro.
 * Le cartelle vuote compaiono solo in modalità modifica, dove si possono
 * riordinare o eliminare.
 *
 * Con una ricerca: un'unica mensola di esiti, così lo stesso documento non
 * compare due volte; lista vuota se non ci sono esiti, e la libreria mostra
 * "Nessun risultato".
 */
fun LibraryUi.shelves(nowMs: Long = System.currentTimeMillis()): List<Shelf> {
    val matching = ArchiveRules.search(records, query)
    val inFilter = { r: DocumentRecord -> filter == LibraryUi.FILTER_ALL || r.folderId == filter }

    if (query.isNotBlank()) {
        val results = matching.filter(inFilter)
        return if (results.isEmpty()) emptyList() else listOf(resultsShelf to results)
    }

    val real = folders.map { folder -> folder to matching.filter { it.folderId == folder.id } }
    val visible = if (filter == LibraryUi.FILTER_ALL) {
        listOf(recentShelf to matching.filter { it.isRecent(nowMs) }) + real
    } else {
        real.filter { it.first.id == filter }
    }
    return if (editing || filter != LibraryUi.FILTER_ALL) visible else visible.filter { it.second.isNotEmpty() }
}

/**
 * Documenti della cartella aperta, filtrati dalla ricerca e ordinati.
 *
 * Le mensole virtuali non corrispondono a nessun `folderId`: si ricalcolano
 * con la loro regola. L'ordinamento per nome ignora le maiuscole, così
 * "fattura" e "Fattura" stanno vicini.
 */
fun LibraryUi.folderDocuments(nowMs: Long = System.currentTimeMillis()): List<DocumentRecord> {
    val folder = openFolder ?: return emptyList()
    val matching = ArchiveRules.search(records, query)
    val docs = when (folder.id) {
        FOLDER_SEARCH -> matching
        FOLDER_RECENT -> matching.filter { it.isRecent(nowMs) }
        else -> matching.filter { it.folderId == folder.id }
    }
    val sorted = when (sortField) {
        SortField.NAME -> docs.sortedBy { it.title.lowercase() }
        SortField.MODIFIED -> docs.sortedBy { it.createdAtEpochMs }
    }
    return if (sortAscending) sorted else sorted.reversed()
}

private fun DocumentRecord.isRecent(nowMs: Long) = createdAtEpochMs >= nowMs - RECENT_WINDOW_MS
