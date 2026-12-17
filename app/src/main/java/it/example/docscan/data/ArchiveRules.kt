package it.example.docscan.data

/**
 * Le decisioni sull'archivio che non toccano il disco né le risorse: quale
 * titolo è libero, cosa risponde una ricerca, quale cartella prende una chiave.
 *
 * [DocumentRepository] legge e scrive i file cifrati; queste regole sono pura
 * logica su liste, senza Context né filesystem, così i test sulla JVM chiamano
 * le funzioni vere invece di una loro copia.
 */
object ArchiveRules {

    /** Il "(2)" finale aggiunto per distinguere due nomi uguali. */
    private val COPY_SUFFIX = Regex("""\s*\(\d+\)$""")

    /** Caratteri che un nome file non può contenere su Android, Windows o nei provider SAF. */
    private val FORBIDDEN_IN_NAME = Regex("""[/\\:*?"<>|\p{Cntrl}]""")

    /** Oltre questa lunghezza alcuni provider rifiutano il nome, e in elenco non si legge comunque. */
    const val MAX_TITLE_LENGTH = 120

    // ------------------------------------------------------------- Cartelle

    /** Cartelle create al primo avvio. */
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
     * Le predefinite da sole non bastano: i documenti delle cartelle create
     * dall'utente punterebbero a cartelle che non esistono, e sparirebbero
     * dalle mensole. Per ogni cartella a cui punta ancora qualche documento si
     * ricrea una cartella con lo stesso id e un nome provvisorio, che l'utente
     * può rinominare. I documenti tornano al loro posto.
     *
     * @param usedFolderIds le cartelle a cui puntano i documenti in archivio
     * @param recoveredName nome provvisorio della n-esima cartella ricreata, da 1
     */
    fun recoverFolders(usedFolderIds: Collection<String>, recoveredName: (Int) -> String): List<Folder> =
        withMissingFolders(defaultFolders(), usedFolderIds, recoveredName)

    /**
     * [folders] più una cartella per ogni id a cui punta un documento ma che
     * nell'elenco non c'è, in coda e con un nome provvisorio.
     *
     * Serve anche con un elenco leggibile: un documento salvato mentre la sua
     * cartella veniva eliminata, o un elenco ricostruito quando i documenti non
     * si leggevano, lasciano documenti senza mensola.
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
     * Confronto senza distinzione di maiuscole e con gli spazi tolti: "Fatture"
     * e "fatture " sono la stessa cartella per un utente, e permetterle
     * entrambe significa creare due posti indistinguibili dove cercare la
     * stessa cosa.
     *
     * @param exceptId cartella da ignorare, per la rinomina: altrimenti una
     *   cartella risulterebbe in conflitto con se stessa e correggere solo le
     *   maiuscole sarebbe impossibile.
     * @param displayName nome mostrato, tradotto per le predefinite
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
     * Titolo utilizzabile anche come nome file: i caratteri vietati diventano
     * "_", gli spazi ai bordi spariscono, la lunghezza si ferma a [maxLength].
     * È la sola regola per i nomi: salvataggio, rinomina, condivisione ed
     * esportazione passano tutti da qui.
     *
     * @return stringa vuota se non resta nulla: il ripiego localizzato lo
     *   sceglie chi ha le risorse in mano
     */
    fun cleanTitle(raw: String, maxLength: Int = MAX_TITLE_LENGTH): String =
        raw.replace(FORBIDDEN_IN_NAME, "_").trim().take(maxLength).trim()

    /**
     * Titoli già usati nella cartella, normalizzati per il confronto.
     *
     * @param exceptId documento da non considerare, per la rinomina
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
     * Due documenti con lo stesso nome nella stessa cartella non sono un
     * conflitto tecnico — sul disco ognuno è un UUID — ma per chi guarda
     * l'elenco sì: due righe identiche, e nessun modo di sapere quale aprire.
     * Quindi al secondo si aggiunge un numero, come fa qualunque gestore di
     * file: "Bolletta", "Bolletta (2)", "Bolletta (3)".
     *
     * @param base titolo desiderato, già ripulito e non vuoto
     * @param taken titoli occupati, da [takenTitles]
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

    /** Ricerca full-text sul testo OCR conservato, più titolo e campi dei metadati che li contengono. */
    fun search(records: List<DocumentRecord>, query: String): List<DocumentRecord> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return records
        return records.filter { r ->
            r.title.lowercase().contains(q) ||
                    r.searchText.lowercase().contains(q) ||
                    r.fields.any {
                        it.value.lowercase().contains(q) || it.label.lowercase().contains(q)
                    }
        }
    }
}
