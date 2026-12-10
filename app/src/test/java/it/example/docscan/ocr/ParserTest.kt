package it.example.docscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test sulla logica di parsing: gira sulla JVM, senza emulatore.
 *
 * I valori attesi non sono inventati: il codice fiscale RSSMRA85T10A562S e le
 * cifre di controllo ICAO 9303 sono esempi di riferimento pubblicati. Se un
 * giorno qualcuno "ottimizza" l'algoritmo del check char, questi test lo
 * fermano prima che finisca in produzione.
 */
class ParserTest {

    // ------------------------------------------------------- Codice fiscale

    @Test
    fun `codice fiscale valido viene accettato`() {
        assertTrue(ItalianDocumentParser.isCodiceFiscaleValid("RSSMRA85T10A562S"))
        assertTrue(ItalianDocumentParser.isCodiceFiscaleValid("MRTMTT25D09F205Z"))
    }

    @Test
    fun `carattere di controllo errato viene respinto`() {
        assertFalse(ItalianDocumentParser.isCodiceFiscaleValid("RSSMRA85T10A562A"))
    }

    @Test
    fun `formato non valido viene respinto`() {
        assertFalse(ItalianDocumentParser.isCodiceFiscaleValid("RSSMRA85T10A56"))
        // 'G' non è una lettera-mese valida
        assertFalse(ItalianDocumentParser.isCodiceFiscaleValid("RSSMRA85G10A562S"))
    }

    @Test
    fun `codice fiscale estratto da testo rumoroso`() {
        val found = ItalianDocumentParser.findCodiceFiscale(
            "TESSERA SANITARIA\nCod. Fisc. RSSMRA85T10A562S\nScadenza 2030",
        )
        assertNotNull(found)
        assertEquals("RSSMRA85T10A562S", found!!.value)
        assertTrue(found.checksumValid)
    }

    // ---------------------------------------------------------------- MRZ

    @Test
    fun `cifre di controllo ICAO 9303`() {
        assertEquals('3', ItalianDocumentParser.checkDigit("L898902C<"))
        assertEquals('1', ItalianDocumentParser.checkDigit("690806"))
        assertEquals('6', ItalianDocumentParser.checkDigit("940623"))
    }

    @Test
    fun `MRZ TD3 di un passaporto viene letta per intero`() {
        val td3 = """
            P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<
            L898902C36UTO7408122F1204159ZE184226B<<<<<10
        """.trimIndent()

        val mrz = ItalianDocumentParser.findMrz(td3)
        assertNotNull(mrz)
        requireNotNull(mrz)

        assertEquals("ERIKSSON", mrz.surname)
        assertEquals("ANNA MARIA", mrz.givenNames)
        assertEquals("UTO", mrz.nationality)
        assertEquals("740812", mrz.birthDate.value)
        assertTrue(mrz.allChecksumsValid)
    }

    @Test
    fun `date MRZ convertite con la finestra secolo corretta`() {
        val birth = ItalianDocumentParser.MrzDate.BIRTH
        val expiry = ItalianDocumentParser.MrzDate.EXPIRY
        assertEquals("12/08/1974", ItalianDocumentParser.formatMrzDate("740812", birth, currentYear = 2026))
        assertEquals("01/01/2025", ItalianDocumentParser.formatMrzDate("250101", expiry, currentYear = 2026))
    }

    @Test
    fun `una scadenza dopo il 2030 resta nel futuro`() {
        // Regressione: con il limite fisso a 30, una CIE emessa nel 2021 e
        // valida dieci anni risultava scaduta nel 1931.
        val expiry = ItalianDocumentParser.MrzDate.EXPIRY
        assertEquals("15/03/2031", ItalianDocumentParser.formatMrzDate("310315", expiry, currentYear = 2026))
        assertEquals("15/03/2036", ItalianDocumentParser.formatMrzDate("360315", expiry, currentYear = 2026))
        // Un documento scaduto da tempo resta nel passato.
        assertEquals(1998, ItalianDocumentParser.mrzYear(98, expiry, currentYear = 2026))
    }

    @Test
    fun `una data di nascita non cade mai nel futuro`() {
        val birth = ItalianDocumentParser.MrzDate.BIRTH
        assertEquals(1930, ItalianDocumentParser.mrzYear(30, birth, currentYear = 2026))
        assertEquals(2026, ItalianDocumentParser.mrzYear(26, birth, currentYear = 2026))
        assertEquals(1927, ItalianDocumentParser.mrzYear(27, birth, currentYear = 2026))
    }

