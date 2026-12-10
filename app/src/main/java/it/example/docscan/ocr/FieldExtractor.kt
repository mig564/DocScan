package it.example.docscan.ocr

import it.example.docscan.data.DocKind
import it.example.docscan.data.ExtractedField

/**
 * Estrae campi etichettati dal testo riconosciuto.
 *
 * Tre regole:
 *
 * 1. Ancorarsi alle etichette, non ai formati. Su una fattura il valore sta
 *    sulla stessa riga della sua etichetta ("Totale € 2.480,00"). Cercare il
 *    solo formato produce falsi positivi.
 * 2. Non estrarre da pagine che non sono documenti. La pagina viene prima
 *    classificata: identità, commerciale o generica. Su una generica non si
 *    estrae nulla.
 * 3. Verificare il verificabile. Codice fiscale, MRZ, IBAN e partita IVA hanno
 *    cifre di controllo: chi le passa vale 100%, chi no lo dichiara.
 */
object FieldExtractor {

    /** Sotto questa soglia il campo non viene mostrato: è rumore, non un dato. */
    private const val CONFIDENCE_FLOOR = 0.5f

    enum class DocType { IDENTITY, COMMERCIAL, GENERIC }

    data class Result(
        val fields: List<ExtractedField>,
        val kind: DocKind,
        val suggestedTitle: String,
        val docType: DocType,
        /**
         * Testo da salvare per la ricerca, con i numeri di carta di pagamento
         * mascherati. Non è il testo grezzo: vedi [redactPaymentNumbers].
         */
        val searchableText: String = "",
    )

    // ------------------------------------------------------------- Pattern

    /**
     * Importo in formato italiano: 2.480,00 oppure 2480,00.
     *
     * Le migliaia si separano solo con il punto. Accettando anche lo spazio,
     * "Qta 3 150,00" diventava 3.150 euro e "IVA 22 100,00" 22.100: quantità e
     * aliquote si incollavano all'importo che le segue. I confini ai lati
     * impediscono di partire o finire in mezzo a un altro numero.
     */
    private val AMOUNT = Regex("""(?<![\d.,])(?:\d{1,3}(?:\.\d{3})+|\d+),\d{2}(?!\d)""")

    private val IBAN = Regex("""\bIT\d{2}(?:\s?[A-Z0-9]){23}\b""", RegexOption.IGNORE_CASE)

    /**
     * Un numero documento contiene sempre almeno una cifra: è il lookahead a
     * garantirlo, e serve a non prendere le parole comuni.
     *
     * Nessuna lunghezza minima: "Fattura n. 7" è un numero documento valido, e
     * chiedendo tre caratteri veniva scartato.
     */
    private val DOC_NUMBER = Regex("""\b(?=[A-Za-z0-9/\-]*\d)[A-Za-z0-9][A-Za-z0-9/\-]*\b""")

    private val DATE = Regex("""\b(\d{1,2})[./\-](\d{1,2})[./\-](\d{2,4})\b""")

    private val VAT_NUMBER = Regex("""\b\d{11}\b""")

    /**
     * Parole che indicano un documento commerciale. Servono almeno due segnali
     * distinti: "totale" da solo compare anche in un tema di matematica.
     */
    private val COMMERCIAL_HINTS = listOf(
        "fattura", "ricevuta", "scontrino", "imponibile", "iva",
        "partita iva", "p.iva", "totale", "importo", "pagamento",
        "cliente", "fornitore", "quantità", "quantita", "qta", "prezzo", "subtotale",
        "€", "eur", "euro",
    ).map(::keyPattern)

    /**
     * Una parola chiave trovata solo come parola intera.
     *
     * Con un semplice `contains`, "iva" si trovava dentro "privacy", "attiva",
     * "definitiva", e "totale" dentro "subtotale": bastava una pagina qualsiasi
     * per sembrare una fattura, e l'etichetta dell'imposta si prendeva importi
     * che non erano suoi. Il confine si mette solo dove la chiave comincia o
     * finisce con una lettera o una cifra: "€" deve poter stare attaccato
     * all'importo.
     *
     * Le chiavi sono in minuscolo e si cercano nella riga già in minuscolo.
     */
    private fun keyPattern(key: String): Regex {
        val start = if (key.first().isLetterOrDigit()) """(?<![\p{L}\p{N}])""" else ""
        val end = if (key.last().isLetterOrDigit()) """(?![\p{L}\p{N}])""" else ""
        return Regex(start + Regex.escape(key) + end)
    }

