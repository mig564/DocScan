package it.example.docscan.ocr

import it.example.docscan.data.DocKind
import java.util.Locale

/**
 * Estrae campi etichettati dal testo riconosciuto. Servono a proporre nome e
 * tipo di documento: non si mostrano e non si salvano.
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

    /** Sotto questa soglia il campo si scarta: è rumore, non un dato. */
    private const val CONFIDENCE_FLOOR = 0.5f

    data class Result(
        val fields: List<ExtractedField>,
        val kind: DocKind,
        val suggestedTitle: String,
        /** Testo da salvare per la ricerca: una riga per riga letta. */
        val searchableText: String = "",
    )

    /** Il testo da salvare per la ricerca: una riga per riga letta, senza le righe vuote. */
    fun searchableText(lines: List<String>): String =
        lines.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")

    // ------------------------------------------------------------- Pattern

    /**
     * Importo in formato italiano: 2.480,00 oppure 2480,00.
     *
     * Le migliaia si separano solo con il punto: con lo spazio, in "Qta 3
     * 150,00" la quantità si attaccherebbe all'importo. I confini ai lati
     * impediscono di partire o finire in mezzo a un altro numero, e un numero
     * seguito da "%" è un'aliquota, non un importo.
     */
    private val AMOUNT = Regex("""(?<![\d.,])(?:\d{1,3}(?:\.\d{3})+|\d+),\d{2}(?!\d)(?![ \u00A0]*%)""")

    /**
     * IBAN italiano. Fra i caratteri accetta spazi, anche doppi o non
     * separabili, e tabulazioni, ma non l'a capo: un IBAN non va cercato a
     * cavallo di due righe.
     */
    private val IBAN = Regex("""\bIT\d{2}(?:[\p{Zs}\t]*[A-Z0-9]){23}\b""", RegexOption.IGNORE_CASE)

    /**
     * Numero documento: almeno una cifra, garantita dal lookahead, per non
     * prendere parole comuni. Nessuna lunghezza minima: "Fattura n. 7" è valido.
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
     * Una parola chiave cercata solo come parola intera, così "iva" non si
     * trova dentro "privacy" né "totale" dentro "subtotale". Il confine si mette
     * solo dove la chiave comincia o finisce con una lettera o una cifra: "€"
     * può stare attaccato all'importo.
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
     * intercetterebbe.
     */
    private val LABELS = listOf(
        Label(FieldKey.TOTAL, listOf("totale documento", "totale da pagare", "importo totale", "totale complessivo", "totale"), ValueKind.AMOUNT),
        Label(FieldKey.TAXABLE, listOf("imponibile", "subtotale"), ValueKind.AMOUNT),
        Label(FieldKey.VAT_NUMBER, listOf("partita iva", "p. iva", "p.iva", "piva"), ValueKind.VAT),
        Label(FieldKey.VAT, listOf("iva", "imposta"), ValueKind.AMOUNT),
        Label(
            FieldKey.DOCUMENT_NUMBER,
            listOf(
                "fattura numero", "fattura num", "fattura nr", "fattura n",
                "documento numero", "documento nr", "documento n",
                "ricevuta numero", "ricevuta nr", "ricevuta n",
                "numero documento", "n. fattura",
            ),
            ValueKind.DOC_NUMBER,
        ),
        Label(FieldKey.ISSUE_DATE, listOf("data emissione", "data documento", "data fattura", "data"), ValueKind.DATE),
        Label(FieldKey.EXPIRY, listOf("scadenza", "pagamento entro", "da pagare entro"), ValueKind.DATE),
        Label(FieldKey.IBAN, listOf("iban", "coordinate bancarie"), ValueKind.IBAN_VALUE),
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
     * @return campi, tipo di documento, nome proposto e testo per la ricerca
     */
    fun extract(lines: List<String>): Result {
        val clean = lines.map { it.trim() }.filter { it.isNotBlank() }
        val joined = clean.joinToString("\n")
        val text = searchableText(clean)

        val mrz = ItalianDocumentParser.findMrz(joined)
        identityFields(joined, mrz)?.let { fields ->
            return Result(
                fields = fields,
                kind = DocKind.FORM,
                suggestedTitle = identityTitle(mrz),
                searchableText = text,
            )
        }

        if (!looksCommercial(clean)) {
            return Result(
                fields = emptyList(),
                kind = DocKind.FORM,
                suggestedTitle = genericTitle(clean),
                searchableText = text,
            )
        }

        val fields = commercialFields(clean, joined)
            .filter { it.confidence >= CONFIDENCE_FLOOR }
            .distinctBy { it.label }

        val kind = if (fields.none { it.label == FieldKey.VAT_NUMBER } && fields.size <= 3)
            DocKind.RECEIPT else DocKind.FORM

        return Result(
            fields = fields,
            kind = kind,
            suggestedTitle = commercialTitle(clean, fields),
            searchableText = text,
        )
    }

    // ------------------------------------------------------------ Identità

    /**
     * Campi di un documento d'identità, oppure null se la pagina non ne contiene.
     *
     * La confidenza è piena solo per i campi il cui checksum torna. Gli altri
     * escono intorno al 55-60%: abbastanza da proporre un nome, non da darli per buoni.
     */
    private fun identityFields(text: String, mrz: ItalianDocumentParser.Mrz?): List<ExtractedField>? {
        val cf = ItalianDocumentParser.findCodiceFiscale(text)
        if (cf == null && mrz == null) return null

        val fields = mutableListOf<ExtractedField>()
        cf?.let {
            fields += ExtractedField(FieldKey.TAX_CODE, it.value, if (it.checksumValid) 1f else 0.55f)
        }
        mrz?.let { m ->
            val c = if (m.allChecksumsValid) 1f else 0.6f
            if (m.surname.isNotBlank()) fields += ExtractedField(FieldKey.SURNAME, m.surname, c)
            if (m.givenNames.isNotBlank()) fields += ExtractedField(FieldKey.GIVEN_NAMES, m.givenNames, c)
            fields += ExtractedField(
                FieldKey.DOCUMENT_NUMBER, m.documentNumber.value,
                if (m.documentNumber.checksumValid) 1f else 0.58f,
            )
            fields += ExtractedField(
                FieldKey.BIRTH_DATE,
                ItalianDocumentParser.formatMrzDate(m.birthDate.value, ItalianDocumentParser.MrzDate.BIRTH),
                if (m.birthDate.checksumValid) 1f else 0.58f,
            )
            fields += ExtractedField(
                FieldKey.EXPIRY,
                ItalianDocumentParser.formatMrzDate(m.expiryDate.value, ItalianDocumentParser.MrzDate.EXPIRY),
                if (m.expiryDate.checksumValid) 1f else 0.58f,
            )
            if (m.nationality.isNotBlank()) fields += ExtractedField(FieldKey.NATIONALITY, m.nationality, c)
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
                // Il valore sta dopo l'etichetta sulla stessa riga, o nella riga
                // sotto nei layout a due colonne. La riga sotto si guarda solo
                // se questa non ha già dato un valore a un'altra etichetta: su
                //
                //     Partita IVA 12345678903
                //     Totale        2.480,00
                //
                // l'imposta prenderebbe il totale. Il numero documento si cerca
                // solo sulla sua riga: non ha cifra di controllo, e sotto
                // troverebbe facilmente la partita IVA.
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
        if (FieldKey.TOTAL !in usedLabels) {
            val amounts = AMOUNT.findAll(joined).map { it.value }.toList()
            amounts.maxByOrNull { parseAmount(it) }?.let {
                found += ExtractedField(FieldKey.TOTAL, "€ $it", 0.55f)
            }
        }
        // Un IBAN valido è autoverificante: vale anche senza etichetta.
        if (FieldKey.IBAN !in usedLabels) {
            IBAN.find(joined)?.value?.filterNot(Char::isWhitespace)?.let { iban ->
                if (isIbanValid(iban)) found += ExtractedField(FieldKey.IBAN, formatIban(iban), 1f)
            }
        }
        return found
    }

    private data class Value(val text: String, val confidence: Float)

    /** Dove comincia in [fragment] la prima etichetta nota; la sua lunghezza se non ce n'è. */
    private fun nextLabelAt(fragment: String): Int {
        val lower = fragment.lowercase()
        val first = LABELS.flatMap { it.patterns }.mapNotNull { it.find(lower)?.range?.first }.minOrNull()
        return (first ?: fragment.length).coerceAtMost(fragment.length)
    }

    /**
     * Estrae il valore dal pezzo di riga che segue l'etichetta.
     *
     * Un importo si cerca fino all'etichetta successiva: su "Imponibile
     * 2.032,79 IVA 447,21" l'imponibile è 2.032,79 e 447,21 è dell'IVA. Fra
     * più importi prima della prossima etichetta vale l'ultimo ("Totale 3
     * pezzi 12,00 € 36,00"). Se l'etichetta è seguita subito da un'altra
     * ("Totale imponibile 100,00"), si prende l'ultimo importo della riga.
     */
    private fun valueFrom(fragment: String, kind: ValueKind): Value? = when (kind) {
        ValueKind.AMOUNT -> {
            val own = fragment.substring(0, nextLabelAt(fragment))
            (AMOUNT.findAll(own).lastOrNull() ?: AMOUNT.findAll(fragment).lastOrNull())
                ?.value?.let { Value("€ $it", 0.85f) }
        }

        ValueKind.DATE -> DATE.find(fragment)?.let { m ->
            normalizeDate(m)?.let { Value(it, 0.85f) }
        }

        ValueKind.DOC_NUMBER -> {
            // Solo punteggiatura: l'etichetta ("fattura nr") è già stata tolta,
            // e le lettere possono essere l'inizio del numero ("NC2024").
            val stripped = fragment.trimStart(':', '.', '°', '#', ' ')
            DOC_NUMBER.find(stripped)?.value?.let { Value(it, 0.8f) }
        }

        ValueKind.VAT -> VAT_NUMBER.find(fragment)?.value?.let {
            Value(it, if (isPartitaIvaValid(it)) 1f else 0.45f)
        }

        ValueKind.IBAN_VALUE -> IBAN.find(fragment)?.value?.filterNot(Char::isWhitespace)?.let {
            Value(formatIban(it), if (isIbanValid(it)) 1f else 0.5f)
        }
    }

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
    private fun identityTitle(mrz: ItalianDocumentParser.Mrz?): String {
        if (mrz != null && mrz.surname.isNotBlank()) {
            val surname = mrz.surname.lowercase().replaceFirstChar { it.uppercase() }
            val initial = mrz.givenNames.firstOrNull()?.let { "$it. " } ?: ""
            return "$initial$surname"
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
        val number = fields.firstOrNull { it.label == FieldKey.DOCUMENT_NUMBER }?.value
        val issuer = lines.take(3).firstOrNull { it.length in 4..40 && it.any { c -> c.isLetter() } }
        // Vuoto se non c'è nulla: il ripiego localizzato lo mette chi chiama.
        return listOfNotNull(issuer?.let(::nameCase), number).joinToString(" · ")
    }

    /**
     * Titolo proposto per una pagina qualsiasi: la prima riga di lunghezza
     * ragionevole che contenga almeno tre lettere. Salta numeri di pagina e
     * intestazioni fatte di soli simboli.
     *
     * Se non c'è nulla di utilizzabile restituisce una stringa vuota: qui la
     * lingua dell'app non si conosce, quindi il nome di ripiego lo mette chi
     * chiama, con la risorsa `scan_default_name`.
     */
    private fun genericTitle(lines: List<String>): String =
        lines.firstOrNull { it.length in 4..48 && it.count { c -> c.isLetter() } >= 3 }
            ?.let(::nameCase)
            ?: ""

    /**
     * Maiuscole del nome proposto: la prima lettera è maiuscola, anche dopo
     * numeri o simboli ("1° Sollecito", "«Verbale»"). Una riga tutta in
     * maiuscolo, come le intestazioni, prosegue in minuscolo invece di restare
     * gridata; una con maiuscole e minuscole miste resta com'è, perché le
     * maiuscole lì sono volute (sigle, nomi).
     */
    private fun nameCase(text: String): String {
        val letters = text.filter { it.isLetter() }
        val shouting = letters.length >= 2 && letters.none { it.isLowerCase() }
        val base = if (shouting) text.lowercase(Locale.ROOT) else text
        val first = base.indexOfFirst { it.isLetter() }
        if (first < 0) return base
        return base.substring(0, first) + base[first].uppercase(Locale.ROOT) + base.substring(first + 1)
    }
}
