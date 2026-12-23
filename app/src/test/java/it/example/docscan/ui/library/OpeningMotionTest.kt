package it.example.docscan.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningMotionTest {

    @Test
    fun `all'inizio e' tutto fuori posto e alla fine e' tutto arrivato`() {
        for (step in listOf(FolderStep, RowStep, BarStep)) {
            for (index in 0..50) {
                assertEquals(0f, step.progress(index, 0f), 0.001f)
                assertEquals(1f, step.progress(index, OpeningMillis.toFloat()), 0.001f)
            }
        }
    }

    @Test
    fun `i pezzi arrivano uno dopo l'altro`() {
        assertTrue(FolderStep.progress(0, 100f) > FolderStep.progress(1, 100f))
        assertTrue(RowStep.progress(0, 150f) > RowStep.progress(1, 150f))
    }

    @Test
    fun `un elenco lungo non allunga l'animazione`() {
        assertEquals(RowStep.progress(8, 300f), RowStep.progress(500, 300f), 0f)
        assertTrue(OpeningMillis <= 550)
    }
}
