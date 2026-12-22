package it.example.docscan.ocr

import java.util.Calendar

/**
 * Estrazione dai documenti d'identità italiani.
 *
 * Ogni valore letto dall'OCR passa da una verifica matematica. Codice fiscale
 * e MRZ hanno caratteri di controllo che eliminano quasi tutti gli errori
 * dovuti a caratteri simili (O/0, I/1, S/5, B/8).
 *
 * Un campo che non supera il checksum non si scarta: esce con confidenza
 * bassa e può ancora servire a proporre un nome.
 *
 * Gli algoritmi sono provati contro valori di riferimento pubblicati: il
 * codice fiscale RSSMRA85T10A562S e le cifre di controllo ICAO 9303.
 */
object ItalianDocumentParser {

    /**
     * Un valore letto dal documento.
     *
     * @property value il testo letto
     * @property checksumValid vero se la sua cifra di controllo torna
     */
    data class Field(val value: String, val checksumValid: Boolean)

    /**
     * I dati della MRZ, la zona a caratteri fissi in fondo ai documenti
     * d'identità.
     *
     * @property birthDate data di nascita com'è scritta, AAMMGG
     * @property expiryDate data di scadenza com'è scritta, AAMMGG
     * @property sex M, F oppure `<` se non è indicato
     * @property nationality codice del Paese di tre lettere, per esempio ITA
     * @property allChecksumsValid vero se tornano le cifre di controllo di
     *   numero, nascita e scadenza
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

    // ------------------------------------------------------ Codice fiscale

    private val CF_REGEX = Regex("[A-Z]{6}\\d{2}[ABCDEHLMPRST]\\d{2}[A-Z]\\d{3}[A-Z]")

    /**
     * Cerca un codice fiscale nel testo.
     *
     * Se ne trova più di uno sceglie quello con il carattere di controllo
     * giusto: su una tessera sanitaria il codice compare più volte, e può
     * darsi che solo una copia sia letta bene. Se nessuno è giusto restituisce
     * il primo, segnato come non verificato.
     *
     * @param text testo della pagina; spazi e minuscole non contano
     * @return il codice trovato, o null se il testo non ne contiene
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

    /**
     * Valore di un carattere nelle posizioni pari: le cifre valgono sé stesse, le
     * lettere la posizione nell'alfabeto da A = 0 a Z = 25.
     */
    private fun evenValue(c: Char): Int = if (c.isDigit()) c - '0' else c - 'A'

    /**
     * Controlla formato e carattere finale di controllo.
     *
     * Somma i quindici caratteri con due tabelle diverse a seconda della
     * posizione, e il resto della divisione per 26 dà la lettera attesa. Un
     * codice inventato passa per caso una volta su ventisei, quindi la verifica
     * non dice che il codice esiste: dice solo che non è stato letto male.
     *
     * @param cf sedici caratteri maiuscoli, senza spazi
     * @return vero se formato e ultimo carattere sono giusti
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

    // ------------------------------------------------------------------- MRZ

    /**
     * Ripulisce una riga MRZ.
     *
     * L'OCR legge spesso il riempitivo `<` come `«`, `≤` o `‹`, e tutti vanno
     * riportati a `<` prima di contare le posizioni. Ogni altro carattere che
     * non sia lettera, cifra o riempitivo si scarta.
     *
     * @return la riga in maiuscolo, con sole lettere, cifre e `<`
     */
    private fun normalizeMrzLine(line: String): String =
        line.uppercase()
            .replace(" ", "")
            .map { c -> if (c == '«' || c == '≤' || c == '‹') '<' else c }
            .joinToString("")
            .filter { it.isLetterOrDigit() || it == '<' }

    /**
     * Cerca la MRZ nel testo della pagina.
     *
     * La carta d'identità elettronica usa il formato TD1 (3 righe da 30
     * caratteri), il passaporto il TD3 (2 righe da 44). Prima si tengono solo le
     * righe lunghe almeno 28 caratteri con almeno due `<`, poi si cercano tre
     * righe di seguito per il TD1 e, se non ci sono, due per il TD3.
     *
     * L'OCR sbaglia spesso la lunghezza, quindi si tollerano due caratteri in più
     * o in meno: la riga si taglia o si completa con `<` prima di leggerla.
     *
     * @return i dati letti, o null se nel testo non c'è una MRZ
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
     * Legge una MRZ in formato TD1, tre righe da trenta caratteri: la carta
     * d'identità elettronica.
     *
     * I campi si leggono per posizione. Numero documento, data di nascita e
     * scadenza hanno ciascuno la propria cifra di controllo, verificata a
     * parte, così si sa quale campo è stato letto male.
     *
     * @param l le tre righe, ognuna di 30 caratteri esatti
     * @return i dati della carta; i campi con il controllo sbagliato ci sono lo
     *   stesso, segnati come non validi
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

    /**
     * Legge una MRZ in formato TD3, due righe da quarantaquattro caratteri: il
     * passaporto. Stesse verifiche del TD1, posizioni diverse.
     *
     * @param l le due righe, ognuna di 44 caratteri esatti
     * @return i dati del passaporto, con le stesse regole di [parseTd1]
     */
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
     * Calcola la cifra di controllo ICAO 9303 di un campo della MRZ.
     *
     * Le cifre valgono sé stesse, le lettere da A = 10 a Z = 35, il riempitivo
     * `<` zero. Ogni valore si moltiplica per un peso (7, 3, 1, poi di nuovo 7) e
     * i prodotti si sommano: il risultato è l'ultima cifra della somma. Per la
     * data 740812 la somma è 122, quindi la cifra è 2.
     *
     * @return la cifra attesa, da '0' a '9'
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

    /** Tipo di data, che decide in quale secolo cade l'anno a due cifre. */
    enum class MrzDate { BIRTH, EXPIRY }

    /**
     * Da YYMMDD della MRZ a data leggibile.
     *
     * Il secolo non si ricava da un limite fisso. Una nascita sta sempre nel
     * passato, quindi "30" è il 1930. Una scadenza sta vicino a oggi, di solito
     * nel futuro, quindi "31" è il 2031.
     *
     * @param currentYear iniettabile per i test
     * @param yymmdd le sei cifre della MRZ, per esempio "740812"
     * @return la data come "12/08/1974", o [yymmdd] com'è se non sono sei cifre
     */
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
     * Ricava l'anno completo dalle due cifre [yy].
     *
     * Prova prima il secolo corrente. Per una nascita, un anno nel futuro scende
     * di un secolo. Per una scadenza, un anno lontano più di cinquant'anni da
     * oggi si sposta di un secolo verso oggi. Nel 2026, "30" dà 1930 per una
     * nascita e 2030 per una scadenza.
     *
     * @param yy le ultime due cifre dell'anno, da 0 a 99
     * @return l'anno di quattro cifre
     */
    fun mrzYear(yy: Int, kind: MrzDate, currentYear: Int): Int {
        val century = currentYear / 100 * 100
        val candidate = century + yy
        return when (kind) {
            // Mai nel futuro.
            MrzDate.BIRTH -> if (candidate > currentYear) candidate - 100 else candidate
            // Entro cinquant'anni da oggi, in avanti o all'indietro, così vanno
            // bene sia i documenti validi sia quelli scaduti da tempo.
            MrzDate.EXPIRY -> when {
                candidate > currentYear + 50 -> candidate - 100
                candidate < currentYear - 50 -> candidate + 100
                else -> candidate
            }
        }
    }
}
