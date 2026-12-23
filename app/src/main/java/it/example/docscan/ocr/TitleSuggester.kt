package it.example.docscan.ocr

import java.util.Locale

/**
 * Propone il nome di un documento dal testo letto:
 *
 * - documento d'identità: iniziale e cognome, per esempio "M. Rossi"
 * - fattura o ricevuta: emittente e numero, per esempio "Enel energia · 2024/118"
 * - altro: la prima riga che sembra un titolo
 */
object TitleSuggester {

    /** Il nome proposto per un testo con queste [lines]; vuoto se nessuna riga è adatta. */
    fun suggest(lines: List<String>): String {
        val clean = lines.map { it.trim() }.filter { it.isNotBlank() }
        return identityTitle(clean)
            ?: if (looksCommercial(clean)) commercialTitle(clean) else genericTitle(clean)
    }

    /**
     * Cognome e iniziale presi dalla MRZ, la zona a caratteri fissi in fondo ai
     * documenti d'identità. Null se la pagina non ne ha una.
     *
     * La carta d'identità ha 3 righe da 30 caratteri, con i nomi nella terza; il
     * passaporto ne ha 2 da 44, con i nomi nella prima dopo cinque caratteri. Si
     * tollerano due caratteri in più o in meno, perché l'OCR sbaglia spesso la
     * lunghezza.
     */
    private fun identityTitle(lines: List<String>): String? {
        val mrz = lines.map(::mrzLine).filter { line -> line.length >= 28 && line.count { it == '<' } >= 2 }
        val names = mrz.windowed(3).firstOrNull { block -> block.all { it.length in 28..32 } }?.get(2)
            ?: mrz.windowed(2).firstOrNull { block -> block.all { it.length in 42..46 } }?.first()?.drop(5)
            ?: return null

        val parts = names.split("<<", limit = 2).map { it.replace('<', ' ').trim() }
        val surname = parts[0].lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) }
        if (surname.isEmpty()) return null
        val initial = parts.getOrNull(1)?.firstOrNull()?.let { "$it. " }.orEmpty()
        return initial + surname
    }

    /**
     * L'OCR legge spesso il riempitivo `<` come `«`, `≤` o `‹`: qui tornano `<`.
     * Gli altri simboli si scartano.
     */
    private fun mrzLine(line: String): String =
        line.uppercase(Locale.ROOT)
            .map { c -> if (c == '«' || c == '≤' || c == '‹') '<' else c }
            .filter { it.isLetterOrDigit() || it == '<' }
            .joinToString("")

    private val COMMERCIAL_HINTS = listOf(
        "fattura", "ricevuta", "scontrino", "imponibile", "iva",
        "partita iva", "p.iva", "totale", "importo", "pagamento",
        "cliente", "fornitore", "quantità", "quantita", "qta", "prezzo", "subtotale",
        "€", "eur", "euro",
    ).map(::keyPattern)

    /**
     * Ciò che precede il numero di una fattura o di una ricevuta: "Fattura n.",
     * "Ricevuta nr", "Numero documento". Lo spazio può mancare, perché l'OCR a volte
     * legge "Fatturan.".
     */
    private val NUMBER_LABEL = Regex(
        """(?<![\p{L}\p{N}])(?:(?:fattura|documento|ricevuta)\s*(?:numero|num|nr|n)|numero documento|n\.\s*fattura)(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Il numero deve contenere almeno una cifra, così le parole comuni non passano.
     * Non c'è lunghezza minima, perché "Fattura n. 7" è valido.
     */
    private val NUMBER = Regex("""\b(?=[A-Za-z0-9/\-]*\d)[A-Za-z0-9][A-Za-z0-9/\-]*\b""")

    /**
     * Cerca [key] solo come parola intera: "iva" non si trova dentro "privacy". Il
     * confine si mette solo accanto a lettere e cifre, così "€" può stare attaccato
     * all'importo.
     */
    private fun keyPattern(key: String): Regex {
        val start = if (key.first().isLetterOrDigit()) """(?<![\p{L}\p{N}])""" else ""
        val end = if (key.last().isLetterOrDigit()) """(?![\p{L}\p{N}])""" else ""
        return Regex(start + Regex.escape(key) + end, RegexOption.IGNORE_CASE)
    }

    /**
     * Vero se compaiono almeno due parole diverse di [COMMERCIAL_HINTS]: "totale"
     * da solo si trova anche in un compito di matematica.
     */
    private fun looksCommercial(lines: List<String>): Boolean {
        val text = lines.joinToString(" ")
        return COMMERCIAL_HINTS.count { it.containsMatchIn(text) } >= 2
    }

    /** L'emittente si cerca nelle prime tre righe. */
    private fun commercialTitle(lines: List<String>): String {
        val issuer = lines.take(3).firstOrNull { it.length in 4..40 && it.any(Char::isLetter) }
        return listOfNotNull(issuer?.let(::nameCase), lines.firstNotNullOfOrNull(::documentNumber))
            .joinToString(" · ")
    }

    /**
     * Il numero scritto in [line] dopo la sua etichetta, o null. Si guarda una riga
     * alla volta: in quella sotto si troverebbe facilmente la partita IVA.
     */
    private fun documentNumber(line: String): String? {
        val label = NUMBER_LABEL.find(line) ?: return null
        return NUMBER.find(line.substring(label.range.last + 1))?.value
    }

    /**
     * La prima riga di lunghezza ragionevole con almeno tre lettere, così si
     * saltano numeri di pagina e simboli.
     */
    private fun genericTitle(lines: List<String>): String =
        lines.firstOrNull { it.length in 4..48 && it.count(Char::isLetter) >= 3 }
            ?.let(::nameCase)
            .orEmpty()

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
