package it.example.docscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ricerca dentro un documento: trova le parole come le scrive chi cerca, e
 * dice dove disegnare l'evidenziazione sulla pagina.
 */
class DocumentSearchTest {

    private fun line(text: String) = TextLine(text, 0f, 100f, 200f, 100f, 20f)

    private val pages = listOf(
        PageText(1000, 1414, listOf(line("Quota fissa 12,60 €"), line("Scadénza 15/01/2027"))),
        null,
        PageText(1000, 1414, listOf(line("SCADENZA ripetuta, scadenza"))),
    )

    private fun hits(query: String) = (DocumentSearch.find(pages, query) as SearchResult.Hits).hits

    @Test
    fun `senza file delle posizioni la ricerca non e disponibile`() {
        assertEquals(SearchResult.NotAvailable, DocumentSearch.find(null, "scadenza"))
    }

    @Test
    fun `una query vuota o di soli spazi non trova nulla`() {
        assertEquals(emptyList<SearchHit>(), hits(""))
        assertEquals(emptyList<SearchHit>(), hits("   "))
    }

    @Test
    fun `ignora maiuscole e accenti e tiene le posizioni del testo originale`() {
        assertEquals(
            listOf(SearchHit(0, 1, 0, 8), SearchHit(2, 0, 0, 8), SearchHit(2, 0, 19, 27)),
            hits("scadenza"),
        )
    }

    @Test
    fun `gli spazi doppi nella query contano come uno`() {
        assertEquals(listOf(SearchHit(0, 0, 0, 11)), hits("quota  fissa"))
    }

    @Test
    fun `una query piu lunga di ogni riga non trova nulla`() {
        assertEquals(emptyList<SearchHit>(), hits("scadenza ripetuta, scadenza e ancora molto altro"))
    }

    @Test
    fun `il riquadro di una riga dritta segue i caratteri`() {
        val q = DocumentSearch.highlight(TextLine("x".repeat(20), 0f, 100f, 200f, 100f, 20f), 5, 10)
        assertEquals(Quad(50f, 100f, 50f, 80f, 100f, 80f, 100f, 100f), q)
    }

    @Test
    fun `il riquadro di una riga storta segue la pendenza`() {
        val q = DocumentSearch.highlight(TextLine("x".repeat(20), 0f, 100f, 200f, 140f, 20f), 5, 10)
        assertNotEquals(q.y0, q.y3, 0.01f)
    }

    private fun single(text: String, query: String) =
        (DocumentSearch.find(listOf(PageText(1000, 1414, listOf(line(text)))), query) as SearchResult.Hits).hits

    @Test
    fun `un accento scomposto nel testo torna sulle lettere originali`() {
        assertEquals(listOf(SearchHit(0, 0, 0, 9)), single("Scade\u0301nza", "scadenza"))
    }

    @Test
    fun `spazi ripetuti e tabulazioni nel testo contano come uno`() {
        assertEquals(listOf(SearchHit(0, 0, 0, 13)), single("Quota   fissa", "quota fissa"))
        assertEquals(listOf(SearchHit(0, 0, 0, 11)), single("Quota\tfissa", "quota fissa"))
    }

    @Test
    fun `gli spazi a inizio riga non spostano le posizioni`() {
        assertEquals(listOf(SearchHit(0, 0, 2, 8)), single("  Totale", "totale"))
    }

    @Test
    fun `le occorrenze non si sovrappongono`() {
        assertEquals(listOf(SearchHit(0, 0, 0, 2), SearchHit(0, 0, 2, 4)), single("aaaa", "aa"))
    }

    @Test
    fun `il riquadro di una riga inclinata ha l'altezza perpendicolare alla base`() {
        // Base da (0,0) a (30,40): lunga 50, altezza 10 verso l'alto.
        val q = DocumentSearch.highlight(TextLine("x".repeat(10), 0f, 0f, 30f, 40f, 10f), 0, 10)
        assertEquals(Quad(0f, 0f, 8f, -6f, 38f, 34f, 30f, 40f), q)
    }

    @Test
    fun `una riga senza lunghezza non da numeri non validi`() {
        val q = DocumentSearch.highlight(TextLine("", 5f, 5f, 5f, 5f, 10f), 0, 0)
        listOf(q.x0, q.y0, q.x1, q.y1, q.x2, q.y2, q.x3, q.y3).forEach { assertTrue(it.isFinite()) }
    }

    @Test
    fun `le lettere strette occupano meno spazio di quelle larghe`() {
        assertEquals(0f, DocumentSearch.position("ill mmm", 0), 0f)
        assertEquals(1f, DocumentSearch.position("ill mmm", 7), 0f)
        // Metà dei caratteri è passata, ma manca ancora quasi tutta la larghezza.
        assertTrue(DocumentSearch.position("ill mmm", 4) < 0.35f)
    }

    @Test
    fun `una riga vuota non ha posizioni strane`() {
        assertEquals(0f, DocumentSearch.position("", 0), 0f)
    }
}
