package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ricostruzione delle cartelle quando folders.enc non si legge più.
 *
 * Prima si ricadeva sulle sole predefinite: i documenti delle cartelle
 * create dall'utente puntavano a cartelle inesistenti e sparivano dalle mensole.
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
}
