package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mensole della libreria e ordinamento delle cartelle: decidono cosa vede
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
        assertEquals(listOf(FOLDER_RECENT, "fatture", "carte"), shelves.map { it.first.id })
        assertEquals(setOf("2", "3"), shelves.first().second.map { it.id }.toSet())
    }

    @Test
    fun `le cartelle vuote compaiono solo in modalita modifica`() {
        val empty = Folder("contratti", "", 2, "folder_contracts")
        val withEmpty = library.copy(folders = library.folders + empty)
        assertTrue(withEmpty.shelves(now).none { it.first.id == "contratti" })
        assertTrue(withEmpty.copy(editing = true).shelves(now).any { it.first.id == "contratti" })
    }

    @Test
    fun `con un filtro resta solo quella cartella, anche se vuota`() {
        val shelves = library.copy(filter = "carte").shelves(now)
        assertEquals(listOf("carte"), shelves.map { it.first.id })

        val empty = Folder("contratti", "", 2, "folder_contracts")
        val onEmpty = library.copy(folders = library.folders + empty, filter = "contratti").shelves(now)
        assertEquals(listOf("contratti"), onEmpty.map { it.first.id })
    }

    @Test
    fun `la ricerca da un'unica mensola di esiti, o nessuna`() {
        val found = library.copy(query = "fattura").shelves(now)
        assertEquals(listOf(FOLDER_SEARCH), found.map { it.first.id })
        assertEquals(listOf("2"), found.single().second.map { it.id })

        assertTrue(library.copy(query = "inesistente").shelves(now).isEmpty())
    }

    @Test
    fun `la ricerca rispetta il filtro`() {
        assertTrue(library.copy(query = "carta", filter = "fatture").shelves(now).isEmpty())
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
    fun `per data, i piu recenti in cima`() {
        val open = library.copy(openFolder = invoices)
        assertEquals(listOf("2", "1"), open.folderDocuments(now).map { it.id })
    }

    @Test
    fun `la mensola virtuale delle recenti si apre come una cartella`() {
        val recentFolder = library.shelves(now).first().first
        val docs = library.copy(openFolder = recentFolder).folderDocuments(now)
        assertEquals(setOf("2", "3"), docs.map { it.id }.toSet())
    }
}
