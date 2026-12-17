package it.example.docscan.ui

import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.PageEntry
import it.example.docscan.data.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Modifica delle pagine in memoria, prima di "Fatto". */
class PageEditStateTest {

    private fun doc(pages: Int, mode: ScanMode = ScanMode.DOCUMENT) = DocumentRecord(
        id = "a", title = "t", folderId = "f", createdAtEpochMs = 0,
        pageFiles = (0 until pages).map { "a.p$it.enc" }, scanMode = mode,
    )

    private val five = PageEditState.of(doc(5))

    private fun files(s: PageEditState) = s.entries.map {
        when (it) {
            is PageEntry.Existing -> it.file
            is PageEntry.Fresh -> it.path
        }
    }

    @Test
    fun `non si possono eliminare tutte le pagine`() {
        val all = (0 until 5).fold(five) { s, i -> s.toggle(i) }
        assertFalse(all.canDelete)
        assertEquals(all.entries, all.removeSelected().entries)
    }

    @Test
    fun `quattro rotazioni tornano al punto di partenza`() {
        val one = five.toggle(1)
        val turned = (1..4).fold(one) { s, _ -> s.rotateSelected() }
        assertEquals(0, (turned.entries[1] as PageEntry.Existing).quarterTurns)
        assertFalse(turned.isDirty)
        assertTrue(one.rotateSelected().isDirty)
    }

    @Test
    fun `la prima pagina non va piu a sinistra`() {
        val first = five.toggle(0)
        assertEquals(first.entries, first.moveSelected(-1).entries)
    }

    @Test
    fun `spostando la selezione segue la pagina`() {
        val moved = five.toggle(4).moveTo(4, 0)
        assertEquals(listOf("a.p4.enc", "a.p0.enc", "a.p1.enc", "a.p2.enc", "a.p3.enc"), files(moved))
        assertEquals(setOf(0), moved.selected)
    }

    @Test
    fun `le pagine aggiunte vanno in fondo`() {
        val added = five.append(listOf("x", "y"))
        assertEquals(listOf("x", "y"), files(added).takeLast(2))
        assertTrue(added.entries.last() is PageEntry.Fresh)
        assertTrue(added.isDirty)
    }

    @Test
    fun `rifare una pagina la sostituisce al suo posto`() {
        val redone = five.replace(1, "x")
        assertEquals(PageEntry.Fresh("x"), redone.entries[1])
        assertEquals(5, redone.entries.size)
    }

    @Test
    fun `una carta si puo solo rifare`() {
        val card = PageEditState.of(doc(2, ScanMode.CARD)).toggle(0)
        assertFalse(card.canDelete)
        assertFalse(card.canReorder)
        assertFalse(card.canRotate)
        assertTrue(card.canRetake)
        assertFalse(card.toggle(1).canRetake)
        assertEquals(card.entries, card.rotateSelected().entries)
    }

    @Test
    fun `eliminare toglie le selezionate e svuota la selezione`() {
        val left = five.toggle(1).toggle(3).removeSelected()
        assertEquals(listOf("a.p0.enc", "a.p2.enc", "a.p4.enc"), files(left))
        assertTrue(left.selected.isEmpty())
    }

    @Test
    fun `spostare a destra piu pagine porta con se la selezione`() {
        val moved = five.toggle(1).toggle(2).moveSelected(1)
        assertEquals(listOf("a.p0.enc", "a.p3.enc", "a.p1.enc", "a.p2.enc", "a.p4.enc"), files(moved))
        assertEquals(setOf(2, 3), moved.selected)
    }

    @Test
    fun `spostare a sinistra pagine non vicine ne tiene l'ordine`() {
        val moved = five.toggle(1).toggle(3).moveSelected(-1)
        assertEquals(listOf("a.p1.enc", "a.p0.enc", "a.p3.enc", "a.p2.enc", "a.p4.enc"), files(moved))
        assertEquals(setOf(0, 2), moved.selected)
    }

    @Test
    fun `trascinando avanti le altre selezionate scalano indietro`() {
        val moved = five.toggle(0).toggle(2).moveTo(0, 3)
        assertEquals(listOf("a.p1.enc", "a.p2.enc", "a.p3.enc", "a.p0.enc", "a.p4.enc"), files(moved))
        assertEquals(setOf(3, 1), moved.selected)
    }

    @Test
    fun `trascinando indietro le altre selezionate scalano avanti`() {
        assertEquals(setOf(0, 2), five.toggle(1).toggle(4).moveTo(4, 0).selected)
    }

    @Test
    fun `andata e ritorno non lascia modifiche`() {
        assertFalse(five.moveTo(0, 2).moveTo(2, 0).isDirty)
    }

    @Test
    fun `una pagina nuova si ruota come le altre`() {
        val fresh = PageEntry.Fresh("x")
        assertEquals(0, (1..4).fold<Int, PageEntry>(fresh) { e, _ -> e.rotated() }.quarterTurns)
        assertEquals("x", fresh.source)
    }

    @Test
    fun `rifare una pagina ruotata la riporta dritta`() {
        val redone = five.toggle(1).rotateSelected().replace(1, "x")
        assertEquals(0, redone.entries[1].quarterTurns)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `una rotazione fuori da 0-3 non si costruisce`() {
        PageEntry.Existing("a", quarterTurns = 4)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `una selezione fuori dalle pagine non si costruisce`() {
        five.copy(selected = setOf(9))
    }
}