    // -------------------------------------------------------------- Etichette

    private class Label(
        val name: String,
        keys: List<String>,
        val kind: ValueKind,
    ) {
        val patterns: List<Regex> = keys.map(::keyPattern)
    }

    private enum class ValueKind { AMOUNT, DATE, DOC_NUMBER, VAT, IBAN_VALUE }

    /**
     * L'ordine conta due volte.
     *
     * Fra le chiavi di una stessa etichetta: "totale documento" va prima di
     * "totale", altrimenti la chiave più corta vince sempre.
     *
     * Fra le etichette: "partita iva" va prima di "iva", che altrimenti la
     * intercetta. Su una fattura reale la riga sotto la partita IVA è spesso
     * il totale, e l'imposta finiva per prendersi quell'importo.
     */
    private val LABELS = listOf(
        Label("field_total", listOf("totale documento", "totale da pagare", "importo totale", "totale complessivo", "totale"), ValueKind.AMOUNT),
        Label("field_taxable", listOf("imponibile", "subtotale"), ValueKind.AMOUNT),
        Label("field_vat_number", listOf("partita iva", "p. iva", "p.iva", "piva"), ValueKind.VAT),
        Label("field_vat", listOf("iva", "imposta"), ValueKind.AMOUNT),
        Label(
            "field_document_number",
            listOf(
                "fattura numero", "fattura num", "fattura nr", "fattura n",
                "documento numero", "documento nr", "documento n",
                "ricevuta numero", "ricevuta nr", "ricevuta n",
                "numero documento", "n. fattura",
            ),
            ValueKind.DOC_NUMBER,
        ),
        Label("field_issue_date", listOf("data emissione", "data documento", "data fattura", "data"), ValueKind.DATE),
        Label("field_expiry", listOf("scadenza", "pagamento entro", "da pagare entro"), ValueKind.DATE),
        Label("field_iban", listOf("iban", "coordinate bancarie"), ValueKind.IBAN_VALUE),
    )

    // ----------------------------------------------------------- Entry point

    /**
     * Analizza le righe riconosciute e restituisce i campi trovati.
     *
     * Ordine di lavoro: prima si cerca un documento d'identità, perché codice
     * fiscale e MRZ si verificano da soli e non lasciano dubbi. Se non c'è, si
     * guarda se la pagina sembra commerciale; se non lo è, non si estrae nulla.
     * Meglio nessun campo che un campo inventato.
     *
     * @param lines le righe della pagina nell'ordine in cui compaiono
     * @return campi, tipo di documento e testo già ripulito dai numeri di carta
     */
    fun extract(lines: List<String>): Result {
        val clean = lines.map { it.trim() }.filter { it.isNotBlank() }
        val joined = clean.joinToString("\n")
        val safeText = redactPaymentNumbers(joined)

        identityFields(joined)?.let { fields ->
            return Result(
                fields = stripPaymentData(fields),
                kind = DocKind.FORM,
                suggestedTitle = redactPaymentNumbers(identityTitle(joined)),
                docType = DocType.IDENTITY,
                searchableText = safeText,
            )
        }

        if (!looksCommercial(clean)) {
            return Result(
                fields = emptyList(),
                kind = DocKind.FORM,
                // I titoli nascono dalle righe grezze: senza mascherarli, una
                // carta fotografata aveva il proprio numero come titolo.
                suggestedTitle = redactPaymentNumbers(genericTitle(clean)),
                docType = DocType.GENERIC,
                searchableText = safeText,
            )
        }

        val fields = stripPaymentData(
            commercialFields(clean, joined)
                .filter { it.confidence >= CONFIDENCE_FLOOR }
                .distinctBy { it.label },
        )

        val kind = if (fields.none { it.label == "field_vat_number" } && fields.size <= 3)
            DocKind.RECEIPT else DocKind.FORM

        return Result(
            fields = fields,
            kind = kind,
            suggestedTitle = redactPaymentNumbers(commercialTitle(clean, fields)),
            docType = DocType.COMMERCIAL,
            searchableText = safeText,
        )
    }