    // --------------------------------------------------------------- IBAN

    @Test
    fun `IBAN validato con mod 97`() {
        assertTrue(FieldExtractor.isIbanValid("IT60X0542811101000000123456"))
        assertFalse(FieldExtractor.isIbanValid("IT60X0542811101000000123457"))
    }

    // -------------------------------------------------------- Estrazione

    @Test
    fun `da una fattura estrae i campi dalle etichette`() {
        val fattura = listOf(
            "MediaLab Studio Srl",
            "Fattura n. ML-2026-0418",
            "Data emissione 18/07/2026",
            "Imponibile      2.032,79",
            "Totale          2.480,00",
            "Partita IVA 12345678903",
            "IBAN IT60 X054 2811 1010 0000 0123 456",
        )

        val fields = FieldExtractor.extract(fattura).fields

        assertEquals("ML-2026-0418", fields.first { it.label == "field_document_number" }.value)
        // Il totale viene dall'etichetta, non dall'importo più alto: qui le due
        // cose coincidono, ma l'imponibile deve restare un campo distinto.
        assertEquals("\u20AC 2.480,00", fields.first { it.label == "field_total" }.value)
        assertEquals("\u20AC 2.032,79", fields.first { it.label == "field_taxable" }.value)
        assertEquals(1f, fields.first { it.label == "field_vat_number" }.confidence, 0.001f)
        assertEquals(1f, fields.first { it.label == "field_iban" }.confidence, 0.001f)
    }

    @Test
    fun `una pagina di prosa non produce campi inventati`() {
        // Regressione: "n." non deve valere come inizio di numero documento.
        // Con IGNORE_CASE ogni parola che comincia per "n" diventava un numero
        // di fattura: "Nonostante" dava "onostante".
        val libro = listOf(
            "Il capitolo si apre con una considerazione sul metodo.",
            "Nonostante le apparenze, la questione non era risolta.",
            "Numerosi studiosi hanno proposto letture alternative.",
        )

        val result = FieldExtractor.extract(libro)
        assertEquals(FieldExtractor.DocType.GENERIC, result.docType)
        assertTrue(result.fields.isEmpty())
    }

    @Test
    fun `partita IVA con cifra di controllo errata viene scartata`() {
        assertTrue(FieldExtractor.isPartitaIvaValid("12345678903"))
        assertFalse(FieldExtractor.isPartitaIvaValid("12345678901"))

        val fattura = listOf("Acme Srl", "Fattura n. 2026/77", "Totale 120,00", "Partita IVA 12345678901")
        val fields = FieldExtractor.extract(fattura).fields
        assertFalse(fields.any { it.label == "field_vat_number" })
    }

    @Test
    fun `date impossibili vengono rifiutate`() {
        val doc = listOf("Ricevuta n. 5", "Totale 10,00", "Data 45/19/2026")
        val fields = FieldExtractor.extract(doc).fields
        assertFalse(fields.any { it.label == "field_issue_date" })
    }

    @Test
    fun `l'imposta non si prende il totale della riga sotto`() {
        // Regressione: "partita iva" contiene "iva", quindi anche l'etichetta
        // dell'imposta matchava questa riga. Non trovando un importo accanto a
        // sé, scendeva di una riga e si portava via il totale.
        val fattura = listOf("Acme Srl", "Fattura n. 7", "Partita IVA 12345678903", "Totale 2.480,00")

        val fields = FieldExtractor.extract(fattura).fields

        assertFalse(fields.any { it.label == "field_vat" })
        assertEquals("\u20AC 2.480,00", fields.first { it.label == "field_total" }.value)
    }

    @Test
    fun `un numero documento di una sola cifra viene riconosciuto`() {
        // Regressione: il numero era troppo corto per la regex, quindi il campo
        // scendeva alla riga successiva e si prendeva la partita IVA. Il numero
        // documento non ha cifra di controllo: qualsiasi cosa peschi, ci crede.
        val fattura = listOf("Acme Srl", "Fattura n. 7", "Partita IVA 12345678903", "Totale 2.480,00")

        val fields = FieldExtractor.extract(fattura).fields

        assertEquals("7", fields.first { it.label == "field_document_number" }.value)
    }

