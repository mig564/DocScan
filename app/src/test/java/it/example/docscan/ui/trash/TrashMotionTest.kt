package it.example.docscan.ui.trash

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class TrashMotionTest {

    private val screen = Size(300f, 400f)

    @Test
    fun `dall'angolo in alto a destra il cerchio arriva a quello in basso a sinistra`() {
        assertEquals(500f, farthestCorner(Offset(300f, 0f), screen), 0.01f)
    }

    @Test
    fun `dal centro basta metà diagonale`() {
        assertEquals(250f, farthestCorner(Offset(150f, 200f), screen), 0.01f)
    }
}
