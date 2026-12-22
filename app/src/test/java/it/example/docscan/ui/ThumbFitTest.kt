package it.example.docscan.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbFitTest {

    @Test
    fun `un A4 riempie il riquadro, anche ritagliato un po' storto`() {
        assertEquals(ThumbFit.FILL, thumbFit(2100, 2970))
        assertEquals(ThumbFit.FILL, thumbFit(2100, 2800))
    }

    @Test
    fun `tessere e foto orizzontali si vedono intere`() {
        assertEquals(ThumbFit.WHOLE, thumbFit(856, 540))
        assertEquals(ThumbFit.WHOLE, thumbFit(4000, 3000))
        assertEquals(ThumbFit.WHOLE, thumbFit(1000, 1000))
        assertEquals(ThumbFit.WHOLE, thumbFit(1000, 1900))
    }

    @Test
    fun `di uno scontrino lungo si vede la parte alta`() {
        assertEquals(ThumbFit.TOP, thumbFit(800, 2400))
    }

    @Test
    fun `dimensioni non valide non danno errore`() {
        assertEquals(ThumbFit.WHOLE, thumbFit(0, 0))
    }
}