    // ------------------------------------------------------------ Identità

    /**
     * Campi di un documento d'identità, oppure null se la pagina non ne contiene.
     *
     * La confidenza è piena solo per i campi il cui checksum torna. Gli altri
     * escono intorno al 55-60%: abbastanza da mostrarli, non da darli per buoni.
     */
    private fun identityFields(text: String): List<ExtractedField>? {
        val cf = ItalianDocumentParser.findCodiceFiscale(text)
        val mrz = ItalianDocumentParser.findMrz(text)
        if (cf == null && mrz == null) return null

        val fields = mutableListOf<ExtractedField>()
        cf?.let {
            fields += ExtractedField("field_tax_code", it.value, if (it.checksumValid) 1f else 0.55f)
        }
        mrz?.let { m ->
            val c = if (m.allChecksumsValid) 1f else 0.6f
            if (m.surname.isNotBlank()) fields += ExtractedField("field_surname", m.surname, c)
            if (m.givenNames.isNotBlank()) fields += ExtractedField("field_given_names", m.givenNames, c)
            fields += ExtractedField(
                "field_document_number", m.documentNumber.value,
                if (m.documentNumber.checksumValid) 1f else 0.58f,
            )
            fields += ExtractedField(
                "field_birth_date",
                ItalianDocumentParser.formatMrzDate(m.birthDate.value, ItalianDocumentParser.MrzDate.BIRTH),
                if (m.birthDate.checksumValid) 1f else 0.58f,
            )
            fields += ExtractedField(
                "field_expiry",
                ItalianDocumentParser.formatMrzDate(m.expiryDate.value, ItalianDocumentParser.MrzDate.EXPIRY),
                if (m.expiryDate.checksumValid) 1f else 0.58f,
            )
            if (m.nationality.isNotBlank()) fields += ExtractedField("field_nationality", m.nationality, c)
        }
        return fields
    }

    // ---------------------------------------------------------- Commerciale

    /** Servono almeno due segnali distinti, per non scambiare una lista della spesa. */
    private fun looksCommercial(lines: List<String>): Boolean {
        val lower = lines.joinToString(" ").lowercase()
        val hits = COMMERCIAL_HINTS.count { it.containsMatchIn(lower) }
        return hits >= 2
    }

    /**
     * Campi di una fattura o ricevuta, cercati riga per riga.
     *
     * Ogni riga viene confrontata con le etichette note; il valore si prende da
     * quello che segue l'etichetta, o dalla riga sotto se lì non c'è nulla,
     * perché nei layout a due colonne il valore scende.
     *
     * Alla fine due reti di sicurezza: se nessuna riga diceva "totale" si
     * propone l'importo più alto a bassa confidenza, e un IBAN valido viene
     * accettato anche senza etichetta, perché si verifica da solo.
     */
    private fun commercialFields(lines: List<String>, joined: String): List<ExtractedField> {
        val found = mutableListOf<ExtractedField>()
        val usedLabels = mutableSetOf<String>()

        lines.forEachIndexed { index, line ->
            val lower = line.lowercase()
            // Vero appena un'etichetta ha preso il suo valore da questa riga.
            var consumed = false

            for (label in LABELS) {
                if (label.name in usedLabels) continue
                val match = label.patterns.firstNotNullOfOrNull { it.find(lower) } ?: continue

                val after = line.substring((match.range.last + 1).coerceAtMost(line.length))
                // Il valore sta dopo l'etichetta sulla stessa riga. Se lì non
                // c'è si guarda la riga sotto, perché nei layout a due colonne
                // il valore scende — ma solo se la riga corrente non ha già
                // dato qualcosa a qualcun altro. Senza questa guardia, su
                //
                //     Partita IVA 12345678903
                //     Totale        2.480,00
                //
                // l'imposta non trovava un importo accanto a "iva" e si
                // prendeva il totale della riga sotto.
                // Il numero documento non ha cifra di controllo, quindi qualsiasi
                // cosa peschi viene creduta. Sta sempre accanto alla sua
                // etichetta ("Fattura n. 7"), quindi lo cerchiamo solo lì: dalla
                // riga sotto si prendeva la partita IVA.
                val canLookAhead = !consumed && label.kind != ValueKind.DOC_NUMBER
                val nextLine = if (canLookAhead) lines.getOrNull(index + 1) else null
                val value = valueFrom(after, label.kind)
                    ?: nextLine?.let { valueFrom(it, label.kind) }
                    ?: continue

                found += ExtractedField(label.name, value.text, value.confidence)
                usedLabels += label.name
                consumed = true
            }
        }

        // Rete di sicurezza: documento commerciale senza riga "Totale"
        // riconosciuta, ma con importi in pagina. L'importo più alto è quasi
        // sempre il totale — quasi, quindi confidenza bassa e dichiarata.
        if ("field_total" !in usedLabels) {
            val amounts = AMOUNT.findAll(joined).map { it.value }.toList()
            amounts.maxByOrNull { parseAmount(it) }?.let {
                found += ExtractedField("field_total", "€ $it", 0.55f)
            }
        }
        // Un IBAN valido è autoverificante: vale anche senza etichetta.
        if ("field_iban" !in usedLabels) {
            IBAN.find(joined)?.value?.replace(" ", "")?.let { iban ->
                if (isIbanValid(iban)) found += ExtractedField("field_iban", formatIban(iban), 1f)
            }
        }
        return found
    }

