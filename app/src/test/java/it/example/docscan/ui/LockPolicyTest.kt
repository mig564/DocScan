package it.example.docscan.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quando l'app si blocca: troppo spesso è fastidiosa, troppo poco non protegge. */
class LockPolicyTest {

    @Test
    fun `un'uscita breve non blocca, una lunga sì`() {
        val p = LockPolicy(graceMs = 60_000)
        p.onLeave(1_000)
        assertFalse(p.onReturn(30_000, enabled = true))
        p.onLeave(100_000)
        assertTrue(p.onReturn(170_000, enabled = true))
    }

    @Test
    fun `con il blocco spento non si blocca mai`() {
        val p = LockPolicy(graceMs = 1)
        p.onLeave(0)
        assertFalse(p.onReturn(1_000_000, enabled = false))
    }

    @Test
    fun `il primo avvio non conta come ritorno`() {
        assertFalse(LockPolicy().onReturn(5_000_000, enabled = true))
    }

    @Test
    fun `durante lo scanner il margine è più ampio, ma solo per quel giro`() {
        val p = LockPolicy(graceMs = 60_000, externalGraceMs = 600_000)
        p.expectExternalReturn()
        p.onLeave(0)
        assertFalse(p.onReturn(300_000, enabled = true))
        // Il giro dopo, senza scanner, torna il margine normale.
        p.onLeave(400_000)
        assertTrue(p.onReturn(500_000, enabled = true))
    }

    @Test
    fun `anche dallo scanner, dopo troppo tempo si blocca`() {
        val p = LockPolicy(graceMs = 60_000, externalGraceMs = 600_000)
        p.expectExternalReturn()
        p.onLeave(0)
        assertTrue(p.onReturn(700_000, enabled = true))
    }

    @Test
    fun `una schermata di sistema annullata non lascia il margine lungo`() {
        // Il selettore della condivisione mette l'app solo in pausa: si annulla,
        // l'app riprende senza essere mai andata in background.
        val p = LockPolicy(graceMs = 60_000, externalGraceMs = 600_000)
        p.expectExternalReturn()
        p.onResume()
        p.onLeave(0)
        assertTrue(p.onReturn(300_000, enabled = true))
    }

    @Test
    fun `tornando davvero dallo scanner il rientro non cancella il margine prima del tempo`() {
        // onStart arriva prima di onResume: il margine è già stato usato lì.
        val p = LockPolicy(graceMs = 60_000, externalGraceMs = 600_000)
        p.expectExternalReturn()
        p.onLeave(0)
        assertFalse(p.onReturn(300_000, enabled = true))
        p.onResume()
    }
}
