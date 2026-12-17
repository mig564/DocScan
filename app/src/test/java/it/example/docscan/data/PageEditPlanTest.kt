package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Quali file tiene, crea e cancella una modifica delle pagine. Un file in
 * uso finito tra quelli da cancellare vuol dire pagine perse.
 */
class PageEditPlanTest {

    private val before = DocumentRecord(
        id = "a", title = "t", folderId = "f", createdAtEpochMs = 0,
        pageFiles = listOf("a.p0.enc", "a.p1.enc", "a.p2.enc"), pdfFile = "a.pdf.enc",
    )

    private fun plan(vararg entries: PageEntry, readAll: Boolean = false) =
        PageEditPlan.of(before, entries.toList(), stamp = 17, readAll = readAll)

    private fun existing(i: Int, turns: Int = 0) = PageEntry.Existing("a.p$i.enc", turns)

    private fun assertDisjoint(p: PageEditPlan) {
        assertTrue(p.newFiles.intersect(p.oldFiles.toSet()).isEmpty())
        assertTrue(p.oldFiles.intersect(p.finalFiles.toSet()).isEmpty())
    }

    @Test
    fun `riordinare tiene tutti i file delle pagine`() {
        val p = plan(existing(2), existing(0), existing(1))
        assertEquals(listOf("a.p2.enc", "a.p0.enc", "a.p1.enc"), p.finalFiles)
        assertEquals(listOf("a.pdf17.enc"), p.newFiles)
        assertEquals(listOf("a.pdf.enc"), p.oldFiles)
        assertDisjoint(p)
    }

    @Test
    fun `una pagina ruotata prende un nome nuovo e quella vecchia si sostituisce`() {
        val p = plan(existing(0), existing(1, turns = 1), existing(2))
        assertEquals("a.p17_1.enc", p.finalFiles[1])
        assertEquals(listOf("a.p17_1.enc", "a.pdf17.enc"), p.newFiles)
        assertEquals(listOf("a.p1.enc", "a.pdf.enc"), p.oldFiles)
        assertDisjoint(p)
    }

    @Test
    fun `una pagina tolta va tra quelle da cancellare`() {
        val p = plan(existing(0), existing(2))
        assertEquals(listOf("a.p1.enc", "a.pdf.enc"), p.oldFiles)
        assertDisjoint(p)
    }

    @Test
    fun `una pagina nuova ha un nome nuovo`() {
        val p = plan(existing(0), existing(1), existing(2), PageEntry.Fresh("/cache/x.jpg"))
        assertEquals("a.p17_3.enc", p.finalFiles[3])
        assertTrue("a.p17_3.enc" in p.newFiles)
        assertDisjoint(p)
    }

    @Test
    fun `il testo si riprende dalla posizione di prima, le pagine cambiate si rileggono`() {
        val p = plan(existing(2), existing(0, turns = 1), PageEntry.Fresh("/cache/x.jpg"), existing(1))
        assertEquals(listOf(2, null, null, 1), p.textSource)
    }

    @Test
    fun `senza posizioni salvate si rilegge tutto`() {
        val p = plan(existing(2), existing(0), readAll = true)
        assertEquals(listOf<Int?>(null, null), p.textSource)
    }
}
