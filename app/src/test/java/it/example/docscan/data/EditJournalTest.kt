package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Il diario della modifica pagine: dopo un'interruzione decide quale
 * versione del documento tenere. Sbagliare qui vuol dire cancellare pagine.
 */
class EditJournalTest {

    private val journal = EditJournal(
        id = "a",
        newFiles = listOf("a.p17_0.enc", "a.pdf17.enc"),
        oldFiles = listOf("a.p1.enc", "a.pdf.enc"),
    )

    @Test
    fun `metadati gia nuovi - si tengono i file nuovi`() {
        assertEquals(
            Recovery.KEEP_NEW_DELETE_OLD,
            journal.recovery(listOf("a.p0.enc", "a.p17_0.enc", "a.pdf17.enc")),
        )
    }

    @Test
    fun `metadati ancora vecchi - si tengono i file vecchi`() {
        assertEquals(
            Recovery.KEEP_OLD_DELETE_NEW,
            journal.recovery(listOf("a.p0.enc", "a.p1.enc", "a.pdf.enc")),
        )
    }

    @Test
    fun `basta un file nuovo citato per tenere i nuovi`() {
        assertEquals(Recovery.KEEP_NEW_DELETE_OLD, journal.recovery(listOf("a.p1.enc", "a.pdf17.enc")))
    }

    @Test
    fun `il diario si rilegge uguale`() {
        assertEquals(journal, EditJournal.decode(journal.encode()))
    }

    @Test
    fun `un diario rovinato non si legge`() {
        assertNull(EditJournal.decode("x".toByteArray()))
    }

    @Test
    fun `un riordino si riconosce dal PDF nuovo`() {
        val j = EditJournal("a", newFiles = listOf("a.pdf17.enc"), oldFiles = listOf("a.pdf.enc"))
        assertEquals(Recovery.KEEP_NEW_DELETE_OLD, j.recovery(listOf("a.p0.enc", "a.p1.enc", "a.pdf17.enc")))
        assertEquals(Recovery.KEEP_OLD_DELETE_NEW, j.recovery(listOf("a.p0.enc", "a.p1.enc", "a.pdf.enc")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un diario senza file nuovi non si costruisce`() {
        EditJournal("a", newFiles = emptyList(), oldFiles = listOf("a.pdf.enc"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un file non puo essere insieme nuovo e vecchio`() {
        EditJournal("a", newFiles = listOf("a.pdf.enc"), oldFiles = listOf("a.pdf.enc"))
    }
}
