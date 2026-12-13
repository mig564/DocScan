package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ricostruzione delle cartelle quando folders.enc non si legge più.
 *
 * Con le sole predefinite, i documenti delle cartelle create dall'utente
 * punterebbero a cartelle inesistenti e sparirebbero dalle mensole.
 */
class FolderRecoveryTest {

    private val name: (Int) -> String = { "Cartella recuperata $it" }

    @Test
    fun `senza documenti restano le predefinite`() {
        assertEquals(ArchiveRules.defaultFolders(), ArchiveRules.recoverFolders(emptyList(), name))
    }

    @Test
    fun `le cartelle usate dai documenti tornano con lo stesso id`() {
        val used = listOf("fatture", "uuid-b", "uuid-a", "uuid-b", DocumentRepository.FOLDER_UNSORTED)
        val folders = ArchiveRules.recoverFolders(used, name)

        val defaults = ArchiveRules.defaultFolders()
        assertEquals(defaults, folders.take(defaults.size))

        val recovered = folders.drop(defaults.size)
        // Una sola volta ciascuna, in ordine stabile, in coda alle predefinite.
        assertEquals(listOf("uuid-a", "uuid-b"), recovered.map { it.id })
        assertEquals(listOf("Cartella recuperata 1", "Cartella recuperata 2"), recovered.map { it.name })
        assertEquals(listOf(defaults.size, defaults.size + 1), recovered.map { it.order })
        // Nome dell'utente, non da tradurre.
        assertEquals(listOf(null, null), recovered.map { it.nameKey })
    }

    @Test
    fun `un id vuoto non diventa una cartella`() {
        assertEquals(ArchiveRules.defaultFolders(), ArchiveRules.recoverFolders(listOf("", " "), name))
    }

    @Test
    fun `a un elenco completo non si aggiunge nulla`() {
        val folders = ArchiveRules.defaultFolders()
        // Lo stesso oggetto: chi chiama lo usa per sapere che non c'è da salvare.
        assertTrue(folders === ArchiveRules.withMissingFolders(folders, listOf("fatture", "carte"), name))
    }

    @Test
    fun `le cartelle mancanti si aggiungono in coda a un elenco leggibile`() {
        val mine = Folder("uuid-mia", "Bollette", 6, null)
        val folders = ArchiveRules.defaultFolders() + mine
        val repaired = ArchiveRules.withMissingFolders(folders, listOf("uuid-mia", "uuid-persa"), name)

        assertEquals(folders, repaired.dropLast(1))
        assertEquals("uuid-persa", repaired.last().id)
        assertEquals("Cartella recuperata 1", repaired.last().name)
    }

    @Test
    fun `il nome provvisorio non ripete uno già usato`() {
        val folders = ArchiveRules.defaultFolders() + Folder("uuid-1", "Cartella recuperata 1", 6, null)
        val repaired = ArchiveRules.withMissingFolders(folders, listOf("uuid-2"), name)
        assertEquals("Cartella recuperata 2", repaired.last().name)
    }
}
