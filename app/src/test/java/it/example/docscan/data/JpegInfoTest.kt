package it.example.docscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/**
 * Lettura dell'intestazione JPEG: decide se una foto entra nel PDF così com'è.
 * Se sbaglia le dimensioni la pagina esce deformata; se prende per buono un
 * JPEG che il PDF non sa leggere, la pagina esce vuota.
 */
class JpegInfoTest {

    private fun jpeg(width: Int, height: Int, type: Int = BufferedImage.TYPE_INT_RGB): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(width, height, type), "jpg", out)
        return out.toByteArray()
    }

    /** [jpeg] con un segmento APP1 Exif che dichiara [orientation], subito dopo l'inizio del file. */
    private fun withExifOrientation(jpeg: ByteArray, orientation: Int, bigEndian: Boolean): ByteArray {
        fun u16(v: Int) = if (bigEndian) byteArrayOf((v shr 8).toByte(), v.toByte()) else byteArrayOf(v.toByte(), (v shr 8).toByte())
        fun u32(v: Int) = if (bigEndian) u16(v shr 16) + u16(v and 0xFFFF) else u16(v and 0xFFFF) + u16(v shr 16)
        val tiff = (if (bigEndian) "MM" else "II").toByteArray() + u16(42) + u32(8) +
            u16(1) + u16(0x0112) + u16(3) + u32(1) + u16(orientation) + u16(0) + u32(0)
        val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte()) + u16Big(payload.size + 2) + payload
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }

    private fun u16Big(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())

    @Test
    fun `dimensioni e canali di un JPEG a colori`() {
        val info = JpegInfo.read(jpeg(640, 480))!!
        assertEquals(640, info.width)
        assertEquals(480, info.height)
        assertEquals(3, info.components)
        assertTrue(info.pdfCompatible)
        assertEquals(1, info.orientation)
    }

    @Test
    fun `un JPEG in grigio ha un canale`() {
        val info = JpegInfo.read(jpeg(100, 200, BufferedImage.TYPE_BYTE_GRAY))!!
        assertEquals(1, info.components)
        assertEquals(100, info.width)
        assertEquals(200, info.height)
    }

    @Test
    fun `l'orientamento EXIF si legge in entrambi gli ordini dei byte`() {
        for (bigEndian in listOf(true, false)) {
            val info = JpegInfo.read(withExifOrientation(jpeg(50, 60), 6, bigEndian))!!
            assertEquals(6, info.orientation)
            assertEquals(50, info.width)
        }
    }

    @Test
    fun `quello che non è un JPEG non passa`() {
        assertNull(JpegInfo.read(ByteArray(0)))
        assertNull(JpegInfo.read("non sono un'immagine".toByteArray()))
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", it) }
        assertNull(JpegInfo.read(png.toByteArray()))
    }

    @Test
    fun `un JPEG troncato prima delle dimensioni non passa`() {
        val full = jpeg(64, 64)
        assertNull(JpegInfo.read(full.copyOf(20)))
    }

    @Test
    fun `una compressione che il PDF non conosce si riconosce`() {
        // SOF3, JPEG senza perdita: il filtro DCTDecode non lo sa leggere.
        val sof3 = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xC3.toByte(), 0, 11, 8, 0, 10, 0, 20, 1, 1, 0x11, 0,
        )
        val info = JpegInfo.read(sof3)!!
        assertFalse(info.pdfCompatible)
        assertEquals(20, info.width)
    }
}
