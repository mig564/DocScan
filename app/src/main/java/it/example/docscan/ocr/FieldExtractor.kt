package it.example.docscan.ocr

import it.example.docscan.data.DocKind
import java.util.Locale

/**
 * Estrae campi etichettati dal testo riconosciuto, per proporre nome e tipo
 * di documento. I campi non si mostrano e non si salvano.
 *
 * Segue tre regole:
 *
 * 1. Partire dalle etichette. Su una fattura il valore sta sulla stessa riga
 *    della sua etichetta ("Totale € 2.480,00"), mentre cercando solo il
 *    formato si trovano molti falsi positivi.
 * 2. Estrarre solo da documenti. La pagina si classifica prima come identità,
 *    commerciale o generica, e da una generica non si estrae nulla.
 * 3. Controllare tutto ciò che si può controllare. Codice fiscale, MRZ, IBAN e
 *    partita IVA hanno cifre di controllo: un valore che le supera ha
 *    confidenza piena, uno che non le supera ha confidenza bassa.
 */
object FieldExtractor {

    /** Un campo con confidenza sotto questa soglia si scarta come rumore. */
    private const val CONFIDENCE_FLOOR = 0.5f

    data class Result(
        val fields: List<ExtractedField>,
        val kind: DocKind,
        val suggestedTitle: String,
        val searchableText: String = "",
    )

    fun searchableText(lines: List<String>): String =
        lines.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")

    /**
     * Importo in formato italiano: 2.480,00 oppure 2480,00.
     *
     * Le migliaia si separano solo con il punto. Accettando lo spazio, in
     * "Qta 3 150,00" la quantità si attaccherebbe all'importo. I confini ai
     * lati evitano di cominciare o finire in mezzo a un altro numero, e un
     * numero seguito da "%" si scarta perché è un'aliquota.
     */
    private val AMOUNT = Regex("""(?<![\d.,])(?:\d{1,3}(?:\.\d{3})+|\d+),\d{2}(?!\d)(?![ \u00A0]*%)""")

    /**
     * IBAN italiano. Fra i caratteri accetta spazi (anche doppi o non
     * separabili) e tabulazioni, ma non l'a capo, perché un IBAN non si cerca
     * a cavallo di due righe.
     */
    private val IBAN = Regex("""\bIT\d{2}(?:[\p{Zs}\t]*[A-Z0-9]){23}\b""", RegexOption.IGNORE_CASE)

    /**
     * Numero documento. Il lookahead richiede almeno una cifra, così le parole
     * comuni non passano. Non c'è lunghezza minima, perché "Fattura n. 7" è valido.
     */
    private val DOC_NUMBER = Regex("""\b(?=[A-Za-z0-9/\-]*\d)[A-Za-z0-9][A-Za-z0-9/\-]*\b""")

    private val DATE = Regex("""\b(\d{1,2})[./\-](\d{1,2})[./\-](\d{2,4})\b""")

    private val VAT_NUMBER = Regex("""\b\d{11}\b""")

    /**
     * Parole che indicano un documento commerciale. Ne servono almeno due
     * diverse, perché "totale" da solo compare anche in un compito di matematica.
     */
    private val COMMERCIAL_HINTS = listOf(
        "fattura", "ricevuta", "scontrino", "imponibile", "iva",
        "partita iva", "p.iva", "totale", "importo", "pagamento",
        "cliente", "fornitore", "quantità", "quantita", "qta", "prezzo", "subtotale",
        "€", "eur", "euro",
    ).map(::keyPattern)

    /**
     * Cerca [key] solo come parola intera: "iva" non si trova dentro "privacy". Il
     * confine si mette solo accanto a lettere e cifre, così "€" può stare attaccato
     * all'importo.
     */
    private fun keyPattern(key: String): Regex {
        val start = if (key.first().isLetterOrDigit()) """(?<![\p{L}\p{N}])""" else ""
        val end = if (key.last().isLetterOrDigit()) """(?![\p{L}\p{N}])""" else ""
        return Regex(start + Regex.escape(key) + end)
    }

    private class Label(
        val name: String,
        keys: List<String>,
        val kind: ValueKind,
    ) {
        val patterns: List<Regex> = keys.map(::keyPattern)
    }

    private enum class ValueKind { AMOUNT, DATE, DOC_NUMBER, VAT, IBAN_VALUE }

