package it.example.docscan.ui

import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderKey

/** Finestra di "Scansioni recenti". */
private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Una mensola della libreria: una cartella, vera o virtuale, con i suoi documenti. */
data class Shelf(val folder: Folder, val docs: List<DocumentRecord>)

// Le mensole virtuali non esistono su disco e usano la propria chiave anche come id.
private val recentShelf = Folder(FolderKey.RECENT, "", -1, FolderKey.RECENT)
private val resultsShelf = Folder(FolderKey.SEARCH_RESULTS, "", -1, FolderKey.SEARCH_RESULTS)

/** Vero se [record] passa il filtro per cartella. */
private fun LibraryUi.inFilter(record: DocumentRecord): Boolean =
    filter == LibraryUi.FILTER_ALL || record.folderId == filter

/**
 * Le mensole visibili nella libreria.
 *
 * Senza ricerca si vede prima "Scansioni recenti", una mensola virtuale con i
 * documenti creati negli ultimi sette giorni in qualunque cartella, poi le
 * cartelle, o solo quella filtrata se c'è un filtro. Le recenti non compaiono
 * se ripeterebbero soltanto documenti già visibili in un'altra mensola. Le
 * cartelle vuote compaiono solo in modalità modifica, dove si possono
 * riordinare o eliminare, oppure quando sono quella filtrata.
 *
 * Con una ricerca c'è un'unica mensola di risultati dentro il filtro, così lo
 * stesso documento non compare due volte. Senza risultati la lista è vuota e
 * la libreria mostra "Nessun risultato".
 *
 * @param nowMs istante attuale in millisecondi, da cui si contano i sette giorni
 * @return le mensole nell'ordine in cui si mostrano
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

/**
 * Vero se "Scansioni recenti" mostrerebbe gli stessi documenti di un'altra
 * mensola: tutti quelli dell'archivio, oppure esattamente quelli di una
 * cartella. Succede soprattutto con pochi documenti, e la mensola ripetuta
 * fa sembrare l'archivio il doppio di quello che è.
 *
 * @param recent i documenti recenti
 * @param all tutti i documenti dell'archivio
 * @param real le mensole delle cartelle vere
 */
private fun repeatsAnotherShelf(recent: List<DocumentRecord>, all: List<DocumentRecord>, real: List<Shelf>): Boolean {
    if (recent.isEmpty()) return false
    val ids = recent.mapTo(HashSet()) { it.id }
    return ids.size == all.size || real.any { shelf -> shelf.docs.size == ids.size && shelf.docs.all { it.id in ids } }
}

/**
 * Documenti della cartella aperta, filtrati dalla ricerca e ordinati.
 *
 * Le mensole virtuali non corrispondono a nessun `folderId` e si ricalcolano
 * con la loro regola. I risultati della ricerca restano dentro il filtro,
 * come sulla mensola. L'ordinamento per nome ignora le maiuscole, così
 * "fattura" e "Fattura" stanno vicini.
 *
 * @param nowMs istante attuale in millisecondi, per la mensola dei recenti
 * @return i documenti da mostrare; nessuno se non c'è una cartella aperta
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

/** Vero se il documento è stato creato negli ultimi sette giorni prima di [nowMs]. */
private fun DocumentRecord.isRecent(nowMs: Long) = createdAtEpochMs >= nowMs - RECENT_WINDOW_MS