    private data class Value(val text: String, val confidence: Float)

    /**
     * Estrae il valore dal pezzo di riga che segue l'etichetta.
     *
     * Per gli importi prende l'ultimo della riga: su "Imponibile 2.032,79 IVA
     * 447,21" il numero che conta è quello a destra.
     */
    private fun valueFrom(fragment: String, kind: ValueKind): Value? = when (kind) {
        ValueKind.AMOUNT -> AMOUNT.findAll(fragment).lastOrNull()?.value
            ?.let { Value("€ $it", 0.85f) }

        ValueKind.DATE -> DATE.find(fragment)?.let { m ->
            normalizeDate(m)?.let { Value(it, 0.85f) }
        }

        ValueKind.DOC_NUMBER -> {
            // Solo punteggiatura: l'etichetta ("fattura n", "fattura nr") è già
            // stata tolta tutta. Togliere anche le lettere n/N mangiava l'inizio
            // dei numeri che cominciano così: "NC2024" diventava "C2024".
            val stripped = fragment.trimStart(':', '.', '°', '#', ' ')
            DOC_NUMBER.find(stripped)?.value?.let { Value(it, 0.8f) }
        }

        ValueKind.VAT -> VAT_NUMBER.find(fragment)?.value?.let {
            Value(it, if (isPartitaIvaValid(it)) 1f else 0.45f)
        }

        ValueKind.IBAN_VALUE -> IBAN.find(fragment)?.value?.replace(" ", "")?.let {
            Value(formatIban(it), if (isIbanValid(it)) 1f else 0.5f)
        }
    }

    // ----------------------------------------------- Dati di pagamento

    /**
     * Gruppi di cifre separati da uno spazio o da un trattino, come sono
     * stampati i numeri di carta (PAN) su plastica e scontrini. Non toccano
     * lettere o altre cifre ai lati.
     *
     * Si prende l'intera sequenza e la si esamina gruppo per gruppo, invece di
     * cercare direttamente "13-19 cifre": quella regex era avida e inglobava
     * le cifre che seguono il numero sulla stessa riga ("4111 1111 1111 1111
     * 12/27", "... 12 rate"). Il totale non passava Luhn e la carta restava
     * in chiaro.
     */
    private val DIGIT_RUN = Regex("""(?<![\p{L}\p{N}])\d+(?:[ -]\d+)*(?![\p{L}\p{N}])""")
    private val DIGIT_GROUP = Regex("""\d+""")

    /**
     * Verifica di Luhn. Serve a distinguere un vero PAN da una qualsiasi lunga
     * sequenza di cifre: senza di essa mascheremmo anche numeri di protocollo e
     * codici a barre, rendendo il testo inutilizzabile.
     */
    fun isLuhnValid(digits: String): Boolean {
        val d = digits.filter { it.isDigit() }
        if (d.length !in 13..19) return false
        var sum = 0
        var alternate = false
        for (i in d.length - 1 downTo 0) {
            var n = d[i] - '0'
            if (alternate) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alternate = !alternate
        }
        return sum % 10 == 0
    }

