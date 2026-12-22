package it.example.docscan.ocr

import java.util.Calendar

/**
 * Legge codice fiscale e MRZ dai documenti italiani. I caratteri di controllo
 * scoprono quasi tutti gli errori dell'OCR (O/0, I/1, S/5, B/8).
 *
 * Un campo che non supera il controllo esce con confidenza bassa: può ancora
 * servire a proporre un nome.
 */
object ItalianDocumentParser {

    data class Field(val value: String, val checksumValid: Boolean)

    /**
     * I dati della MRZ, la zona a caratteri fissi in fondo ai documenti d'identità.
     * Le date sono nel formato AAMMGG.
     */
    data class Mrz(
        val documentNumber: Field,
        val birthDate: Field,
        val expiryDate: Field,
        val sex: String,
        val nationality: String,
        val surname: String,
        val givenNames: String,
        val allChecksumsValid: Boolean,
    )

    private val CF_REGEX = Regex("[A-Z]{6}\\d{2}[ABCDEHLMPRST]\\d{2}[A-Z]\\d{3}[A-Z]")

    /**
     * Se trova più codici sceglie quello con il controllo giusto, altrimenti il
     * primo, segnato come non verificato.
     */
    fun findCodiceFiscale(text: String): Field? {
        val flat = text.uppercase().replace(" ", "")
        val candidates = CF_REGEX.findAll(flat).map { it.value }.distinct().toList()
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { isCodiceFiscaleValid(it) }?.let { Field(it, true) }
            ?: Field(candidates.first(), false)
    }

    /** Tabella per le posizioni dispari (contate da 1) dell'algoritmo del codice fiscale. */
    private val ODD = mapOf(
        '0' to 1, '1' to 0, '2' to 5, '3' to 7, '4' to 9,
        '5' to 13, '6' to 15, '7' to 17, '8' to 19, '9' to 21,
        'A' to 1, 'B' to 0, 'C' to 5, 'D' to 7, 'E' to 9,
        'F' to 13, 'G' to 15, 'H' to 17, 'I' to 19, 'J' to 21,
        'K' to 2, 'L' to 4, 'M' to 18, 'N' to 20, 'O' to 11,
        'P' to 3, 'Q' to 6, 'R' to 8, 'S' to 12, 'T' to 14,
        'U' to 16, 'V' to 10, 'W' to 22, 'X' to 25, 'Y' to 24, 'Z' to 23,
    )

    /** Nelle posizioni pari le cifre valgono sé stesse e le lettere da A = 0 a Z = 25. */
    private fun evenValue(c: Char): Int = if (c.isDigit()) c - '0' else c - 'A'

    /**
     * Somma i primi quindici caratteri con due tabelle, secondo la posizione: il
     * resto della divisione per 26 dà la lettera finale. Un codice giusto è stato
     * letto bene, ma potrebbe non esistere.
     *
     * @param cf sedici caratteri maiuscoli
     */
    fun isCodiceFiscaleValid(cf: String): Boolean {
        if (cf.length != 16 || !CF_REGEX.matches(cf)) return false
        var sum = 0
        for (i in 0 until 15) {
            val c = cf[i]
            // i parte da 0, quindi le posizioni "dispari" dell'algoritmo sono
            // gli indici pari
            sum += if (i % 2 == 0) (ODD[c] ?: return false) else evenValue(c)
        }
        return cf[15] == 'A' + (sum % 26)
    }

    /**
     * L'OCR legge spesso il riempitivo `<` come `«`, `≤` o `‹`: qui tornano `<`.
     * Gli altri simboli si scartano.
     */
    private fun normalizeMrzLine(line: String): String =
        line.uppercase()
            .replace(" ", "")
            .map { c -> if (c == '«' || c == '≤' || c == '‹') '<' else c }
            .joinToString("")
            .filter { it.isLetterOrDigit() || it == '<' }

    /**
     * Cerca la MRZ: formato TD1 per la carta d'identità (3 righe da 30), TD3 per il
     * passaporto (2 righe da 44). Si tollerano due caratteri in più o in meno,
     * perché l'OCR sbaglia spesso la lunghezza.
     */
    fun findMrz(text: String): Mrz? {
        val lines = text.lines()
            .map { normalizeMrzLine(it) }
            .filter { it.length >= 28 && it.count { ch -> ch == '<' } >= 2 }

        for (i in 0..lines.size - 3) {
            val block = lines.subList(i, i + 3)
            if (block.all { it.length in 28..32 }) {
                return runCatching { parseTd1(block.map { it.padEnd(30, '<').take(30) }) }.getOrNull()
            }
        }
        for (i in 0..lines.size - 2) {
            val block = lines.subList(i, i + 2)
            if (block.all { it.length in 42..46 }) {
                return runCatching { parseTd3(block.map { it.padEnd(44, '<').take(44) }) }.getOrNull()
            }
        }
        return null
    }

