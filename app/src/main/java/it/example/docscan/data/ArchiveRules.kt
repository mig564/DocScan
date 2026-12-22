package it.example.docscan.data

/**
 * Le regole dell'archivio che non toccano né il disco né le risorse: quale
 * titolo è libero, che cosa trova una ricerca, come si ricostruiscono le
 * cartelle.
 *
 * [DocumentRepository] legge e scrive i file cifrati. Qui c'è solo logica su
 * liste, senza Context né filesystem, così i test sulla JVM chiamano le
 * funzioni vere invece di una loro copia.
 */
object ArchiveRules {

    /** Il "(2)" finale aggiunto per distinguere due nomi uguali. */
    private val COPY_SUFFIX = Regex("""\s*\(\d+\)$""")

    /** Caratteri che un nome file non può contenere su Android, Windows o nei provider SAF. */
    private val FORBIDDEN_IN_NAME = Regex("""[/\\:*?"<>|\p{Cntrl}]""")

    /** Oltre questa lunghezza alcuni provider rifiutano il nome, che comunque in elenco non si leggerebbe per intero. */
    const val MAX_TITLE_LENGTH = 120

    /** Giorni in cui un documento eliminato resta nel cestino. */
    const val TRASH_DAYS = 30

    private const val DAY_MS = 24L * 60 * 60 * 1000

    private val WHITESPACE = Regex("""\s+""")

    // ------------------------------------------------------------- Cartelle

    /**
     * Cartelle create al primo avvio.
     *
     * @return sei cartelle con il nome vuoto: quello mostrato viene dalla chiave
     *   tradotta
     */
    fun defaultFolders(): List<Folder> = listOf(
        Folder("documenti", "", 0, FolderKey.DOCUMENTS),
        Folder("carte", "", 1, FolderKey.CARDS),
        Folder("ricevute", "", 2, FolderKey.RECEIPTS),
        Folder("fatture", "", 3, FolderKey.INVOICES),
        Folder("contratti", "", 4, FolderKey.CONTRACTS),
        Folder(DocumentRepository.FOLDER_UNSORTED, "", 5, FolderKey.UNSORTED),
    )

    /**
     * Elenco delle cartelle quando folders.enc non si legge più.
     *
     * Con le sole predefinite, i documenti delle cartelle create dall'utente
     * punterebbero a cartelle inesistenti e sparirebbero dalle mensole. Per
     * ogni cartella a cui punta ancora qualche documento si ricrea quindi una
     * cartella con lo stesso id e un nome provvisorio, che l'utente può
     * cambiare, e i documenti tornano al loro posto.
     *
     * @param usedFolderIds le cartelle a cui puntano i documenti in archivio
     * @param recoveredName nome provvisorio della n-esima cartella ricreata, da 1
     * @return le predefinite, seguite dalle cartelle ricreate
     */
    fun recoverFolders(usedFolderIds: Collection<String>, recoveredName: (Int) -> String): List<Folder> =
        withMissingFolders(defaultFolders(), usedFolderIds, recoveredName)

    /**
     * [folders] più una cartella per ogni id a cui punta un documento ma che
     * nell'elenco non c'è, in coda e con un nome provvisorio.
     *
     * Serve anche quando l'elenco si legge: un documento salvato mentre la sua
     * cartella veniva eliminata, o un elenco ricostruito mentre alcuni
     * documenti erano illeggibili, lasciano documenti senza mensola.
     *
     * Il numero del nome provvisorio salta quelli già usati, così due
     * recuperi in momenti diversi non producono due cartelle con lo stesso nome.
     *
     * @return [folders] stesso, se non manca nulla
     */
    fun withMissingFolders(
        folders: List<Folder>,
        usedFolderIds: Collection<String>,
        recoveredName: (Int) -> String,
    ): List<Folder> {
        val known = folders.map { it.id }.toSet()
        val missing = usedFolderIds.filter { it.isNotBlank() && it !in known }.distinct().sorted()
        if (missing.isEmpty()) return folders

        val takenNames = folders.map { it.name.trim().lowercase() }.toMutableSet()
        var n = 0
        val recovered = missing.mapIndexed { i, id ->
            var name: String
            do {
                name = recoveredName(++n)
            } while (name.trim().lowercase() in takenNames)
            takenNames += name.trim().lowercase()
            Folder(id, name, folders.size + i, null)
        }
        return folders + recovered
    }