    /**
     * Maschera i numeri di carta lasciando le ultime quattro cifre, che servono
     * a riconoscere la carta e da sole non consentono nulla. Il numero completo
     * non deve finire in un archivio: né nel testo per la ricerca, né nel
     * titolo, né nei campi.
     */
    fun redactPaymentNumbers(text: String): String =
        DIGIT_RUN.replace(text) { m -> redactRun(m.value) }

    /** Vero se [text] contiene un numero di carta valido. */
    fun containsPaymentNumber(text: String): Boolean = redactPaymentNumbers(text) != text

    /**
     * Maschera i PAN dentro una sequenza di gruppi di cifre.
     *
     * Un PAN occupa sempre gruppi interi: per ogni gruppo di partenza si cerca
     * la serie di gruppi consecutivi più lunga che somma 13-19 cifre e passa
     * Luhn. Le serie che si sovrappongono si uniscono e si maschera l'unione.
     * Ciò che sta prima o dopo (una scadenza, un numero di rate) resta com'è.
     *
     * L'unione serve perché anche un gruppo corto davanti al numero può, per
     * caso, formare una serie valida con i primi gruppi della carta ("17 4539
     * 5787 6362"): mascherando solo quella, le ultime otto cifre della carta
     * restavano in chiaro. Fra mascherare troppo e troppo poco, si sceglie
     * troppo; in quel caso cambiano solo le quattro cifre mostrate.
     *
     * Si lavora solo su gruppi interi, non su finestre libere di cifre, per
     * non mascherare pezzi di codici a barre o protocolli: in una lunga
     * sequenza qualsiasi, una finestra su dieci passerebbe Luhn per caso.
     */
    private fun redactRun(run: String): String {
        val groups = DIGIT_GROUP.findAll(run).toList()
        val spans = mergeOverlapping(
            groups.indices.mapNotNull { i -> longestPanFrom(groups, i).takeIf { it >= 0 }?.let { i..it } },
        )
        if (spans.isEmpty()) return run

        val out = StringBuilder()
        var copied = 0
        for (span in spans) {
            val digits = span.joinToString("") { groups[it].value }
            out.append(run, copied, groups[span.first].range.first)
            out.append("•••• •••• •••• ").append(digits.takeLast(4))
            copied = groups[span.last].range.last + 1
        }
        out.append(run, copied, run.length)
        return out.toString()
    }

    /** Unisce gli intervalli di gruppi che si sovrappongono. In ingresso sono ordinati per inizio. */
    private fun mergeOverlapping(spans: List<IntRange>): List<IntRange> {
        val merged = mutableListOf<IntRange>()
        for (span in spans) {
            val last = merged.lastOrNull()
            if (last != null && span.first <= last.last) {
                merged[merged.lastIndex] = last.first..maxOf(last.last, span.last)
            } else {
                merged += span
            }
        }
        return merged
    }

    /**
     * Indice dell'ultimo gruppo del PAN più lungo che comincia al gruppo
     * [start], o -1 se da lì non ne comincia nessuno.
     */
    private fun longestPanFrom(groups: List<MatchResult>, start: Int): Int {
        var digits = ""
        var best = -1
        for (j in start until groups.size) {
            digits += groups[j].value
            if (digits.length > 19) break
            if (isLuhnValid(digits)) best = j
        }
        return best
    }

    /** Nessun campo estratto può contenere un PAN valido. */
    private fun stripPaymentData(fields: List<ExtractedField>): List<ExtractedField> =
        fields.filterNot { containsPaymentNumber(it.value) }

    // ------------------------------------------------------------ Verifiche

