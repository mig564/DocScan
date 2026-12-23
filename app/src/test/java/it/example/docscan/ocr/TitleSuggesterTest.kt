package it.example.docscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

/** I nomi proposti dopo la lettura del testo. */
class TitleSuggesterTest {

    private fun title(vararg lines: String) = TitleSuggester.suggest(lines.toList())

    // ------------------------------------------------ Documenti d'identità

    @Test
    fun `da un passaporto si prendono iniziale e cognome`() {
        assertEquals(
            "A. Eriksson",
            title(
                "PASSAPORTO",
                "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
                "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
            ),
        )
    }

    @Test
    fun `da una carta d'identità si prendono iniziale e cognome`() {
        assertEquals(
            "A. Eriksson",
            title(
                "REPUBBLICA ITALIANA",
                "I<UTOD231458907<<<<<<<<<<<<<<<",
                "7408122F1204159UTO<<<<<<<<<<<6",
                "ERIKSSON<<ANNA<MARIA<<<<<<<<<<",
            ),
        )
    }

    @Test
    fun `i simboli letti al posto del riempitivo non contano`() {
        assertEquals(
            "A. Eriksson",
            title(
                "P<UTOERIKSSON«<ANNA‹MARIA<<<<<<<<<<<<<<<<<<<",
                "L898902C36UTO7408122F1204159ZE184226B<≤<<<10",
            ),
        )
    }

    @Test
    fun `senza il nome di battesimo resta il cognome`() {
        assertEquals(
            "Eriksson",
            title(
                "P<UTOERIKSSON<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<",
                "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
            ),
        )
    }

    // -------------------------------------------------- Fatture e ricevute

    @Test
    fun `una fattura prende emittente e numero`() {
        assertEquals(
            "MediaLab Studio Srl · ML-2026-0418",
            title("MediaLab Studio Srl", "Fattura n. ML-2026-0418", "Totale 2.480,00"),
        )
    }

    @Test
    fun `un numero di una sola cifra non diventa la partita IVA della riga sotto`() {
        assertEquals("Acme Srl · 7", title("Acme Srl", "Fattura n. 7", "Partita IVA 12345678903", "Totale 10,00"))
        assertEquals("Acme Srl", title("Acme Srl", "Fattura n.", "Partita IVA 12345678903", "Totale 10,00"))
    }

    @Test
    fun `un numero che comincia per N resta intero`() {
        assertEquals("Acme Srl · NC2024-15", title("Acme Srl", "Fattura n. NC2024-15", "Totale 120,00"))
    }

    @Test
    fun `fattura nr e fattura numero vengono riconosciute`() {
        assertEquals("Acme Srl · 45", title("Acme Srl", "Fattura nr. 45", "Totale 10,00"))
        assertEquals("Acme Srl · 46", title("Acme Srl", "Fattura numero 46", "Totale 10,00"))
    }

    @Test
    fun `il numero si trova anche se l'OCR perde lo spazio`() {
        assertEquals("Enel energia spa · 2026/118", title("ENEL ENERGIA SPA", "Fatturan. 2026/118", "Totale 84.20 €"))
    }

    @Test
    fun `senza numero resta l'emittente`() {
        assertEquals("Bar Centrale", title("Bar Centrale", "Caffe 1,20 €", "Totale 1,20"))
    }

    // ------------------------------------------------------ Altri documenti

    @Test
    fun `una sola parola commerciale non basta`() {
        assertEquals("Verifica di matematica", title("Verifica di matematica", "Documento n. 5", "Calcola il totale"))
    }

    @Test
    fun `iva dentro un'altra parola non conta`() {
        // "definitiva", "attiva" e "privacy" contengono "iva".
        assertEquals(
            "Versione definitiva",
            title("Versione definitiva", "Documento n. 5, fase attiva", "Informativa privacy, totale 3"),
        )
    }

    @Test
    fun `numeri di pagina e simboli si saltano`() {
        assertEquals("Contratto di affitto", title("12", "* * * *", "  ", "Contratto di affitto"))
    }

    @Test
    fun `senza una riga adatta il nome è vuoto`() {
        assertEquals("", title())
        assertEquals("", title("12", "---"))
    }

    // ------------------------------------------------- Maiuscole del nome

    @Test
    fun `un nome tutto maiuscolo prosegue minuscolo`() {
        assertEquals("Verbale di consegna", title("VERBALE DI CONSEGNA", "Si consegna quanto segue"))
        assertEquals("Enel energia spa · FT/2026/AB12", title("ENEL ENERGIA SPA", "Fattura n. FT/2026/AB12", "Totale 84,20"))
    }

    @Test
    fun `un nome tutto minuscolo parte con la maiuscola`() {
        assertEquals("Verbale di consegna", title("verbale di consegna", "Si consegna quanto segue"))
    }

    @Test
    fun `un nome con maiuscole miste resta com'è`() {
        assertEquals("Contratto luce ACME", title("Contratto luce ACME", "Si consegna quanto segue"))
    }

    @Test
    fun `dopo un numero o un simbolo la maiuscola va sulla prima lettera`() {
        assertEquals("1° Sollecito di pagamento", title("1° SOLLECITO DI PAGAMENTO", "Si consegna quanto segue"))
        assertEquals("«Verbale di consegna»", title("«verbale di consegna»", "Si consegna quanto segue"))
    }
}
