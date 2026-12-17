package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Valori delle chiavi salvate negli archivi cifrati.
 *
 * Un archivio già esistente contiene queste stringhe: se una chiave di
 * cartella cambia, le cartelle predefinite restano senza nome; le chiavi dei
 * campi compaiono nei metadati esistenti e nella ricerca.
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

    @Test
    fun `le chiavi dei campi non cambiano`() {
        assertEquals("field_total", FieldKey.TOTAL)
        assertEquals("field_taxable", FieldKey.TAXABLE)
        assertEquals("field_vat", FieldKey.VAT)
        assertEquals("field_vat_number", FieldKey.VAT_NUMBER)
        assertEquals("field_document_number", FieldKey.DOCUMENT_NUMBER)
        assertEquals("field_issue_date", FieldKey.ISSUE_DATE)
        assertEquals("field_expiry", FieldKey.EXPIRY)
        assertEquals("field_iban", FieldKey.IBAN)
        assertEquals("field_tax_code", FieldKey.TAX_CODE)
        assertEquals("field_surname", FieldKey.SURNAME)
        assertEquals("field_given_names", FieldKey.GIVEN_NAMES)
        assertEquals("field_birth_date", FieldKey.BIRTH_DATE)
        assertEquals("field_nationality", FieldKey.NATIONALITY)
    }
}