    /**
     * Cifra di controllo della partita IVA italiana (variante di Luhn).
     * Trasforma un'ipotesi in un dato certo, o la scarta: undici cifre
     * qualsiasi sono facilissime da trovare per sbaglio in una pagina.
     */
    fun isPartitaIvaValid(piva: String): Boolean {
        if (piva.length != 11 || !piva.all { it.isDigit() }) return false
        var sum = 0
        for (i in 0 until 10) {
            val d = piva[i] - '0'
            sum += if (i % 2 == 0) d else (d * 2).let { if (it > 9) it - 9 else it }
        }
        return piva[10] - '0' == (10 - sum % 10) % 10
    }

    /** Verifica mod-97 dell'IBAN. */
    fun isIbanValid(iban: String): Boolean {
        if (iban.length !in 15..34) return false
        val rearranged = iban.substring(4) + iban.substring(0, 4)
        var remainder = 0
        for (c in rearranged) {
            val chunk = when {
                c.isDigit() -> (c - '0').toString()
                c.isLetter() -> (c.uppercaseChar() - 'A' + 10).toString()
                else -> return false
            }
            for (d in chunk) remainder = (remainder * 10 + (d - '0')) % 97
        }
        return remainder == 1
    }

    // -------------------------------------------------------------- Utilità

    /** Converte un importo in formato italiano (2.480,00) in numero. Zero se non ci riesce. */
    private fun parseAmount(s: String): Double =
        s.replace(".", "").replace(" ", "").replace("\u00A0", "")
            .replace(",", ".").toDoubleOrNull() ?: 0.0

    /** Divide l'IBAN in gruppi di quattro caratteri. */
    private fun formatIban(iban: String): String = iban.uppercase().chunked(4).joinToString(" ")

    /** Scarta date impossibili: l'OCR confonde volentieri le cifre. */
    private fun normalizeDate(m: MatchResult): String? {
        val d = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val yRaw = m.groupValues[3]
        val y = (if (yRaw.length == 2) "20$yRaw" else yRaw).toIntOrNull() ?: return null
        if (d !in 1..31 || mo !in 1..12 || y !in 1900..2100) return null
        return "%02d/%02d/%04d".format(d, mo, y)
    }

    // ---------------------------------------------------------------- Titoli

    /** Titolo proposto per un documento d'identità. */
    private fun identityTitle(text: String): String {
        val mrz = ItalianDocumentParser.findMrz(text)
        if (mrz != null && mrz.surname.isNotBlank()) {
            val cognome = mrz.surname.lowercase().replaceFirstChar { it.uppercase() }
            val iniziale = mrz.givenNames.firstOrNull()?.let { "$it. " } ?: ""
            return "$iniziale$cognome"
        }
        return ""
    }

    /**
     * Titolo proposto per una fattura: emittente e numero documento.
     *
     * L'emittente si cerca nelle prime tre righe, dove sta l'intestazione: è il
     * nome che l'utente cercherà nell'elenco, più del numero di protocollo.
     */
    private fun commercialTitle(lines: List<String>, fields: List<ExtractedField>): String {
        val numero = fields.firstOrNull { it.label == "field_document_number" }?.value
        // L'intestazione è quasi sempre nelle prime righe: è lì che sta il nome
        // dell'emittente, che è ciò che l'utente cerca nell'elenco.
        val emittente = lines.take(3).firstOrNull { it.length in 4..40 && it.any { c -> c.isLetter() } }
        // Vuoto, non "Documento": il ripiego localizzato lo mette il ViewModel.
        return listOfNotNull(emittente, numero).joinToString(" · ")
    }

    /**
     * Titolo proposto per una pagina qualsiasi: la prima riga di lunghezza
     * ragionevole che contenga almeno tre lettere. Salta numeri di pagina e
     * intestazioni fatte di soli simboli.
     *
     * Quando non c'è nulla di utilizzabile restituisce una stringa vuota, non
     * un nome di ripiego: qui non si conosce la lingua scelta dall'utente, e un
     * "Scansione" scritto a mano resterebbe in italiano anche con l'app in
     * inglese. Il ripiego lo mette chi ha le risorse in mano, cioè
     * `sanitizeFileName` nel ViewModel, che legge `scan_default_name`.
     */
    private fun genericTitle(lines: List<String>): String =
        lines.firstOrNull { it.length in 4..48 && it.count { c -> c.isLetter() } >= 3 }
            ?.replaceFirstChar { it.uppercase() }
            ?: ""
}
