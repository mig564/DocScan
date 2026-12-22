package it.example.docscan.ui.detail

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class PagePlacementTest {

    private val delta = 0.01f

    @Test
    fun `una pagina larga usa tutta la larghezza meno il margine`() {
        val place = PagePlacement.fit(viewWidth = 1000f, viewHeight = 2000f, ratio = 0.5f, margin = 10f)
        assertEquals(10f, place.left, delta)
        assertEquals(10f, place.top, delta)
        assertEquals(980f, place.width, delta)
        assertEquals(1960f, place.height, delta)
    }

    @Test
    fun `una pagina lunga si riduce per starci in altezza e resta al centro`() {
        val place = PagePlacement.fit(viewWidth = 1000f, viewHeight = 820f, ratio = 0.5f, margin = 10f)
        assertEquals(800f, place.height, delta)
        assertEquals(400f, place.width, delta)
        assertEquals(300f, place.left, delta)
    }

    @Test
    fun `in colonna lo spazio è alto quanto la pagina`() {
        val place = PagePlacement.fit(viewWidth = 1020f, viewHeight = null, ratio = 0.5f, margin = 10f)
        assertEquals(0f, place.top, delta)
        assertEquals(2000f, place.viewHeight, delta)
    }

    @Test
    fun `ingrandita, la pagina arriva fino ai bordi e non oltre`() {
        val place = PagePlacement.fit(viewWidth = 1000f, viewHeight = 1000f, ratio = 1f, margin = 100f)
        // 800 per 2 fa 1600: a riposo comincia a -300 e può arrivare a 0 o a -600.
        assertEquals(Offset(300f, 300f), place.clamp(Offset(9999f, 9999f), 2f))
        assertEquals(Offset(-300f, -300f), place.clamp(Offset(-9999f, -9999f), 2f))
        assertEquals(Offset(50f, -20f), place.clamp(Offset(50f, -20f), 2f))
    }

    @Test
    fun `se ingrandita ci sta ancora, non esce dallo spazio`() {
        val place = PagePlacement.fit(viewWidth = 1000f, viewHeight = 1000f, ratio = 0.25f, margin = 100f)
        // Larga 200 e ingrandita 400, al centro da 300 a 700.
        assertEquals(300f, place.clamp(Offset(9999f, 0f), 2f).x, delta)
        assertEquals(-300f, place.clamp(Offset(-9999f, 0f), 2f).x, delta)
    }
}
