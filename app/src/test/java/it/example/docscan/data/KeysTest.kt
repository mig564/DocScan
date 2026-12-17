package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Valori delle chiavi salvate negli archivi cifrati.
 *
 * Un archivio già esistente contiene queste stringhe: se una chiave di
 * cartella cambia, le cartelle predefinite restano senza nome.
 */
class KeysTest {

    @Test
    fun `le chiavi delle cartelle non cambiano`() {
        assertEquals("folder_documents", FolderKey.DOCUMENTS)
        assertEquals("folder_cards", FolderKey.CARDS)
        assertEquals("folder_receipts", FolderKey.RECEIPTS)
        assertEquals("folder_invoices", FolderKey.INVOICES)
        assertEquals("folder_contracts", FolderKey.CONTRACTS)
        assertEquals("unsorted", FolderKey.UNSORTED)
    }

    @Test
    fun `le cartelle predefinite non cambiano id ne chiave`() {
        val folders = ArchiveRules.defaultFolders()
        assertEquals(
            listOf("documenti", "carte", "ricevute", "fatture", "contratti", "da-ordinare"),
            folders.map { it.id },
        )
        assertEquals(
            listOf("folder_documents", "folder_cards", "folder_receipts", "folder_invoices", "folder_contracts", "unsorted"),
            folders.map { it.nameKey },
        )
    }
}
