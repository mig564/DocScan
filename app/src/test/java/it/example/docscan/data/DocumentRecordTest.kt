package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * Le proprietà calcolate del modello.
 *
 * Decidono se un documento si conta in pagine o in fogli, e cosa finisce
 * nei metadati su disco.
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
        // Fronte e retro sono due immagini ma un A4 stampato: chiamarle
        // "2 pagine" descriverebbe la scansione invece del risultato.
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
        // Serve a purgeUnreadable, che ricava i blob collegati dal prefisso:
        // cambiare questo schema lascerebbe file orfani non cancellabili.
        assertEquals("abc-123.meta.enc", record(id = "abc-123").metaFile)
    }

    @Test
    fun `solo le modalita a due facciate compongono un A4`() {
        // isSheet si appoggia qui: se una modalità prendesse un formato per
        // sbaglio, i suoi PDF cambierebbero geometria senza altri sintomi.
        assertNull(ScanMode.DOCUMENT.format)
        assertEquals(CardFormat.ID_1, ScanMode.CARD.format)
        assertEquals(CardFormat.ID_3, ScanMode.PASSPORT.format)
        assertFalse(ScanMode.DOCUMENT.isTwoSided)
    }

    private fun record(
        id: String = "1",
        scanMode: ScanMode = ScanMode.DOCUMENT,
        pageFiles: List<String> = listOf("1.p0.enc"),
        fields: List<ExtractedField> = emptyList(),
    ) = DocumentRecord(
        id = id,
        title = "Documento",
        folderId = "documenti",
        createdAtEpochMs = 0L,
        scanMode = scanMode,
        pageFiles = pageFiles,
        fields = fields,
    )

    // ------------------------------------------------- Metadati su disco

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `i metadati vecchi con i campi si leggono ancora`() {
        val old = """{"id":"a","title":"Bolletta","folderId":"f","createdAtEpochMs":1,""" +
            """"fields":[{"label":"field_total","value":"€ 84,20"},{"label":"field_iban","value":"IT60"}]}"""
        val record = json.decodeFromString<DocumentRecord>(old)
        assertEquals("Bolletta", record.title)
        assertEquals(2, record.fields.size)
    }

    @Test
    fun `quello che si salva non porta i campi`() {
        val record = DocumentRecord(
            id = "a", title = "Bolletta", folderId = "f", createdAtEpochMs = 1,
            fields = listOf(ExtractedField("field_total", "€ 84,20")),
        )
        val stored = record.forStorage()
        assertTrue(stored.fields.isEmpty())
        assertFalse(json.encodeToString(stored).contains("field_total"))
        assertEquals(record.copy(fields = emptyList()), stored)
    }
}
