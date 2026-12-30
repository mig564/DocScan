package it.example.docscan.ui.detail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** Dove finisce una miniatura trascinata nella griglia a tre colonne. */
class DropTargetTest {

    private val step = Size(100f, 150f)

    private fun target(index: Int, x: Float, y: Float) = dropTarget(index, count = 5, offset = Offset(x, y), step = step)

    @Test
    fun `uno spostamento piccolo lascia la pagina al suo posto`() {
        assertEquals(1, target(1, 40f, -60f))
    }

    @Test
    fun `va nella casella più vicina, anche in un'altra riga`() {
        assertEquals(2, target(1, 80f, 0f))
        assertEquals(4, target(1, 10f, 140f))
        assertEquals(0, target(4, -90f, -160f))
    }

    @Test
    fun `fuori dalla griglia si ferma alla prima o all'ultima pagina`() {
        assertEquals(0, target(1, -500f, -500f))
        assertEquals(4, target(3, 200f, 400f))
    }
}
