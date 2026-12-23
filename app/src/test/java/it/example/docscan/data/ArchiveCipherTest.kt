package it.example.docscan.data

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Formato dei file cifrati con la chiave dell'archivio.
 *
 * Qui un errore costa più che altrove: i documenti non si rileggono più,
 * oppure un file alterato o scambiato passa per buono. I test usano la
 * crittografia vera della JVM.
 */
class ArchiveCipherTest {

    private val key = ArchiveCipher.newArchiveKey()
    private val name = "0b9e.meta.enc"

    private fun bytes(size: Int, seed: Long = 1) = ByteArray(size).also { Random(seed).nextBytes(it) }

    /** Vero se [block] solleva un'eccezione. */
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
        // Sale e IV cambiano ogni volta, così da fuori due file uguali non si riconoscono.
        val plain = "stesso contenuto".toByteArray()
        assertNotEquals(
            ArchiveCipher.encrypt(key, name, plain).toList(),
            ArchiveCipher.encrypt(key, name, plain).toList(),
        )
    }

    @Test
    fun `un file letto con un altro nome non si decifra`() {
        // Così nessuno può scambiare i metadati di due documenti.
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
        // Si prova ogni posizione: intestazione, sale, IV, testo cifrato e tag.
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
    fun `una chiave della lunghezza sbagliata si rifiuta`() {
        assertTrue(rejects { ArchiveCipher.encrypt(ByteArray(16), name, ByteArray(1)) })
    }
}
