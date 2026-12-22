package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ricerca nell'archivio.
 *
 * La ricerca guarda il titolo e il testo OCR. Se uno dei due smette di
 * funzionare, alcuni documenti non si trovano più e nessun errore lo segnala.
 * Il testo OCR si conserva solo per la ricerca: se un giorno la ricerca
 * dentro le scansioni sparisce, va tolto anche lui.
 */
class SearchTest {

    private val bolletta = record(
        id = "1",
        title = "Bolletta luce",
        searchText = "ENERGIA SPA importo dovuto entro il 30/09",
    )

    private val tessera = record(
        id = "2",
        title = "Tessera sanitaria",
        searchText = "SERVIZIO SANITARIO NAZIONALE",
    )

    private val archivio = listOf(bolletta, tessera)

    @Test
    fun `trova per titolo`() {
        assertEquals(listOf(bolletta), ArchiveRules.search(archivio, "bolletta"))
    }

    @Test
    fun `trova dentro il testo scansionato`() {
        // "energia" non compare nell'interfaccia, solo sulla carta fotografata.
        assertEquals(listOf(bolletta), ArchiveRules.search(archivio, "energia"))
    }

    @Test
    fun `la ricerca ignora maiuscole e spazi ai bordi`() {
        assertEquals(listOf(bolletta), ArchiveRules.search(archivio, "  BOLLETTA  "))
    }

    @Test
    fun `gli accenti non contano, né nel testo né nella ricerca`() {
        val doc = record("3", "Perché sì", "CITTÀ DI FORLI'")
        for (q in listOf("perche", "perché", "PERCHE", "citta")) {
            assertEquals(q, listOf(doc), ArchiveRules.search(archivio + doc, q))
        }
    }

    @Test
    fun `le parole possono essere separate, in altro ordine, fra titolo e testo`() {
        val doc = record("3", "Bolletta della luce", "gennaio 2026")
        assertEquals(listOf(bolletta, doc), ArchiveRules.search(archivio + doc, "bolletta luce"))
        assertEquals(listOf(bolletta, doc), ArchiveRules.search(archivio + doc, "luce   bolletta"))
        assertEquals(listOf(doc), ArchiveRules.search(archivio + doc, "bolletta gennaio"))
    }

    @Test
    fun `se manca anche una sola parola il documento non si trova`() {
        assertTrue(ArchiveRules.search(archivio, "bolletta gas").isEmpty())
    }

    @Test
    fun `dopo una rinomina si cerca con il nome nuovo`() {
        ArchiveRules.search(archivio, "luce")
        val renamed = bolletta.copy(title = "Enel")
        assertEquals(listOf(renamed), ArchiveRules.search(listOf(renamed), "enel"))
        assertTrue(ArchiveRules.search(listOf(renamed), "bolletta").isEmpty())
    }

    @Test
    fun `una query vuota restituisce tutto`() {
        // Con zero risultati l'archivio sembrerebbe vuoto appena si cancella
        // il testo cercato.
        assertEquals(archivio, ArchiveRules.search(archivio, ""))
        assertEquals(archivio, ArchiveRules.search(archivio, "   "))
    }

    @Test
    fun `una query senza riscontri non restituisce niente`() {
        assertTrue(ArchiveRules.search(archivio, "passaporto").isEmpty())
    }

    @Test
    fun `l'ordine dell'archivio viene mantenuto`() {
        // I documenti arrivano già ordinati per data e la ricerca li filtra
        // senza cambiare l'ordine.
        assertEquals(archivio, ArchiveRules.search(archivio, "a"))
    }

    private fun record(
        id: String,
        title: String,
        searchText: String,
    ) = DocumentRecord(
        id = id,
        title = title,
        folderId = "documenti",
        createdAtEpochMs = 0L,
        searchText = searchText,
    )
}
