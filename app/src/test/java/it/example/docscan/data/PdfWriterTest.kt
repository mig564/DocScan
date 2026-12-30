package it.example.docscan.data

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.TimeZone
import javax.imageio.ImageIO
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Struttura del PDF con testo selezionabile. Un indice sbagliato di un solo
 * byte e il lettore deve "riparare" il file, o lo rifiuta; firme e annotazioni
 * si appoggiano proprio a quell'indice.
 */
class PdfWriterTest {

    private fun jpeg(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", out)
        return out.toByteArray()
    }

    private fun pdf(pages: List<PdfWriter.Page>) = PdfWriter.write(
        pages = pages,
        language = "it-IT",
        createdAt = 1_765_000_000_000L,
        timeZone = TimeZone.getTimeZone("Europe/Rome"),
        fileId = ByteArray(16) { it.toByte() },
    )

    private fun page(text: List<PdfWriter.TextRun> = emptyList()): PdfWriter.Page {
        val image = PdfWriter.Image(jpeg(200, 280), 200, 280)
        return PdfWriter.Page(595f, 842f, listOf(PdfWriter.Placement(image, PdfWriter.Rect(10f, 10f, 575f, 822f))), text)
    }

    private fun latin1(bytes: ByteArray) = String(bytes, Charsets.ISO_8859_1)

    @Test
    fun `ogni voce dell'indice punta al suo oggetto`() {
        val file = pdf(listOf(page(), page(listOf(PdfWriter.TextRun("Totale 12,00", 50f, 700f, 0f, 120f, 12f)))))
        val text = latin1(file)
        val startXref = Regex("startxref\\n(\\d+)\\n%%EOF\\n$").find(text)!!.groupValues[1].toInt()
        assertTrue(text.startsWith("xref\n", startXref))
        val header = Regex("xref\\n0 (\\d+)\\n").find(text, startXref)!!
        val count = header.groupValues[1].toInt()
        var at = header.range.last + 1
        assertEquals("0000000000 65535 f \n", text.substring(at, at + 20))
        for (id in 1 until count) {
            at += 20
            val entry = text.substring(at, at + 20)
            val offset = entry.substring(0, 10).toInt()
            assertTrue("oggetto $id fuori posto: $entry", text.startsWith("$id 0 obj\n", offset))
        }
    }

    @Test
    fun `intestazione, fine, metadati e identificativo`() {
        val text = latin1(pdf(listOf(page())))
        assertTrue(text.startsWith("%PDF-1.7\n%"))
        assertTrue(text.endsWith("%%EOF\n"))
        assertTrue(text.contains("/ID [<000102030405060708090A0B0C0D0E0F> <000102030405060708090A0B0C0D0E0F>]"))
        assertTrue(text.contains("/CreationDate (D:20251206"))
        assertTrue(text.contains("+01'00'"))
        assertTrue(text.contains("/Lang <FEFF"))
    }

    @Test
    fun `senza titolo, così i lettori mostrano il nome del file`() {
        assertFalse(latin1(pdf(listOf(page()))).contains("/Title"))
    }

    @Test
    fun `il JPEG entra intero, byte per byte`() {
        val jpeg = jpeg(120, 90)
        val image = PdfWriter.Image(jpeg, 120, 90)
        val file = pdf(listOf(PdfWriter.Page(595f, 842f, listOf(PdfWriter.Placement(image, PdfWriter.Rect(0f, 0f, 120f, 90f))))))
        val text = latin1(file)
        val start = text.indexOf("/Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n")
        assertTrue(start > 0)
        val dataStart = text.indexOf("stream\n", start) + "stream\n".length
        assertArrayEquals(jpeg, file.copyOfRange(dataStart, dataStart + jpeg.size))
        assertTrue(text.contains("/Width 120 /Height 90 /ColorSpace /DeviceRGB /BitsPerComponent 8"))
    }

    @Test
    fun `lettere italiane e simboli nella codifica WinAnsi`() {
        assertArrayEquals(
            byteArrayOf(0x50, 0x65, 0x72, 0x63, 0x68, 0xE9.toByte(), 0x20, 0x80.toByte(), 0x20, 0xF2.toByte()),
            PdfWriter.winAnsi("Perché € ò"),
        )
    }

    @Test
    fun `una lettera fuori codifica perde l'accento, il resto diventa punto di domanda`() {
        assertEquals("S?", latin1(PdfWriter.winAnsi("Ş中")))
    }

    @Test
    fun `larghezze dell'Helvetica`() {
        // H 722, e 556, l 222, l 222, o 556
        assertEquals(2278, PdfWriter.helveticaWidth(PdfWriter.winAnsi("Hello")))
        // È come E
        assertEquals(PdfWriter.helveticaWidth(PdfWriter.winAnsi("E")), PdfWriter.helveticaWidth(PdfWriter.winAnsi("È")))
    }

    @Test
    fun `una pagina senza testo non dichiara il font`() {
        val text = latin1(pdf(listOf(page())))
        assertFalse(text.contains("/Font << /F1"))
    }
}
