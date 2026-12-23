package it.example.docscan.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Proprietà calcolate del modello e contenuto dei metadati su disco.
 *
 * Decidono se un documento si conta in pagine o in fogli, e quali dati
 * vengono salvati.
 */
class DocumentRecordTest {

    // ------------------------------------------------------------ Documento

    @Test
    fun `un documento normale si conta in pagine`() {
        val record = record(
            scanMode = ScanMode.DOCUMENT,
            pageFiles = listOf("a.p0.enc", "a.p1.enc", "a.p2.enc"),
        )
        assertFalse(record.isSheet)
        assertEquals(3, record.pageCount)
    }

    @Test
    fun `una tessera a due facciate e un foglio solo`() {
        // Fronte e retro sono due foto ma si stampano su un solo A4: "2 pagine"
        // descriverebbe la scansione e non il foglio che ne esce.
        val tessera = record(
            scanMode = ScanMode.CARD,
            pageFiles = listOf("a.p0.enc", "a.p1.enc"),
        )
        assertTrue(tessera.isSheet)
        assertTrue(record(scanMode = ScanMode.PASSPORT).isSheet)
    }

    @Test
    fun `un documento senza pagine si conta comunque come una`() {
        // Un elenco vuoto non deve diventare "0 pagine" a schermo.
        assertEquals(1, record(pageFiles = emptyList()).pageCount)
    }

    @Test
    fun `il nome del file dei metadati deriva dall'id`() {
        // purgeUnreadable trova i file di un documento dal prefisso dell'id.
        // Con un altro schema resterebbero file orfani che nessuno cancella.
        assertEquals("abc-123.meta.enc", record(id = "abc-123").metaFile)
    }

    @Test
    fun `solo le modalita a due facciate compongono un A4`() {
        // isSheet dipende da questo. Una modalità con un formato assegnato per
        // sbaglio produrrebbe PDF con un'altra geometria, senza altri segnali.
        assertNull(ScanMode.DOCUMENT.format)
        assertEquals(CardFormat.ID_1, ScanMode.CARD.format)
        assertEquals(CardFormat.ID_3, ScanMode.PASSPORT.format)
        assertFalse(ScanMode.DOCUMENT.isTwoSided)
    }

    private fun record(
        id: String = "1",
        scanMode: ScanMode = ScanMode.DOCUMENT,
        pageFiles: List<String> = listOf("1.p0.enc"),
    ) = DocumentRecord(
        id = id,
        title = "Documento",
        folderId = "documenti",
        createdAtEpochMs = 0L,
        scanMode = scanMode,
        pageFiles = pageFiles,
    )

    // ------------------------------------------------- Metadati su disco

    private val json = Json { encodeDefaults = true }

    @Test
    fun `un documento salvato prima del cestino si legge e non è nel cestino`() {
        val old = """{"id":"1","title":"Bolletta","folderId":"documenti","createdAtEpochMs":0}"""
        assertNull(json.decodeFromString<DocumentRecord>(old).deletedAtEpochMs)
    }

    @Test
    fun `nei metadati su disco non finiscono i campi estratti`() {
        // Codice fiscale, IBAN e totali trovati dall'OCR restano in memoria.
        // Chi aggiunge un campo ai metadati deve aggiornare questo elenco, e
        // decidere apposta che cosa si salva.
        val keys = json.parseToJsonElement(json.encodeToString(record())).jsonObject.keys
        assertEquals(
            setOf(
                "id", "title", "folderId", "createdAtEpochMs", "kind", "pageFiles", "pdfFile",
                "searchText", "scanMode", "fitMode", "textRead", "modifiedAtEpochMs", "pdfHasText",
                "deletedAtEpochMs",
            ),
            keys,
        )
    }
}
