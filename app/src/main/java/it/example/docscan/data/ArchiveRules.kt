package it.example.docscan.data

/** Regole dell'archivio che non toccano disco né risorse, così si provano con i test sulla JVM. */
object ArchiveRules {

    /** Il "(2)" finale aggiunto per distinguere due nomi uguali. */
    private val COPY_SUFFIX = Regex("""\s*\(\d+\)$""")

    /** Caratteri che un nome file non può contenere su Android, Windows o nei provider SAF. */
    private val FORBIDDEN_IN_NAME = Regex("""[/\\:*?"<>|\p{Cntrl}]""")

    /** Oltre questa lunghezza alcuni provider rifiutano il nome. */
    const val MAX_TITLE_LENGTH = 120

    const val TRASH_DAYS = 30

    private const val DAY_MS = 24L * 60 * 60 * 1000

    private val WHITESPACE = Regex("""\s+""")

    /** Cartelle create al primo avvio. Il nome mostrato viene dalla chiave tradotta. */
    fun defaultFolders(): List<Folder> = listOf(
        Folder(FolderId.DOCUMENTS, "", 0, FolderKey.DOCUMENTS),
        Folder(FolderId.CARDS, "", 1, FolderKey.CARDS),
        Folder(FolderId.RECEIPTS, "", 2, FolderKey.RECEIPTS),
        Folder(FolderId.INVOICES, "", 3, FolderKey.INVOICES),
        Folder(FolderId.CONTRACTS, "", 4, FolderKey.CONTRACTS),
        Folder(DocumentRepository.FOLDER_UNSORTED, "", 5, FolderKey.UNSORTED),
    )

    /**
     * Elenco delle cartelle quando folders.enc non si legge più: le predefinite,
     * più una per ogni cartella a cui punta ancora un documento, con lo stesso id e
     * un nome provvisorio.
     */
    fun recoverFolders(usedFolderIds: Collection<String>, recoveredName: (Int) -> String): List<Folder> =
        withMissingFolders(defaultFolders(), usedFolderIds, recoveredName)

    /**
     * [folders] più una cartella, con un nome provvisorio, per ogni id usato da un
     * documento ma assente dall'elenco. Senza, quei documenti non starebbero in
     * nessuna cartella.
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
     * Vero se un'altra cartella ha già questo nome, senza contare maiuscole e spazi
     * ai bordi.
     *
     * @param exceptId la cartella che si sta rinominando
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

    /**
     * Titolo usabile come nome di file: i caratteri vietati diventano "_" e la
     * lunghezza si ferma a [maxLength]. Vuoto se non resta nulla.
     */
    fun cleanTitle(raw: String, maxLength: Int = MAX_TITLE_LENGTH): String =
        raw.replace(FORBIDDEN_IN_NAME, "_").trim().take(maxLength).trim()

    /** Titoli già usati nella cartella, in minuscolo e senza spazi ai bordi. */
    fun takenTitles(
        records: List<DocumentRecord>,
        folderId: String,
        exceptId: String? = null,
    ): Set<String> = records
        .filter { it.folderId == folderId && it.id != exceptId }
        .map { it.title.trim().lowercase() }
        .toSet()

    /**
     * [base] se è libero, altrimenti con il primo numero libero: "Bolletta",
     * "Bolletta (2)", "Bolletta (3)".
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
     * Documenti che contengono tutte le parole di [query], nel titolo o nel testo,
     * in qualunque ordine. Basta una parte della parola: "boll" trova "bolletta".
     */
    fun search(records: List<DocumentRecord>, query: String): List<DocumentRecord> {
        val words = foldForSearch(query).split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return records
        return records.filter { r -> words.all { it in r.searchKey } }
    }

    fun trashExpired(deletedAtMs: Long, nowMs: Long): Boolean = nowMs - deletedAtMs >= TRASH_DAYS * DAY_MS

    /**
     * Giorni che restano prima della cancellazione, per eccesso: appena eliminato
     * ne restano 30.
     */
    fun trashDaysLeft(deletedAtMs: Long, nowMs: Long): Int {
        val left = deletedAtMs + TRASH_DAYS * DAY_MS - nowMs
        return ((left + DAY_MS - 1).floorDiv(DAY_MS)).coerceIn(0L, TRASH_DAYS.toLong()).toInt()
    }
}
