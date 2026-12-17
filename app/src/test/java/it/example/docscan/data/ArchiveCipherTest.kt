package it.example.docscan.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Random

/**
 * Formato dei file cifrati con la chiave dell'archivio.
 *
 * Un errore qui è il peggiore possibile: o i documenti non si rileggono più, o
 * un file alterato o scambiato passa per buono. Si prova con la crittografia
 * vera della JVM, senza simulazioni.
 */
class ArchiveCipherTest {

    private val key = ArchiveCipher.newArchiveKey()
    private val name = "0b9e.meta.enc"

    private fun bytes(size: Int, seed: Long = 1) = ByteArray(size).also { Random(seed).nextBytes(it) }

    /** Vero se [block] fallisce: un file alterato non deve mai decifrarsi. */
    private fun rejects(block: () -> Unit): Boolean = try {
        block()
        false
    } catch (e: Exception) {
        true
    }

    @Test
    fun `quello che si cifra si rilegge uguale`() {
        for (size in listOf(0, 1, 15, 16, 17, 4096, 3 * 1024 * 1024)) {
            val plain = bytes(size)
            assertArrayEquals(plain, ArchiveCipher.decrypt(key, name, ArchiveCipher.encrypt(key, name, plain)))
        }
    }

    @Test
    fun `due cifrature dello stesso contenuto sono diverse`() {
        // Sale e IV nuovi ogni volta: due file uguali non si riconoscono da fuori.
        val plain = "stesso contenuto".toByteArray()
        assertNotEquals(
            ArchiveCipher.encrypt(key, name, plain).toList(),
            ArchiveCipher.encrypt(key, name, plain).toList(),
        )
    }

    @Test
    fun `un file letto con un altro nome non si decifra`() {
        // Scambiare i metadati di due documenti deve essere impossibile.
        val data = ArchiveCipher.encrypt(key, name, "dati".toByteArray())
        assertTrue(rejects { ArchiveCipher.decrypt(key, "altro.meta.enc", data) })
    }

    @Test
    fun `con un'altra chiave non si decifra`() {
        val data = ArchiveCipher.encrypt(key, name, "dati".toByteArray())
        assertTrue(rejects { ArchiveCipher.decrypt(ArchiveCipher.newArchiveKey(), name, data) })
    }

    @Test
    fun `qualunque byte alterato viene scoperto`() {
        val data = ArchiveCipher.encrypt(key, name, bytes(300))
        // Intestazione, sale, IV, testo cifrato e tag: ogni posizione conta.
        for (i in data.indices) {
            val altered = data.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            if (rejects { ArchiveCipher.decrypt(key, name, altered) }) continue
            fail("byte $i alterato e accettato")
        }
    }

    @Test
    fun `un file troncato non si decifra`() {
        val data = ArchiveCipher.encrypt(key, name, bytes(300))
        for (size in listOf(0, 4, 40, 48, 63, data.size - 1)) {
            assertTrue("troncato a $size", rejects { ArchiveCipher.decrypt(key, name, data.copyOf(size)) })
        }
    }

    @Test
    fun `l'intestazione distingue i file nuovi da quelli vecchi`() {
        assertTrue(ArchiveCipher.hasHeader(ArchiveCipher.encrypt(key, name, ByteArray(0))))
        // Un file del formato precedente comincia con un IV casuale.
        var recognized = 0
        repeat(1000) { seed -> if (ArchiveCipher.hasHeader(bytes(200, seed.toLong()))) recognized++ }
        assertTrue("$recognized file vecchi presi per nuovi", recognized == 0)
        assertFalse(ArchiveCipher.hasHeader(byteArrayOf(0x44, 0x53, 0x41, 0x32)))
    }

    @Test
    fun `una chiave della lunghezza sbagliata si rifiuta`() {
        assertTrue(rejects { ArchiveCipher.encrypt(ByteArray(16), name, ByteArray(1)) })
    }

    @Test
    fun `per riconoscere il formato bastano i primi byte`() {
        val file = ArchiveCipher.encrypt(key, "a.p0.enc", ByteArray(50_000) { it.toByte() })
        assertTrue(ArchiveCipher.hasHeader(file.copyOf(ArchiveCipher.PROBE_SIZE)))
        assertFalse(ArchiveCipher.hasHeader(ByteArray(ArchiveCipher.PROBE_SIZE)))
    }
}