    @Test
    fun `i campi MRZ escono con chiavi traducibili`() {
        // Regressione: numero documento, data di nascita e scadenza avevano
        // l'etichetta scritta a mano in italiano, e restavano in italiano con
        // l'app in inglese.
        val cie = listOf(
            "RSSMRA85T10A562S",
            "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
            "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
        )

        val fields = FieldExtractor.extract(cie).fields

        assertTrue(fields.any { it.label == "field_document_number" })
        assertTrue(fields.any { it.label == "field_birth_date" })
        assertTrue(fields.any { it.label == "field_expiry" })
    }

    @Test
    fun `le reti di sicurezza non duplicano i campi già trovati`() {
        // Regressione: le due guardie confrontavano "Totale" e "IBAN" con un
        // insieme che contiene le chiavi field_*, quindi non scattavano mai e
        // il ripiego girava anche quando l'etichetta era già stata letta.
        val fattura = listOf(
            "Fattura n. 12",
            "Totale 2.480,00",
            "IBAN IT60 X054 2811 1010 0000 0123 456",
        )

        val fields = FieldExtractor.extract(fattura).fields

        assertEquals(1, fields.count { it.label == "field_total" })
        assertEquals(1, fields.count { it.label == "field_iban" })
    }

    @Test
    fun `su un documento d'identità non inventa campi commerciali`() {
        val cie = listOf(
            "REPUBBLICA ITALIANA",
            "RSSMRA85T10A562S",
            "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
            "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
        )

        val result = FieldExtractor.extract(cie)
        assertEquals(FieldExtractor.DocType.IDENTITY, result.docType)
        assertTrue(result.fields.any { it.label == "field_tax_code" })
        assertFalse(result.fields.any { it.label == "field_total" || it.label == "field_vat_number" })
    }

    @Test
    fun `il numero di carta di pagamento non viene conservato`() {
        assertTrue(FieldExtractor.isLuhnValid("4539 5787 6362 1486"))
        assertFalse(FieldExtractor.isLuhnValid("4539578763621487"))

        val carta = listOf(
            "BANCA ESEMPIO",
            "Carta di credito",
            "4539 5787 6362 1486",
            "Scadenza 08/29",
            "Totale 0,00",
        )
        val result = FieldExtractor.extract(carta)

        // Il PAN non deve finire nè nei campi nè nel testo ricercabile.
        assertFalse(result.fields.any { it.value.contains("4539") })
        assertFalse(result.searchableText.contains("4539"))
        // Le ultime quattro cifre restano: servono a riconoscere la carta e da
        // sole non consentono nulla.
        assertTrue(result.searchableText.contains("1486"))
    }

    @Test
    fun `un numero lungo che non e un PAN resta leggibile`() {
        val text = "Protocollo 2026000123456789 del 18/07/2026"
        assertTrue(FieldExtractor.redactPaymentNumbers(text).contains("2026000123456789"))
    }

    @Test
    fun `le cifre che seguono il PAN sulla stessa riga non lo salvano dal mascheramento`() {
        // Regressione: la regex avida inglobava scadenza e rate, il totale non
        // passava Luhn e la carta restava in chiaro.
        for (line in listOf(
            "Carta 4539 5787 6362 1486 12 rate",
            "4539 5787 6362 1486 08/29",
            "4539 5787 6362 1486 123",
            "VISA 4539578763621486 08 29",
            "4539-5787-6362-1486",
        )) {
            val out = FieldExtractor.redactPaymentNumbers(line)
            assertFalse("PAN in chiaro in: $out", out.contains("4539") || out.contains("5787"))
        }
        // Se per caso anche il PAN più le cifre successive passa Luhn ("...1486
        // 123" ha 19 cifre valide), si maschera tutto il blocco: le ultime
        // quattro mostrate cambiano, ma nessuna cifra del numero resta in chiaro.
        // Fra mascherare troppo e troppo poco, si sceglie troppo.
        // Quello che segue il numero resta com'era.
        assertEquals(
            "Carta •••• •••• •••• 1486 12 rate",
            FieldExtractor.redactPaymentNumbers("Carta 4539 5787 6362 1486 12 rate"),
        )
        // Qui invece anche "5787 6362 1486 08" passa Luhn per caso: si maschera
        // l'unione, mese compreso. Nessuna cifra della carta resta in chiaro.
        val scadenza = FieldExtractor.redactPaymentNumbers("4539 5787 6362 1486 08/29")
        assertFalse(scadenza, Regex("""4539|5787|6362""").containsMatchIn(scadenza))
        assertTrue(scadenza, scadenza.endsWith("/29"))
    }

