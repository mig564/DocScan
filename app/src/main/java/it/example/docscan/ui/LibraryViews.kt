package it.example.docscan.ui

import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderKey

/** Finestra di "Scansioni recenti". */
private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Una mensola della libreria: una cartella, vera o virtuale, con i suoi documenti. */
data class Shelf(val folder: Folder, val docs: List<DocumentRecord>)

private val recentShelf = Folder(FOLDER_RECENT, "", -1, FolderKey.RECENT)
private val resultsShelf = Folder(FOLDER_SEARCH, "", -1, FolderKey.SEARCH_RESULTS)

/** Vero se [record] passa il filtro per cartella. */
private fun LibraryUi.inFilter(record: DocumentRecord): Boolean =
    filter == LibraryUi.FILTER_ALL || record.folderId == filter

/**
 * Le mensole visibili nella libreria.
 *
 * Senza ricerca: "Scansioni recenti" (virtuale: i documenti creati negli
 * ultimi sette giorni, di qualunque cartella) seguita dalle cartelle, ridotte
 * a quella filtrata se c'è un filtro. Le cartelle vuote compaiono solo in
 * modalità modifica, dove si possono riordinare o eliminare, o quando sono
 * quella filtrata.
 *
 * Con una ricerca: un'unica mensola di esiti dentro il filtro, così lo stesso
 * documento non compare due volte; lista vuota se non ci sono esiti, e la
 * libreria mostra "Nessun risultato".
 */
fun LibraryUi.shelves(nowMs: Long = System.currentTimeMillis()): List<Shelf> {
    val matching = ArchiveRules.search(records, query)

    if (query.isNotBlank()) {
        val results = matching.filter { inFilter(it) }
        return if (results.isEmpty()) emptyList() else listOf(Shelf(resultsShelf, results))
    }

    val real = folders.map { folder -> Shelf(folder, matching.filter { it.folderId == folder.id }) }
    val visible = if (filter == LibraryUi.FILTER_ALL) {
        listOf(Shelf(recentShelf, matching.filter { it.isRecent(nowMs) })) + real
    } else {
        real.filter { it.folder.id == filter }
    }
    return if (editing || filter != LibraryUi.FILTER_ALL) visible else visible.filter { it.docs.isNotEmpty() }
}

/**
 * Documenti della cartella aperta, filtrati dalla ricerca e ordinati.
 *
 * Le mensole virtuali non corrispondono a nessun `folderId`: si ricalcolano
 * con la loro regola, e gli esiti della ricerca restano dentro il filtro come
 * sulla mensola. L'ordinamento per nome ignora le maiuscole, così
 * "fattura" e "Fattura" stanno vicini.
 */
fun LibraryUi.folderDocuments(nowMs: Long = System.currentTimeMillis()): List<DocumentRecord> {
    val folder = openFolder ?: return emptyList()
    val matching = ArchiveRules.search(records, query)
    val docs = when (folder.id) {
        FOLDER_SEARCH -> matching.filter { inFilter(it) }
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
