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
        // Una CIE emessa nel 2021 e valida dieci anni scade nel 2031, non nel 1931.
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
        // "n." non vale come inizio di numero documento: una parola che comincia
        // per "n", come "Nonostante", non diventa un numero di fattura.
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
        // "partita iva" contiene "iva": l'etichetta dell'imposta non deve
        // prendersi questa riga né scendere a quella del totale.
        val fattura = listOf("Acme Srl", "Fattura n. 7", "Partita IVA 12345678903", "Totale 2.480,00")

        val fields = FieldExtractor.extract(fattura).fields

        assertFalse(fields.any { it.label == "field_vat" })
        assertEquals("\u20AC 2.480,00", fields.first { it.label == "field_total" }.value)
    }

    @Test
    fun `un numero documento di una sola cifra viene riconosciuto`() {
        // Un numero di una cifra è valido, e il numero documento non scende alla
        // riga sotto: senza cifra di controllo, lì prenderebbe la partita IVA.
        val fattura = listOf("Acme Srl", "Fattura n. 7", "Partita IVA 12345678903", "Totale 2.480,00")

        val fields = FieldExtractor.extract(fattura).fields

        assertEquals("7", fields.first { it.label == "field_document_number" }.value)
    }

    @Test
    fun `i campi MRZ escono con chiavi traducibili`() {
        // Tutte le etichette sono chiavi da tradurre, nessuna è testo italiano.
        val cie = listOf(
            "RSSMRA85T10A562S",
            "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
            "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
        )

        val fields = FieldExtractor.extract(cie).fields

        assertTrue(fields.any { it.label == "field_document_number" })
        // Nascita e scadenza con la loro finestra secolo: scambiate, la nascita
        // uscirebbe nel 2074. Valori validi fino al 2062 circa.
        assertEquals("12/08/1974", fields.first { it.label == "field_birth_date" }.value)
        assertEquals("15/04/2012", fields.first { it.label == "field_expiry" }.value)
    }

    @Test
    fun `le reti di sicurezza non duplicano i campi già trovati`() {
        // Se "Totale" e "IBAN" sono già stati letti con l'etichetta, i ripieghi
        // senza etichetta non aggiungono un secondo valore.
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
            "Ricevuta di pagamento",
            "4539 5787 6362 1486",
            "Scadenza 08/29",
            "Totale 0,00",
        )
        val result = FieldExtractor.extract(carta)

        // Pagina commerciale, così i campi si estraggono davvero e il controllo
        // sotto può fallire. Il PAN non deve finire né nei campi né nel testo
        // ricercabile.
        assertEquals(FieldExtractor.DocType.COMMERCIAL, result.docType)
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
        // Scadenza, rate o altre cifre sulla stessa riga non devono impedire il
        // mascheramento del numero di carta. Se per caso anche il PAN più le
        // cifre successive passa Luhn ("…1486 123" ha 19 cifre valide), si
        // maschera tutto il blocco: le ultime quattro mostrate cambiano, ma
        // nessuna cifra del numero resta in chiaro. Fra mascherare troppo e
        // troppo poco, si sceglie troppo.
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
        // Quando le cifre che seguono non formano un PAN, restano com'erano.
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
        // "17 4539 5787 6362" passa Luhn per caso: mascherando solo quella serie,
        // "6362 1486" resterebbe leggibile.
        val out = FieldExtractor.redactPaymentNumbers("17 4539 5787 6362 1486")
        assertFalse(out, out.contains("6362"))
        assertFalse(out, out.contains("4539"))
    }

    @Test
    fun `il PAN non diventa il titolo proposto`() {
        // Il titolo nasce dalle righe grezze, quindi va mascherato anche lui.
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
        // Lo spazio non separa le migliaia: "3 150,00" è una quantità seguita da
        // un importo, non 3.150 euro.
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
        // "privacy" contiene "iva", ma non è l'etichetta dell'imposta.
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
        // "attiva", "definitiva" e "privacy" contengono "iva", ma non sono
        // segnali di un documento commerciale.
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

    @Test
    fun `un IBAN valido non viene scambiato per un numero di carta`() {
        // A gruppi di quattro, "2811 1010 0000 0147 213" passa Luhn: senza
        // l'eccezione per gli IBAN, il campo sparirebbe e la ricerca non lo
        // troverebbe.
        val iban = "IT82 X054 2811 1010 0000 0147 213"
        val fields = FieldExtractor.extract(
            listOf("Acme Srl", "Fattura n. 1", "Totale 10,00", "IBAN $iban"),
        ).fields
        val field = fields.first { it.label == "field_iban" }
        assertEquals(iban, field.value)
        assertEquals(1f, field.confidence)

        assertEquals("IBAN $iban", FieldExtractor.redactPaymentNumbers("IBAN $iban"))
        // Un numero di carta sulla stessa riga si maschera lo stesso.
        val mixed = FieldExtractor.redactPaymentNumbers("IBAN $iban carta 4539 5787 6362 1486")
        assertTrue(mixed, mixed.startsWith("IBAN $iban carta "))
        assertFalse(mixed, mixed.contains("4539"))
    }

    @Test
    fun `un IBAN con spazi doppi o speciali resta intero`() {
        for (iban in listOf(
            "IT82  X054  2811  1010  0000  0147  213",
            "IT82\u00A0X054\u00A02811\u00A01010\u00A00000\u00A00147\u00A0213",
        )) {
            assertEquals(iban, FieldExtractor.redactPaymentNumbers(iban))
            val field = FieldExtractor.extract(listOf("Acme Srl", "Fattura n. 1", "Totale 10,00", "IBAN $iban"))
                .fields.first { it.label == "field_iban" }
            assertEquals("IT82 X054 2811 1010 0000 0147 213", field.value)
        }
    }

    @Test
    fun `un IBAN non valido non protegge le cifre che contiene`() {
        // Cifra di controllo sbagliata: non è un IBAN, e le sue cifre si
        // controllano come tutte le altre.
        val out = FieldExtractor.redactPaymentNumbers("IT00 X054 2811 1010 0000 0147 213")
        assertTrue(out, out.contains("••••"))
    }

    @Test
    fun `un numero di carta con spazi doppi o speciali viene mascherato`() {
        for (line in listOf(
            "4539  5787  6362  1486",
            "4539\u00A05787\u00A06362\u00A01486",
            "4539\t5787\t6362\t1486",
            "4539 - 5787 - 6362 - 1486",
        )) {
            val out = FieldExtractor.redactPaymentNumbers(line)
            assertFalse("PAN in chiaro in: $out", out.contains("4539") || out.contains("5787"))
            assertTrue(FieldExtractor.containsPaymentNumber(line))
        }
    }

    @Test
    fun `un a capo separa due numeri`() {
        // Le righe non si uniscono: "4539 5787" e "6362 1486" su righe diverse
        // non sono una carta, e restano leggibili.
        val text = "Codice 4539 5787\nRif 6362 1486"
        assertEquals(text, FieldExtractor.redactPaymentNumbers(text))
    }

    @Test
    fun `sulla stessa riga imponibile e IVA prendono ciascuno il suo importo`() {
        val fields = FieldExtractor.extract(
            listOf("Acme Srl", "Fattura n. 1", "Imponibile 2.032,79 IVA 447,21", "Totale 2.480,00"),
        ).fields
        assertEquals("€ 2.032,79", fields.first { it.label == "field_taxable" }.value)
        assertEquals("€ 447,21", fields.first { it.label == "field_vat" }.value)
        assertEquals("€ 2.480,00", fields.first { it.label == "field_total" }.value)
    }

    @Test
    fun `un'aliquota non e un importo`() {
        val fields = FieldExtractor.extract(
            listOf("Acme Srl", "Fattura n. 2", "IVA 22,00 % 44,00", "Totale 244,00"),
        ).fields
        assertEquals("€ 44,00", fields.first { it.label == "field_vat" }.value)
    }

    @Test
    fun `subtotale non vale come totale`() {
        val fields = FieldExtractor.extract(
            listOf("Acme Srl", "Fattura n. 3", "Subtotale 100,00", "Totale 122,00"),
        ).fields
        assertEquals("€ 122,00", fields.first { it.label == "field_total" }.value)
        assertEquals("€ 100,00", fields.first { it.label == "field_taxable" }.value)
    }

    @Test
    fun `un numero di carta non diventa numero documento`() {
        val result = FieldExtractor.extract(listOf("Acme Srl", "Ricevuta n. 4539-5787-6362-1486", "Totale 12,00"))
        assertEquals(FieldExtractor.DocType.COMMERCIAL, result.docType)
        assertFalse(result.fields.any { it.label == "field_document_number" })
        assertFalse(result.fields.any { it.value.contains("4539") })
        assertEquals("Acme Srl", result.suggestedTitle)
    }

    // ------------------------------------------------- Maiuscole del nome

    @Test
    fun `un emittente tutto maiuscolo non resta in maiuscolo`() {
        val result = FieldExtractor.extract(listOf("ENEL ENERGIA SPA", "Fattura n. 1184", "Totale 84,20"))
        assertTrue(result.suggestedTitle, result.suggestedTitle.startsWith("Enel energia spa"))
    }

    @Test
    fun `un titolo tutto maiuscolo parte con la maiuscola e prosegue minuscolo`() {
        val result = FieldExtractor.extract(listOf("VERBALE DI CONSEGNA", "Si consegna quanto segue"))
        assertEquals("Verbale di consegna", result.suggestedTitle)
    }

    @Test
    fun `un titolo tutto minuscolo parte con la maiuscola`() {
        val result = FieldExtractor.extract(listOf("verbale di consegna", "Si consegna quanto segue"))
        assertEquals("Verbale di consegna", result.suggestedTitle)
    }

    @Test
    fun `un titolo con maiuscole miste resta com'è`() {
        val result = FieldExtractor.extract(listOf("Contratto luce ACME", "Si consegna quanto segue"))
        assertEquals("Contratto luce ACME", result.suggestedTitle)
    }

    @Test
    fun `il nome completo tiene il numero come stampato`() {
        val result = FieldExtractor.extract(listOf("ENEL ENERGIA SPA", "Fattura n. FT/2026/AB12", "Totale 84,20"))
        assertEquals("Enel energia spa · FT/2026/AB12", result.suggestedTitle)
    }

    @Test
    fun `se il nome comincia con un numero la maiuscola va sulla prima lettera`() {
        val result = FieldExtractor.extract(listOf("1° SOLLECITO DI PAGAMENTO", "Si consegna quanto segue"))
        assertEquals("1° Sollecito di pagamento", result.suggestedTitle)
    }

    @Test
    fun `se il nome comincia con un simbolo la maiuscola va sulla prima lettera`() {
        val result = FieldExtractor.extract(listOf("«verbale di consegna»", "Si consegna quanto segue"))
        assertEquals("«Verbale di consegna»", result.suggestedTitle)
    }
}
