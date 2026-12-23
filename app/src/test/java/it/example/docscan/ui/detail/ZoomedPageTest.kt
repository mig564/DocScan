package it.example.docscan.ui.detail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

/** Passaggio dal punto toccato al punto della pagina, anche ingrandita. */
class ZoomedPageTest {

    // Larga 800 e alta 1600, da (100, 100).
    private val place = PagePlacement.fit(viewWidth = 1000f, viewHeight = 1800f, ratio = 0.5f, margin = 100f)

    private fun assertPoint(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.01f)
        assertEquals(expected.y, actual.y, 0.01f)
    }

    @Test
    fun `senza ingrandimento conta solo il margine`() {
        val page = ZoomedPage(place, 1f, Offset.Zero)
        assertPoint(Offset(0f, 0f), page.toPage(Offset(100f, 100f)))
        assertPoint(Offset(1f, 2f), page.toPage(Offset(900f, 1700f)))
    }

    @Test
    fun `ingrandita e spostata, il centro segue lo spostamento`() {
        val page = ZoomedPage(place, 2f, Offset(30f, -40f))
        assertPoint(Offset(0.5f, 1f), page.toPage(place.center + Offset(30f, -40f)))
        assertEquals(0.5f, page.toPage(800f), 0.001f)
    }

    @Test
    fun `andata e ritorno danno lo stesso punto`() {
        val page = ZoomedPage(place, 2.5f, Offset(-120f, 75f))
        assertPoint(Offset(321f, 654f), page.toScreen(page.toPage(Offset(321f, 654f))))
    }

    @Test
    fun `senza ingrandimento risponde al dito solo il suo spazio`() {
        assertEquals(Rect(0f, 0f, 1000f, 1800f), ZoomedPage(place, 1f, Offset.Zero).touchArea)
    }

    @Test
    fun `ingrandita risponde al dito dovunque arriva`() {
        // Larga 1600 e alta 3200, con il centro in (500, 900) spostato di (0, 50).
        assertEquals(Rect(-300f, -650f, 1300f, 2550f), ZoomedPage(place, 2f, Offset(0f, 50f)).touchArea)
    }
}