    /**
     * L'ordine conta in due modi.
     *
     * Fra le chiavi di una stessa etichetta, "totale documento" va prima di
     * "totale", altrimenti vincerebbe sempre la chiave più corta.
     *
     * Fra le etichette, "partita iva" va prima di "iva", che altrimenti la
     * catturerebbe.
     */
    private val LABELS = listOf(
        Label(
            FieldKey.TOTAL,
            listOf("totale documento", "totale da pagare", "importo totale", "totale complessivo", "totale"),
            ValueKind.AMOUNT,
        ),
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

    /**
     * Cerca prima un documento d'identità, che si verifica da solo, poi un
     * documento commerciale. Da una pagina generica non estrae campi: uno inventato
     * è peggio di nessuno.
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

        // Pochi campi e nessuna partita IVA: è uno scontrino, non una fattura.
        val kind = if (fields.none { it.label == FieldKey.VAT_NUMBER } && fields.size <= 3)
            DocKind.RECEIPT else DocKind.FORM

        return Result(
            fields = fields,
            kind = kind,
            suggestedTitle = commercialTitle(clean, fields),
            searchableText = text,
        )
    }

    /**
     * Campi di un documento d'identità, o null se la pagina non ne contiene. La
     * confidenza è piena solo con il checksum giusto.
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

    /**
     * Vero se compaiono almeno due parole diverse di [COMMERCIAL_HINTS], così una
     * lista della spesa non passa per scontrino.
     */
    private fun looksCommercial(lines: List<String>): Boolean {
        val lower = lines.joinToString(" ").lowercase()
        val hits = COMMERCIAL_HINTS.count { it.containsMatchIn(lower) }
        return hits >= 2
    }

    /**
     * Campi di una fattura o ricevuta, al massimo uno per etichetta. Il valore sta
     * dopo l'etichetta o, nei layout a due colonne, nella riga sotto.
     */
    private fun commercialFields(lines: List<String>, joined: String): List<ExtractedField> {
        val found = mutableListOf<ExtractedField>()
        val usedLabels = mutableSetOf<String>()

        lines.forEachIndexed { index, line ->
            val lower = line.lowercase()
            var consumed = false

            for (label in LABELS) {
                if (label.name in usedLabels) continue
                val match = label.patterns.firstNotNullOfOrNull { it.find(lower) } ?: continue

                val after = line.substring((match.range.last + 1).coerceAtMost(line.length))
                // Il valore sta dopo l'etichetta sulla stessa riga, oppure nella
                // riga sotto nei layout a due colonne. La riga sotto si guarda
                // solo se questa non ha già dato un valore a un'altra etichetta.
                // Altrimenti, su
                //
                //     Partita IVA 12345678903
                //     Totale        2.480,00
                //
                // l'imposta prenderebbe il totale. Il numero documento si cerca
                // solo sulla sua riga, perché non ha cifra di controllo e nella
                // riga sotto troverebbe facilmente la partita IVA.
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

        // Documento commerciale senza una riga "Totale" riconosciuta ma con
        // importi in pagina. L'importo più alto è quasi sempre il totale, ma
        // non sempre, quindi la confidenza è bassa.
        if (FieldKey.TOTAL !in usedLabels) {
            val amounts = AMOUNT.findAll(joined).map { it.value }.toList()
            amounts.maxByOrNull { parseAmount(it) }?.let {
                found += ExtractedField(FieldKey.TOTAL, "€ $it", 0.55f)
            }
        }
        // Un IBAN che supera il mod-97 vale anche senza etichetta.
        if (FieldKey.IBAN !in usedLabels) {
            IBAN.find(joined)?.value?.filterNot(Char::isWhitespace)?.let { iban ->
                if (isIbanValid(iban)) found += ExtractedField(FieldKey.IBAN, formatIban(iban), 1f)
            }
        }
        return found
    }

    private data class Value(val text: String, val confidence: Float)

    /** Posizione della prima etichetta nota, o la lunghezza di [fragment] se non ce n'è. */
    private fun nextLabelAt(fragment: String): Int {
        val lower = fragment.lowercase()
        val first = LABELS.flatMap { it.patterns }.mapNotNull { it.find(lower)?.range?.first }.minOrNull()
        return (first ?: fragment.length).coerceAtMost(fragment.length)
    }

    /**
     * Estrae il valore dal pezzo di riga che segue l'etichetta.
     *
     * Un importo si cerca fino all'etichetta successiva: su "Imponibile 2.032,79
     * IVA 447,21" l'imponibile è 2.032,79. Fra più importi vale l'ultimo ("Totale 3
     * pezzi 12,00 € 36,00").
     *
     * La confidenza dipende da quanto il valore si può controllare: 1 se la cifra
     * di controllo torna, circa 0,5 se non torna, 0,8 dove non esiste.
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
            // Si toglie solo la punteggiatura: l'etichetta ("fattura nr") è già
            // stata tolta, e le lettere possono far parte del numero ("NC2024").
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

    /**
     * Cifra di controllo della partita IVA (variante di Luhn): le cifre in
     * posizione pari si raddoppiano e, se superano 9, si toglie 9. L'ultima è
     * quanto manca alla decina successiva.
     */
    fun isPartitaIvaValid(piva: String): Boolean {
        if (piva.length != 11 || !piva.all { it.isDigit() }) return false
        var sum = 0
        for (i in 0 until 10) {
            val d = piva[i] - '0'
            // i parte da 0, quindi le posizioni pari sono gli indici dispari.
            sum += if (i % 2 == 0) d else (d * 2).let { if (it > 9) it - 9 else it }
        }
        return piva[10] - '0' == (10 - sum % 10) % 10
    }

    /**
     * Verifica mod-97: ogni lettera diventa un numero (A = 10, Z = 35) e il resto
     * deve essere 1. Il numero ha troppe cifre per un Long, quindi il resto si
     * calcola una cifra alla volta.
     *
     * @param iban senza spazi
     */
    fun isIbanValid(iban: String): Boolean {
        if (iban.length !in 15..34) return false
        // Codice del Paese e cifre di controllo vanno in fondo.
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

    /** "2.480,00" diventa 2480.0; zero se [s] non è un importo. */
    private fun parseAmount(s: String): Double =
        s.replace(".", "").replace(" ", "").replace("\u00A0", "")
            .replace(",", ".").toDoubleOrNull() ?: 0.0

    private fun formatIban(iban: String): String = iban.uppercase().chunked(4).joinToString(" ")

    /**
     * Porta una data nella forma gg/mm/aaaa: "5/3/24" diventa "05/03/2024". Null se
     * è impossibile, cosa frequente con gli errori dell'OCR.
     */
    private fun normalizeDate(m: MatchResult): String? {
        val d = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val yRaw = m.groupValues[3]
        val y = (if (yRaw.length == 2) "20$yRaw" else yRaw).toIntOrNull() ?: return null
        if (d !in 1..31 || mo !in 1..12 || y !in 1900..2100) return null
        return "%02d/%02d/%04d".format(d, mo, y)
    }

    /** Per esempio "M. Rossi"; vuoto se manca la MRZ o il cognome. */
    private fun identityTitle(mrz: ItalianDocumentParser.Mrz?): String {
        if (mrz != null && mrz.surname.isNotBlank()) {
            val surname = mrz.surname.lowercase().replaceFirstChar { it.uppercase() }
            val initial = mrz.givenNames.firstOrNull()?.let { "$it. " } ?: ""
            return "$initial$surname"
        }
        return ""
    }

    /**
     * Emittente e numero, per esempio "Enel energia · 2024/118". L'emittente si
     * cerca nelle prime tre righe.
     */
    private fun commercialTitle(lines: List<String>, fields: List<ExtractedField>): String {
        val number = fields.firstOrNull { it.label == FieldKey.DOCUMENT_NUMBER }?.value
        val issuer = lines.take(3).firstOrNull { it.length in 4..40 && it.any { c -> c.isLetter() } }
        return listOfNotNull(issuer?.let(::nameCase), number).joinToString(" · ")
    }

    /**
     * La prima riga di lunghezza ragionevole con almeno tre lettere, così si
     * saltano numeri di pagina e simboli.
     */
    private fun genericTitle(lines: List<String>): String =
        lines.firstOrNull { it.length in 4..48 && it.count { c -> c.isLetter() } >= 3 }
            ?.let(::nameCase)
            ?: ""

    /**
     * "FATTURA ENEL" diventa "Fattura enel", mentre "Enel SpA" resta com'è: dove le
     * maiuscole sono miste, sono volute (sigle, nomi).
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
