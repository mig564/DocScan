package it.example.docscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Scelta del testo con il dito: quale parola si prende e che cosa si copia. */
class SelectableTextTest {

    /** Una riga alta 20, da y - 20 a y, larga 10 per ogni carattere. */
    private fun line(text: String, x: Float, y: Float) =
        TextLine(text, x, y, x + text.length * 10f, y, 20f)

    private val page = PageText(
        1000,
        1414,
        listOf(
            line("Quota fissa mensile", 100f, 100f),
            line("Totale", 100f, 150f),
            line("12,60 euro", 600f, 150f),
        ),
    )

    private val text = SelectableText(page)

    private val quota = WordSpot(0, 0, 5)
    private val fissa = WordSpot(0, 6, 11)
    private val totale = WordSpot(1, 0, 6)

    @Test
    fun `si prende la parola sotto il dito`() {
        assertEquals(fissa, text.wordAt(180f, 90f, slack = 5f))
        assertEquals(totale, text.wordAt(130f, 140f, slack = 5f))
    }

    @Test
    fun `un tocco appena fuori dalla riga vale lo stesso, uno lontano no`() {
        assertEquals(quota, text.wordAt(97f, 104f, slack = 5f))
        assertNull(text.wordAt(400f, 700f, slack = 5f))
    }

    @Test
    fun `trascinando si resta sulla riga alla stessa altezza`() {
        // Il dito è 90 oltre la fine di "Totale" ma solo 45 sotto la prima riga.
        assertEquals(totale, text.nearestWord(250f, 145f))
    }

    @Test
    fun `trascinando lontano dal testo si prende la parola piu vicina`() {
        assertEquals(WordSpot(2, 6, 10), text.nearestWord(990f, 900f))
    }

    @Test
    fun `si copiano le parole scelte, una riga sotto l'altra`() {
        assertEquals("fissa", text.text(TextSelection(fissa, fissa)))
        assertEquals("fissa mensile\nTotale", text.text(TextSelection(fissa, totale)))
    }

    @Test
    fun `le due estremita si possono scambiare`() {
        assertEquals(TextSelection(quota, totale), TextSelection.between(totale, quota))
        assertEquals(TextSelection(quota, fissa), TextSelection.between(fissa, quota))
    }

    @Test
    fun `seleziona tutto prende ogni riga con del testo`() {
        val withBlanks = page.copy(lines = listOf(line(" ", 0f, 50f)) + page.lines + line("", 0f, 900f))
        val whole = SelectableText(withBlanks)
        val all = whole.all()!!
        assertEquals("Quota fissa mensile\nTotale\n12,60 euro", whole.text(all))
        assertEquals(3, whole.quads(all).size)
    }

    @Test
    fun `una pagina senza testo non da nessuna selezione`() {
        val empty = SelectableText(PageText(1000, 1414, emptyList()))
        assertNull(empty.all())
        assertNull(empty.nearestWord(10f, 10f))
        assertNull(empty.wordAt(10f, 10f, slack = 50f))
    }

    @Test
    fun `i riquadri partono e finiscono sulle parole scelte`() {
        val quads = text.quads(TextSelection(fissa, totale))
        assertEquals(2, quads.size)
        assertEquals(100f + 190f * DocumentSearch.position("Quota fissa mensile", 6), quads.first().x0, 0.01f)
        assertEquals(290f, quads.first().x3, 0.01f)
        assertEquals(160f, quads.last().x3, 0.01f)
    }

    @Test
    fun `su una riga in verticale si segue la scrittura`() {
        // Scritta dall'alto in basso: la parte alta delle lettere è a destra.
        val turned = SelectableText(PageText(1000, 1414, listOf(TextLine("uno due", 100f, 100f, 100f, 170f, 20f))))
        assertEquals(WordSpot(0, 0, 3), turned.wordAt(110f, 110f, slack = 2f))
        assertEquals(WordSpot(0, 4, 7), turned.wordAt(110f, 160f, slack = 2f))
        assertNull(turned.wordAt(90f, 110f, slack = 2f))
    }

    /** Una bolletta come la legge l'OCR: prima le voci, con "Totale" fuori posto, poi gli importi. */
    private fun bill(tilt: Float = 0f): SelectableText {
        fun tilted(text: String, x: Float, y: Float): TextLine {
            val end = x + text.length * 10f
            return TextLine(text, x, y + x * tilt, end, y + end * tilt, 20f)
        }
        return SelectableText(
            PageText(
                1000,
                1414,
                listOf(
                    tilted("Energia", 100f, 100f),
                    tilted("Totale", 100f, 200f),
                    tilted("Imposte", 100f, 150f),
                    tilted("59,28", 800f, 100f),
                    tilted("4,00", 800f, 150f),
                    tilted("63,28", 800f, 200f),
                ),
            ),
        )
    }

    @Test
    fun `le righe seguono la pagina e non l'ordine dell'OCR`() {
        val inOrder = "Energia\n59,28\nImposte\n4,00\nTotale\n63,28"
        assertEquals(inOrder, bill().let { it.text(it.all()!!) })
        // Storta di 70 pixel da un lato all'altro: più della distanza fra due righe.
        assertEquals(inOrder, bill(tilt = 0.07f).let { it.text(it.all()!!) })
    }

    @Test
    fun `scendendo in una colonna quella accanto resta fuori`() {
        val bill = bill()
        val energia = bill.nearestWord(110f, 90f)!!
        val imposte = bill.nearestWord(110f, 140f)!!
        assertEquals("Energia\nImposte", bill.text(TextSelection.between(energia, imposte)))
    }

    @Test
    fun `andando verso l'altra colonna si prendono tutte e due`() {
        val bill = bill()
        val energia = bill.nearestWord(110f, 90f)!!
        val tax = bill.nearestWord(810f, 140f)!!
        assertEquals("Energia\n59,28\nImposte\n4,00", bill.text(TextSelection.between(energia, tax)))
    }
}
