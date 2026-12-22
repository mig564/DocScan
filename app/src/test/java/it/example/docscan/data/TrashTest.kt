package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Quando un documento nel cestino si cancella per sempre. Un errore qui
 * distrugge documenti che l'utente crede ancora recuperabili.
 */
class TrashTest {

    private val day = 24L * 60 * 60 * 1000
    private val deleted = 1_000L * day

    @Test
    fun `scade dopo trenta giorni esatti, non prima`() {
        assertFalse(ArchiveRules.trashExpired(deleted, deleted))
        assertFalse(ArchiveRules.trashExpired(deleted, deleted + 30 * day - 1))
        assertTrue(ArchiveRules.trashExpired(deleted, deleted + 30 * day))
    }

    @Test
    fun `i giorni rimasti si arrotondano per eccesso`() {
        assertEquals(30, ArchiveRules.trashDaysLeft(deleted, deleted))
        assertEquals(30, ArchiveRules.trashDaysLeft(deleted, deleted + 1))
        assertEquals(29, ArchiveRules.trashDaysLeft(deleted, deleted + day))
        assertEquals(1, ArchiveRules.trashDaysLeft(deleted, deleted + 30 * day - 1))
        assertEquals(0, ArchiveRules.trashDaysLeft(deleted, deleted + 45 * day))
    }

    @Test
    fun `con l'orologio spostato indietro non scade e non supera trenta giorni`() {
        assertFalse(ArchiveRules.trashExpired(deleted, deleted - 5 * day))
        assertEquals(30, ArchiveRules.trashDaysLeft(deleted, deleted - 5 * day))
    }
}