    /**
     * Vero se un'altra cartella ha già questo nome. Il confronto ignora
     * maiuscole e spazi ai bordi, perché per l'utente "Fatture" e "fatture "
     * sono la stessa cartella, e averle entrambe vorrebbe dire due posti
     * indistinguibili in cui cercare.
     *
     * @param exceptId cartella da ignorare quando la si rinomina; senza, la
     *   cartella risulterebbe in conflitto con se stessa e non si potrebbero
     *   correggere solo le maiuscole
     * @param displayName nome mostrato, tradotto per le predefinite
     * @param name nome che l'utente vuole usare
     * @return vero se il nome è occupato
     */
    fun folderNameTaken(
        name: String,
        folders: List<Folder>,
        exceptId: String? = null,
        displayName: (Folder) -> String,
    ): Boolean {
        val target = name.trim()
        return folders.any {
            it.id != exceptId && displayName(it).trim().equals(target, ignoreCase = true)
        }
    }

    // ------------------------------------------------------------ Documenti

    /**
     * Titolo usabile anche come nome di file: i caratteri vietati diventano
     * "_", gli spazi ai bordi si tolgono e la lunghezza si ferma a [maxLength].
     * Salvataggio, rinomina, condivisione ed esportazione usano tutti questa
     * regola.
     *
     * @return stringa vuota se non resta nulla; il nome di ripiego tradotto lo
     *   sceglie il chiamante, che ha accesso alle risorse
     */
    fun cleanTitle(raw: String, maxLength: Int = MAX_TITLE_LENGTH): String =
        raw.replace(FORBIDDEN_IN_NAME, "_").trim().take(maxLength).trim()

    /**
     * Titoli già usati nella cartella, normalizzati per il confronto.
     *
     * @param exceptId documento da non considerare, per la rinomina
     * @return i titoli in minuscolo e senza spazi ai bordi
     */
    fun takenTitles(
        records: List<DocumentRecord>,
        folderId: String,
        exceptId: String? = null,
    ): Set<String> = records
        .filter { it.folderId == folderId && it.id != exceptId }
        .map { it.title.trim().lowercase() }
        .toSet()

    /**
     * Titolo libero, numerato se serve.
     *
     * Su disco ogni documento ha un UUID, quindi due nomi uguali nella stessa
     * cartella non creano problemi tecnici. In elenco però sarebbero due righe
     * identiche, senza modo di sapere quale aprire. Come in un gestore di file,
     * dal secondo in poi si aggiunge un numero: "Bolletta", "Bolletta (2)",
     * "Bolletta (3)".
     *
     * Il numero è il primo libero a partire da 2: se esistono "Bolletta" e
     * "Bolletta (3)", il nuovo documento si chiama "Bolletta (2)".
     *
     * @param base titolo desiderato, già ripulito e non vuoto
     * @param taken titoli occupati, da [takenTitles]
     * @return [base] se è libero, altrimenti la versione numerata
     */
    fun uniqueTitle(base: String, taken: Set<String>): String {
        if (base.lowercase() !in taken) return base

        // Se il nome finisce già per "(3)" si riparte dalla radice, così da
        // "Bolletta (3)" nasce "Bolletta (4)" e non "Bolletta (3) (2)".
        val root = base.replace(COPY_SUFFIX, "").trim().ifBlank { base }
        var n = 2
        while ("$root ($n)".lowercase() in taken) n++
        return "$root ($n)"
    }

    /**
     * Cerca [query] nel titolo e nel testo OCR dei documenti, senza distinguere
     * maiuscole e accenti. Le parole devono esserci tutte, in qualunque ordine e
     * anche divise fra titolo e testo: "luce bolletta" trova "Bolletta della
     * luce". Basta una parte della parola: "boll" trova "bolletta".
     *
     * @return i documenti trovati, nell'ordine di [records]; tutti, se [query] è
     *   vuota
     */
    fun search(records: List<DocumentRecord>, query: String): List<DocumentRecord> {
        val words = foldForSearch(query).split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return records
        return records.filter { r -> words.all { it in r.searchKey } }
    }

    // -------------------------------------------------------------- Cestino

    /**
     * Vero se un documento nel cestino da [deletedAtMs] ha superato i
     * [TRASH_DAYS] giorni e va cancellato per sempre.
     */
    fun trashExpired(deletedAtMs: Long, nowMs: Long): Boolean = nowMs - deletedAtMs >= TRASH_DAYS * DAY_MS

    /**
     * Giorni che restano prima della cancellazione, arrotondati per eccesso:
     * appena eliminato ne restano 30, nell'ultimo giorno ne resta 1.
     *
     * @return da 0 a [TRASH_DAYS], anche se l'orologio del telefono è cambiato
     */
    fun trashDaysLeft(deletedAtMs: Long, nowMs: Long): Int {
        val left = deletedAtMs + TRASH_DAYS * DAY_MS - nowMs
        return ((left + DAY_MS - 1).floorDiv(DAY_MS)).coerceIn(0L, TRASH_DAYS.toLong()).toInt()
    }
}