    /**
     * Carta d'identità elettronica. I campi con il controllo sbagliato ci sono lo
     * stesso, segnati come non validi.
     */
    private fun parseTd1(l: List<String>): Mrz {
        // Prima riga: numero documento nelle posizioni 5-13, il suo controllo in 14.
        // Seconda: nascita 0-5, sesso 7, scadenza 8-13, nazionalità 15-17, con i
        // controlli in 6 e 14. Terza: cognome e nomi, separati da "<<".
        val docRaw = l[0].substring(5, 14)
        val birth = l[1].substring(0, 6)
        val expiry = l[1].substring(8, 14)
        val names = l[2].split("<<", limit = 2)

        val docOk = checkDigit(docRaw) == l[0][14]
        val birthOk = checkDigit(birth) == l[1][6]
        val expiryOk = checkDigit(expiry) == l[1][14]

        return Mrz(
            documentNumber = Field(docRaw.trimEnd('<'), docOk),
            birthDate = Field(birth, birthOk),
            expiryDate = Field(expiry, expiryOk),
            sex = l[1][7].toString(),
            nationality = l[1].substring(15, 18),
            surname = names.getOrElse(0) { "" }.replace('<', ' ').trim(),
            givenNames = names.getOrElse(1) { "" }.replace('<', ' ').trim(),
            allChecksumsValid = docOk && birthOk && expiryOk,
        )
    }

    /** Passaporto, con le stesse regole di [parseTd1]. */
    private fun parseTd3(l: List<String>): Mrz {
        // Prima riga: cognome e nomi dalla posizione 5, separati da "<<".
        // Seconda: numero 0-8, nazionalità 10-12, nascita 13-18, sesso 20,
        // scadenza 21-26, con i controlli in 9, 19 e 27.
        val names = l[0].substring(5).split("<<", limit = 2)
        val docRaw = l[1].substring(0, 9)
        val birth = l[1].substring(13, 19)
        val expiry = l[1].substring(21, 27)

        val docOk = checkDigit(docRaw) == l[1][9]
        val birthOk = checkDigit(birth) == l[1][19]
        val expiryOk = checkDigit(expiry) == l[1][27]

        return Mrz(
            documentNumber = Field(docRaw.trimEnd('<'), docOk),
            birthDate = Field(birth, birthOk),
            expiryDate = Field(expiry, expiryOk),
            sex = l[1][20].toString(),
            nationality = l[1].substring(10, 13),
            surname = names.getOrElse(0) { "" }.replace('<', ' ').trim(),
            givenNames = names.getOrElse(1) { "" }.replace('<', ' ').trim(),
            allChecksumsValid = docOk && birthOk && expiryOk,
        )
    }

    /**
     * Cifra di controllo ICAO 9303: ogni carattere si moltiplica per 7, 3, 1 e così
     * via, e il risultato è l'ultima cifra della somma. Per 740812 la somma è 122,
     * quindi la cifra è 2.
     */
    fun checkDigit(field: String): Char {
        val weights = intArrayOf(7, 3, 1)
        var sum = 0
        field.forEachIndexed { i, c ->
            val v = when {
                c.isDigit() -> c - '0'
                c in 'A'..'Z' -> c - 'A' + 10
                else -> 0
            }
            sum += v * weights[i % 3]
        }
        return '0' + (sum % 10)
    }

    enum class MrzDate { BIRTH, EXPIRY }

    /** Da AAMMGG a una data leggibile: "740812" diventa "12/08/1974". */
    fun formatMrzDate(
        yymmdd: String,
        kind: MrzDate,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    ): String {
        if (yymmdd.length != 6 || !yymmdd.all { it.isDigit() }) return yymmdd
        val year = mrzYear(yymmdd.substring(0, 2).toInt(), kind, currentYear)
        return "${yymmdd.substring(4, 6)}/${yymmdd.substring(2, 4)}/$year"
    }

    /**
     * Una nascita sta sempre nel passato, una scadenza entro cinquant'anni da oggi:
     * nel 2026 "30" dà 1930 per una nascita e 2030 per una scadenza.
     */
    fun mrzYear(yy: Int, kind: MrzDate, currentYear: Int): Int {
        val century = currentYear / 100 * 100
        val candidate = century + yy
        return when (kind) {
            MrzDate.BIRTH -> if (candidate > currentYear) candidate - 100 else candidate
            MrzDate.EXPIRY -> when {
                candidate > currentYear + 50 -> candidate - 100
                candidate < currentYear - 50 -> candidate + 100
                else -> candidate
            }
        }
    }
}
