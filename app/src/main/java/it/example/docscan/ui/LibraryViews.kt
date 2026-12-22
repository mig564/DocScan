package it.example.docscan.ui

import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderKey

private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Una mensola della libreria: una cartella, vera o virtuale, con i suoi documenti. */
data class Shelf(val folder: Folder, val docs: List<DocumentRecord>)

// Le mensole virtuali non esistono su disco e usano la propria chiave anche come id.
private val recentShelf = Folder(FolderKey.RECENT, "", -1, FolderKey.RECENT)
private val resultsShelf = Folder(FolderKey.SEARCH_RESULTS, "", -1, FolderKey.SEARCH_RESULTS)

private fun LibraryUi.inFilter(record: DocumentRecord): Boolean =
    filter == LibraryUi.FILTER_ALL || record.folderId == filter

/**
 * Le mensole visibili. Senza ricerca: "Scansioni recenti", poi le cartelle; quelle
 * vuote solo in modifica o se filtrate. Con una ricerca: una sola mensola di
 * risultati, così lo stesso documento non compare due volte.
 */
fun LibraryUi.shelves(nowMs: Long = System.currentTimeMillis()): List<Shelf> {
    val matching = ArchiveRules.search(records, query)

    if (query.isNotBlank()) {
        val results = matching.filter { inFilter(it) }
        return if (results.isEmpty()) emptyList() else listOf(Shelf(resultsShelf, results))
    }

    val real = folders.map { folder -> Shelf(folder, matching.filter { it.folderId == folder.id }) }
    val visible = if (filter == LibraryUi.FILTER_ALL) {
        val recent = matching.filter { it.isRecent(nowMs) }
        if (repeatsAnotherShelf(recent, matching, real)) real else listOf(Shelf(recentShelf, recent)) + real
    } else {
        real.filter { it.folder.id == filter }
    }
    return if (editing || filter != LibraryUi.FILTER_ALL) visible else visible.filter { it.docs.isNotEmpty() }
}

/** Vero se "Scansioni recenti" ripeterebbe un'altra mensola o tutto l'archivio. */
private fun repeatsAnotherShelf(recent: List<DocumentRecord>, all: List<DocumentRecord>, real: List<Shelf>): Boolean {
    if (recent.isEmpty()) return false
    val ids = recent.mapTo(HashSet()) { it.id }
    return ids.size == all.size || real.any { shelf -> shelf.docs.size == ids.size && shelf.docs.all { it.id in ids } }
}

/**
 * Documenti della cartella aperta, filtrati dalla ricerca e ordinati senza
 * distinguere maiuscole. Le mensole virtuali si ricalcolano con la loro regola.
 */
fun LibraryUi.folderDocuments(nowMs: Long = System.currentTimeMillis()): List<DocumentRecord> {
    val folder = openFolder ?: return emptyList()
    val matching = ArchiveRules.search(records, query)
    val docs = when (folder.id) {
        FolderKey.SEARCH_RESULTS -> matching.filter { inFilter(it) }
        FolderKey.RECENT -> matching.filter { it.isRecent(nowMs) }
        else -> matching.filter { it.folderId == folder.id }
    }
    val sorted = when (sortField) {
        SortField.NAME -> docs.sortedBy { it.title.lowercase() }
        SortField.MODIFIED -> docs.sortedBy { it.modifiedAtEpochMs }
    }
    return if (sortAscending) sorted else sorted.reversed()
}

private fun DocumentRecord.isRecent(nowMs: Long) = createdAtEpochMs >= nowMs - RECENT_WINDOW_MS