    @Test
    fun `un gruppo corto davanti al PAN non lascia in chiaro le ultime cifre`() {
        // Regressione: "17 4539 5787 6362" passa Luhn per caso; mascherando
        // solo quella serie, "1486" e "6362" restavano leggibili insieme.
        val out = FieldExtractor.redactPaymentNumbers("17 4539 5787 6362 1486")
        assertFalse(out, out.contains("6362"))
        assertFalse(out, out.contains("4539"))
    }

    @Test
    fun `il PAN non diventa il titolo proposto`() {
        // Regressione: i titoli nascevano dalle righe grezze, prima del
        // mascheramento.
        val carta = FieldExtractor.extract(listOf("Carta 4539 5787 6362 1486", "Scadenza 08/29"))
        assertFalse(carta.suggestedTitle.contains("4539"))

        val scontrino = FieldExtractor.extract(
            listOf("VISA 4539 5787 6362 1486", "Ricevuta n. 9", "Totale 12,00", "Importo pagato 12,00"),
        )
        assertFalse(scontrino.suggestedTitle.contains("4539"))
    }

    @Test
    fun `numeri attaccati a lettere o cifre non vengono toccati`() {
        // IBAN e codici: le cifre stanno attaccate a lettere, non sono un PAN
        // stampato da solo.
        val iban = "IT60X0542811101000000123456"
        assertEquals(iban, FieldExtractor.redactPaymentNumbers(iban))
        val codice = "COD4539578763621486X"
        assertEquals(codice, FieldExtractor.redactPaymentNumbers(codice))
    }

    // ------------------------------------------- Importi e parole chiave

    @Test
    fun `una quantita non si incolla all'importo che la segue`() {
        // Regressione: lo spazio valeva come separatore delle migliaia, quindi
        // "3 150,00" diventava 3.150 euro.
        val ricevuta = listOf("Bar Centrale", "Ricevuta n. 9", "Caffe 3 150,00", "Totale 4,50")
        val fields = FieldExtractor.extract(ricevuta).fields
        assertEquals("\u20AC 4,50", fields.first { it.label == "field_total" }.value)

        // Senza etichetta "Totale" vince l'importo più alto: deve essere 150,00,
        // non 3.150,00.
        val senzaTotale = listOf("Scontrino", "Prezzo unitario", "Qta 3 150,00", "Importo 12,00")
        val total = FieldExtractor.extract(senzaTotale).fields.first { it.label == "field_total" }
        assertEquals("\u20AC 150,00", total.value)
    }

    @Test
    fun `iva dentro un'altra parola non vale come etichetta`() {
        // Regressione: "privacy" contiene "iva", e l'imposta si prendeva
        // l'importo della riga.
        val fattura = listOf(
            "Acme Srl",
            "Fattura n. 12",
            "Informativa privacy 5,00",
            "Totale 120,00",
        )
        val fields = FieldExtractor.extract(fattura).fields
        assertFalse(fields.any { it.label == "field_vat" })
    }

    @Test
    fun `una prosa con parole che contengono le chiavi resta generica`() {
        // "attiva" e "definitiva" contengono "iva", "subtotale" non c'è: prima
        // bastavano due sottostringhe per sembrare un documento commerciale.
        val testo = listOf(
            "La versione definitiva del regolamento",
            "entra in vigore dopo la fase attiva di consultazione.",
            "Informativa sulla privacy allegata.",
        )
        assertEquals(FieldExtractor.DocType.GENERIC, FieldExtractor.extract(testo).docType)
    }

    @Test
    fun `un numero documento che comincia per N resta intero`() {
        val fattura = listOf("Acme Srl", "Fattura n. NC2024-15", "Totale 120,00")
        val fields = FieldExtractor.extract(fattura).fields
        assertEquals("NC2024-15", fields.first { it.label == "field_document_number" }.value)
    }

    @Test
    fun `fattura nr e fattura numero vengono riconosciute`() {
        val nr = FieldExtractor.extract(listOf("Acme Srl", "Fattura nr. 45", "Totale 10,00")).fields
        assertEquals("45", nr.first { it.label == "field_document_number" }.value)

        val numero = FieldExtractor.extract(listOf("Acme Srl", "Fattura numero 46", "Totale 10,00")).fields
        assertEquals("46", numero.first { it.label == "field_document_number" }.value)
    }
}
