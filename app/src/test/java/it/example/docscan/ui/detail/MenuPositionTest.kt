package it.example.docscan.ui.detail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** Dove compare il menu "Copia" rispetto al testo scelto. */
class MenuPositionTest {

    private val screen = Rect(0f, 0f, 1000f, 2000f)

    private fun position(around: Rect, visible: Rect = screen) =
        menuPosition(around, visible, menu = Size(300f, 100f), gap = 10f, handle = 40f)

    @Test
    fun `sta sopra il testo e al centro`() {
        assertEquals(Offset(350f, 390f), position(Rect(400f, 500f, 600f, 540f)))
    }

    @Test
    fun `se sopra non c'e posto va sotto le maniglie`() {
        assertEquals(Offset(350f, 140f), position(Rect(400f, 50f, 600f, 90f)))
    }

    @Test
    fun `vicino al bordo non esce dallo schermo`() {
        assertEquals(0f, position(Rect(10f, 500f, 60f, 540f)).x)
        assertEquals(700f, position(Rect(950f, 500f, 990f, 540f)).x)
    }

    @Test
    fun `con tutta la pagina scelta resta in vista in fondo`() {
        assertEquals(1900f, position(Rect(0f, 20f, 1000f, 1980f)).y)
    }

    @Test
    fun `su una pagina scorsa a meta conta solo la parte visibile`() {
        assertEquals(990f, position(Rect(400f, 700f, 600f, 940f), Rect(0f, 800f, 1000f, 2000f)).y)
    }
}
