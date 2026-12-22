package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mensole della libreria e ordinamento dei documenti nella cartella aperta: decidono cosa vede
 * l'utente e in che ordine, e un errore qui non fa crashare nulla.
 */
class LibraryViewsTest {

    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000

    private val invoices = Folder("fatture", "", 0, "folder_invoices")
    private val cards = Folder("carte", "", 1, "folder_cards")

    private fun doc(id: String, title: String, folder: Folder, ageDays: Long) = DocumentRecord(
        id = id,
        title = title,
        folderId = folder.id,
        createdAtEpochMs = now - ageDays * day,
        pageFiles = listOf("$id.p0.enc"),
    )

    private val old = doc("1", "bolletta luce", invoices, ageDays = 30)
    private val recent = doc("2", "Fattura Acme", invoices, ageDays = 1)
    private val card = doc("3", "carta identità", cards, ageDays = 2)

    private val library = LibraryUi(folders = listOf(invoices, cards), records = listOf(old, recent, card))

    @Test
    fun `senza filtro le recenti vengono prima delle cartelle`() {
        val shelves = library.shelves(now)
        assertEquals(listOf(FolderKey.RECENT, "fatture", "carte"), shelves.map { it.folder.id })
        assertEquals(setOf("2", "3"), shelves.first().docs.map { it.id }.toSet())
    }

    @Test
    fun `se tutti i documenti sono recenti la mensola delle recenti non c'è`() {
        val young = library.copy(records = listOf(recent, card))
        assertEquals(listOf("fatture", "carte"), young.shelves(now).map { it.folder.id })
    }

    @Test
    fun `se le recenti sono proprio i documenti di una cartella la mensola non c'è`() {
        // Le recenti sono la sola carta, e la cartella "carte" contiene solo lei.
        val oldInvoice = doc("4", "bolletta gas", invoices, ageDays = 40)
        val onlyCardRecent = library.copy(records = listOf(old, oldInvoice, card))
        assertEquals(listOf("fatture", "carte"), onlyCardRecent.shelves(now).map { it.folder.id })
    }

    @Test
    fun `le cartelle vuote compaiono solo in modalita modifica`() {
        val empty = Folder("contratti", "", 2, "folder_contracts")
        val withEmpty = library.copy(folders = library.folders + empty)
        assertTrue(withEmpty.shelves(now).none { it.folder.id == "contratti" })
        assertTrue(withEmpty.copy(editing = true).shelves(now).any { it.folder.id == "contratti" })
    }

    @Test
    fun `con un filtro resta solo quella cartella, anche se vuota`() {
        val shelves = library.copy(filter = "carte").shelves(now)
        assertEquals(listOf("carte"), shelves.map { it.folder.id })

        val empty = Folder("contratti", "", 2, "folder_contracts")
        val onEmpty = library.copy(folders = library.folders + empty, filter = "contratti").shelves(now)
        assertEquals(listOf("contratti"), onEmpty.map { it.folder.id })
    }

    @Test
    fun `la ricerca da un'unica mensola di esiti, o nessuna`() {
        val found = library.copy(query = "fattura").shelves(now)
        assertEquals(listOf(FolderKey.SEARCH_RESULTS), found.map { it.folder.id })
        assertEquals(listOf("2"), found.single().docs.map { it.id })

        assertTrue(library.copy(query = "inesistente").shelves(now).isEmpty())
    }

    @Test
    fun `la ricerca rispetta il filtro`() {
        assertTrue(library.copy(query = "carta", filter = "fatture").shelves(now).isEmpty())
    }

    @Test
    fun `aperta, la mensola degli esiti resta dentro il filtro`() {
        val filtered = library.copy(query = "a", filter = "carte")
        val shelf = filtered.shelves(now).single()
        assertEquals(listOf("3"), shelf.docs.map { it.id })
        // Aprendola si vedono gli stessi documenti, non gli esiti di tutte le cartelle.
        assertEquals(listOf("3"), filtered.copy(openFolder = shelf.folder).folderDocuments(now).map { it.id })
    }

    @Test
    fun `nella cartella l'ordine per nome ignora le maiuscole`() {
        val open = library.copy(openFolder = invoices, sortField = SortField.NAME, sortAscending = true)
        assertEquals(listOf("bolletta luce", "Fattura Acme"), open.folderDocuments(now).map { it.title })
        assertEquals(
            listOf("Fattura Acme", "bolletta luce"),
            open.copy(sortAscending = false).folderDocuments(now).map { it.title },
        )
    }

    @Test
    fun `la selezione segue l'ordine dell'archivio e ignora chi non c'è più`() {
        val selection = library.copy(selected = setOf("3", "sparito", "1"))
        assertEquals(listOf("1", "3"), selection.selectedRecords.map { it.id })
    }

    @Test
    fun `per data, i piu recenti in cima`() {
        val open = library.copy(openFolder = invoices)
        assertEquals(listOf("2", "1"), open.folderDocuments(now).map { it.id })
    }

    @Test
    fun `la mensola virtuale delle recenti si apre come una cartella`() {
        val recentFolder = library.shelves(now).first().folder
        val docs = library.copy(openFolder = recentFolder).folderDocuments(now)
        assertEquals(setOf("2", "3"), docs.map { it.id }.toSet())
    }

    @Test
    fun `ultima modifica ordina per data di modifica e, se manca, di creazione`() {
        // Creata 30 giorni fa ma modificata oggi: con l'ordine crescente va in fondo.
        val touched = old.copy(modifiedAtEpochMs = now)
        val open = library.copy(
            records = listOf(touched, recent),
            openFolder = invoices,
            sortField = SortField.MODIFIED,
            sortAscending = true,
        )
        assertEquals(listOf("2", "1"), open.folderDocuments(now).map { it.id })
    }
}
