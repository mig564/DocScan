package it.example.docscan.data

import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.TextLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Posizioni del PDF con testo selezionabile: le immagini dove le metteva il PDF
 * di Android, il testo sopra la riga da cui è stato letto. Un errore qui non
 * si vede, ma la selezione evidenzia il punto sbagliato.
 */
class PdfLayoutTest {

    private val tolerance = 0.01f

    @Test
    fun `una pagina verticale entra intera e centrata in un A4 verticale`() {
        val page = PdfLayout.documentPage(1000, 2000)
        assertEquals(595f, page.width, tolerance)
        assertEquals(842f, page.height, tolerance)
        val d = page.frame.drawn
        assertEquals(842f, d.height, tolerance)
        assertEquals((595f - d.width) / 2f, d.x, tolerance)
        assertEquals(0.5f, d.width / d.height, 0.001f)
    }

    @Test
    fun `una pagina orizzontale va in un A4 orizzontale`() {
        val page = PdfLayout.documentPage(3000, 2000)
        assertEquals(842f, page.width, tolerance)
        assertEquals(595f, page.height, tolerance)
    }

    @Test
    fun `in scala reale la carta sta nel suo riquadro senza deformarsi`() {
        val frames = PdfLayout.cardSheet(CardFormat.ID_1, FitMode.TRUE_SCALE, listOf(1000 to 600, 1000 to 640))
        assertEquals(2, frames.size)
        val slot = CardSheet.slots(CardFormat.ID_1).first()
        val slotWidthPt = slot.widthMm * CardSheet.MM_TO_PT
        val d = frames[0].drawn
        assertTrue(d.width <= slotWidthPt + tolerance)
        assertEquals(1000f / 600f, d.width / d.height, 0.001f)
        // Il fronte è in alto: 40 mm dal bordo superiore.
        assertEquals(842f - slot.yMm * CardSheet.MM_TO_PT, d.y + d.height + (slot.heightMm * CardSheet.MM_TO_PT - d.height) / 2f, 0.05f)
        assertEquals(null, frames[0].clip)
    }

    @Test
    fun `riempiendo, l'immagine copre il riquadro e si ritaglia`() {
        val frame = PdfLayout.cardSheet(CardFormat.ID_1, FitMode.FILL, listOf(1000 to 1000)).single()
        val clip = frame.clip!!
        assertTrue(frame.drawn.width >= clip.width - tolerance && frame.drawn.height >= clip.height - tolerance)
        assertEquals(clip.x + clip.width / 2f, frame.drawn.x + frame.drawn.width / 2f, tolerance)
    }

    private val frame = PdfLayout.Frame(PdfWriter.Rect(100f, 200f, 400f, 600f))

    @Test
    fun `una riga in alto a sinistra finisce in alto a sinistra della pagina`() {
        // Immagine 1000 x 1500: scala 0,4 in entrambe le direzioni.
        val text = PageText(1000, 1500, listOf(TextLine("Fattura", 50f, 100f, 450f, 100f, 40f)))
        val run = PdfLayout.textRuns(text, frame).single()
        assertEquals(100f + 50f * 0.4f, run.x, tolerance)
        // Lato basso a y = 800 - 40 = 760, più un quinto dell'altezza (16 pt).
        assertEquals(800f - 100f * 0.4f + 0.2f * 16f, run.y, tolerance)
        assertEquals(400f * 0.4f, run.width, tolerance)
        assertEquals(16f, run.size, tolerance)
        assertEquals(0f, run.angleDegrees, tolerance)
    }

    @Test
    fun `una riga che sale verso destra resta inclinata allo stesso modo`() {
        // Nell'immagine y cresce verso il basso: la destra più in alto vuol dire y minore.
        val text = PageText(1000, 1500, listOf(TextLine("Totale", 0f, 500f, 100f, 400f, 20f)))
        val run = PdfLayout.textRuns(text, frame).single()
        assertEquals(45f, run.angleDegrees, 0.01f)
    }

    @Test
    fun `una riga inclinata di qualche grado si scrive una parola alla volta lungo la riga`() {
        // 5 gradi: sin = 0,0872, cos = 0,9962.
        val text = PageText(1000, 1000, listOf(TextLine("uno due", 100f, 500f, 100f + 996.2f * 0.5f, 500f - 87.2f * 0.5f, 20f)))
        val f = PdfLayout.Frame(PdfWriter.Rect(0f, 0f, 1000f, 1000f))
        val runs = PdfLayout.textRuns(text, f)
        assertEquals(listOf("uno", "due"), runs.map { it.text })
        assertTrue(runs.all { it.angleDegrees == 0f })
        // La seconda parola è più a destra e più in alto, lungo la riga.
        assertTrue(runs[1].x > runs[0].x + runs[0].width)
        val slope = (runs[1].y - runs[0].y) / (runs[1].x - runs[0].x)
        assertEquals(0.0875f, slope, 0.002f)
    }

    @Test
    fun `fuori dal ritaglio il testo non c'è`() {
        val clipped = PdfLayout.Frame(PdfWriter.Rect(0f, 0f, 100f, 100f), clip = PdfWriter.Rect(0f, 0f, 50f, 100f))
        val text = PageText(100, 100, listOf(
            TextLine("dentro", 5f, 50f, 40f, 50f, 5f),
            TextLine("fuori", 60f, 50f, 95f, 50f, 5f),
        ))
        assertEquals(listOf("dentro"), PdfLayout.textRuns(text, clipped).map { it.text })
    }

    @Test
    fun `con i numeri di carta nascosti il testo del PDF li maschera`() {
        val text = PageText(100, 100, listOf(TextLine("Carta 4539 5787 6362 1486", 0f, 50f, 90f, 50f, 5f)))
        val run = PdfLayout.textRuns(text, frame, FieldExtractor::redactPaymentNumbers).single()
        assertTrue(run.text, !run.text.contains("4539") && run.text.endsWith("1486"))
    }

    @Test
    fun `righe vuote o senza dimensioni si saltano`() {
        val text = PageText(100, 100, listOf(
            TextLine("   ", 0f, 10f, 50f, 10f, 5f),
            TextLine("zero", 10f, 10f, 10f, 10f, 5f),
            TextLine("bassa", 0f, 10f, 50f, 10f, 0f),
        ))
        assertTrue(PdfLayout.textRuns(text, frame).isEmpty())
        assertTrue(PdfLayout.textRuns(PageText(0, 0, text.lines), frame).isEmpty())
    }
}
