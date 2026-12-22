package it.example.docscan.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Un PDF incompleto non deve passare per buono: se manca una pagina, non si genera. */
class SearchablePdfBuilderTest {

    /** JPEG ridotto all'essenziale: 100 × 60 pixel, tre canali, nessuna immagine vera. */
    private val jpeg = intArrayOf(
        0xFF, 0xD8,
        0xFF, 0xC0, 0x00, 0x11, 0x08, 0x00, 60, 0x00, 100, 0x03,
        0x01, 0x11, 0x00, 0x02, 0x11, 0x00, 0x03, 0x11, 0x00,
        0xFF, 0xD9,
    ).map { it.toByte() }.toByteArray()

    private fun build(mode: ScanMode, vararg pages: ByteArray?): ByteArray? = runBlocking {
        SearchablePdfBuilder.build(
            pages = pages.map { page -> { page } },
            scanMode = mode,
            fitMode = FitMode.TRUE_SCALE,
            text = null,
            title = "Prova",
            language = "it-IT",
        )
    }

    private val twoSided = ScanMode.entries.first { it.isTwoSided }

    @Test
    fun `con tutte le pagine leggibili il PDF si genera`() {
        assertNotNull(build(ScanMode.DOCUMENT, jpeg, jpeg))
        assertNotNull(build(twoSided, jpeg, jpeg))
    }

    @Test
    fun `una pagina illeggibile ferma tutto il documento`() {
        assertNull(build(ScanMode.DOCUMENT, jpeg, null, jpeg))
    }

    @Test
    fun `una facciata illeggibile ferma il foglio della tessera`() {
        assertNull(build(twoSided, null, jpeg))
        assertNull(build(twoSided, jpeg, null))
        assertNull(build(twoSided, null, null))
    }

    @Test
    fun `una tessera con il solo fronte resta valida`() {
        assertNotNull(build(twoSided, jpeg))
    }
}
