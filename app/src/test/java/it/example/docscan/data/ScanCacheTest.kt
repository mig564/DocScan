package it.example.docscan.data

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pulizia delle pagine in chiaro lasciate dallo scanner.
 *
 * Il rischio da escludere è cancellare qualcosa fuori dalla cache dell'app:
 * i percorsi arrivano da Uri esterne.
 */
class ScanCacheTest {

    private lateinit var root: File
    private lateinit var cache: File
    private lateinit var outside: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("scancache").toFile()
        cache = File(root, "cache").apply { mkdirs() }
        outside = File(root, "fuori").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun page(dir: File, name: String) = File(dir, name).apply {
        parentFile.mkdirs()
        writeText("jpeg")
    }

    @Test
    fun `cancella le pagine dentro la cache`() {
        val p = page(File(cache, ScanCache.SCANNER_DIR), "p1.jpg")
        assertEquals(1, ScanCache(cache).delete(listOf(p)))
        assertFalse(p.exists())
    }

    @Test
    fun `non tocca mai un file fuori dalla cache`() {
        val altrui = page(outside, "foto.jpg")
        // Anche passando dalla cache con "..".
        val furbo = File(cache, "../fuori/foto.jpg")
        assertEquals(0, ScanCache(cache).delete(listOf(altrui, furbo)))
        assertTrue(altrui.exists())
    }

    @Test
    fun `la cartella stessa della cache non conta come dentro`() {
        assertFalse(ScanCache(cache).owns(cache))
        // Un fratello con lo stesso prefisso nel nome non è la cache.
        val sibling = page(File(root, "cache-altro"), "x.jpg")
        assertFalse(ScanCache(cache).owns(sibling))
    }

    @Test
    fun `la pulizia all'avvio toglie solo le pagine vecchie`() {
        val now = 10_000_000L
        val vecchia = page(File(cache, ScanCache.SCANNER_DIR), "vecchia.jpg").apply { setLastModified(now - 2 * 3_600_000) }
        val recente = page(File(cache, ScanCache.SCANNER_DIR), "recente.jpg").apply { setLastModified(now - 60_000) }
        val condivisa = page(File(cache, "condivisi"), "doc.pdf").apply { setLastModified(now - 2 * 3_600_000) }

        assertEquals(1, ScanCache(cache).sweepStale(maxAgeMs = 3_600_000, nowMs = now))
        assertFalse(vecchia.exists())
        // Una scansione appena fatta può essere in arrivo all'app ricreata.
        assertTrue(recente.exists())
        // Fuori dalla cartella dello scanner non si pulisce.
        assertTrue(condivisa.exists())
    }

    @Test
    fun `senza cartella dello scanner la pulizia non fa nulla`() {
        assertEquals(0, ScanCache(cache).sweepStale(maxAgeMs = 0))
    }
}
