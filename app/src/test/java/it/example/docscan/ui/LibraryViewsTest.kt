package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gruppi dell'elenco iniziale e ordine dei documenti nella cartella aperta: decidono
 * cosa vede l'utente e in che ordine, e un errore qui non fa crashare nulla.
 */
class LibraryViewsTest {

    private val zone = TimeZone.getTimeZone("Europe/Rome")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        Calendar.getInstance(zone, Locale.ITALY).apply {
            clear()
            set(year, month - 1, day, hour, minute)
        }.timeInMillis

    // Mercoledì.
    private val now = at(2026, 12, 23, 10)

    private val invoices = Folder("fatture", "", 0, "folder_invoices")
    private val cards = Folder("carte", "", 1, "folder_cards")

    private fun doc(id: String, title: String, folder: Folder, createdAt: Long) = DocumentRecord(
        id = id,
        title = title,
        folderId = folder.id,
        createdAtEpochMs = createdAt,
        pageFiles = listOf("$id.p0.enc"),
    )

    private val old = doc("1", "bolletta luce", invoices, at(2026, 11, 20))
    private val recent = doc("2", "Fattura Acme", invoices, at(2026, 12, 23, 9))
    private val card = doc("3", "carta identità", cards, at(2026, 12, 21, 0, 5))

    private val library = LibraryUi(folders = listOf(invoices, cards), records = listOf(old, recent, card))

    private fun LibraryUi.groups(locale: Locale = Locale.ITALY) = documentGroups(now, locale, zone)

    private fun List<DocumentGroup>.ids() = map { group -> group.kind to group.docs.map { it.id } }

    @Test
    fun `oggi, questa settimana e poi un gruppo per mese`() {
        assertEquals(
            listOf(
                GroupKind.TODAY to listOf("2"),
                GroupKind.THIS_WEEK to listOf("3"),
                GroupKind.MONTH to listOf("1"),
            ),
            library.groups().ids(),
        )
        assertEquals(at(2026, 11, 1, 0), library.groups().last().monthStartMs)
    }

    @Test
    fun `la settimana comincia nel giorno della lingua scelta`() {
        // Domenica: in Italia è la settimana prima, negli Stati Uniti è questa.
        val sunday = library.copy(records = listOf(doc("4", "a", cards, at(2026, 12, 20))))
        assertEquals(GroupKind.MONTH, sunday.groups(Locale.ITALY).single().kind)
        assertEquals(GroupKind.THIS_WEEK, sunday.groups(Locale.US).single().kind)
    }

    @Test
    fun `mesi uguali di anni diversi restano separati`() {
        val records = listOf(
            doc("4", "a", cards, at(2025, 11, 20)),
            doc("5", "b", cards, at(2026, 11, 3)),
            old,
        )
        assertEquals(
            listOf(GroupKind.MONTH to listOf("1", "5"), GroupKind.MONTH to listOf("4")),
            library.copy(records = records).groups().ids(),
        )
    }

    @Test
    fun `una data nel futuro conta come oggi`() {
        val ahead = library.copy(records = listOf(doc("4", "a", cards, at(2027, 1, 5))))
        assertEquals(GroupKind.TODAY, ahead.groups().single().kind)
    }

    @Test
    fun `la ricerca da un unico gruppo di risultati, o nessuno`() {
        assertEquals(listOf(GroupKind.RESULTS to listOf("2")), library.copy(query = "fattura").groups().ids())
        assertTrue(library.copy(query = "inesistente").groups().isEmpty())
    }

    @Test
    fun `archivio vuoto, nessun gruppo`() {
        assertTrue(library.copy(records = emptyList()).groups().isEmpty())
    }

    @Test
    fun `nella cartella l'ordine per nome ignora le maiuscole`() {
        val open = library.copy(openFolder = invoices, sortField = SortField.NAME, sortAscending = true)
        assertEquals(listOf("bolletta luce", "Fattura Acme"), open.folderDocuments().map { it.title })
        assertEquals(
            listOf("Fattura Acme", "bolletta luce"),
            open.copy(sortAscending = false).folderDocuments().map { it.title },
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
        assertEquals(listOf("2", "1"), open.folderDocuments().map { it.id })
    }

    @Test
    fun `ultima modifica ordina per data di modifica e, se manca, di creazione`() {
        // Creata un mese fa ma modificata adesso: con l'ordine crescente va in fondo.
        val touched = old.copy(modifiedAtEpochMs = now)
        val open = library.copy(
            records = listOf(touched, recent),
            openFolder = invoices,
            sortField = SortField.MODIFIED,
            sortAscending = true,
        )
        assertEquals(listOf("2", "1"), open.folderDocuments().map { it.id })
    }
}
