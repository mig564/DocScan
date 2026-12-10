package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import it.example.docscan.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Unico punto di accesso all'archivio: tutto ciò che tocca il disco passa da
 * qui.
 *
 * Layout in filesDir/archivio, tutto cifrato AES-GCM:
 *   folders.enc     elenco delle cartelle
 *   {id}.meta.enc   metadati del documento
 *   {id}.p0.enc     JPEG pagina 1
 *   {id}.pdf.enc    PDF prodotto dallo scanner
 */
class DocumentRepository(
    private val context: Context,
    /**
     * Context nella lingua scelta nell'app, per i testi che il repository
     * costruisce da sé: nomi delle cartelle predefinite e nome di ripiego dei
     * documenti. Il Context dell'applicazione parla la lingua del telefono, che
     * non è per forza quella dell'app.
     */
    private val localized: () -> Context = { context },
) {

    private val store = SecureStore(context)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val META_SUFFIX = ".meta.enc"
        private const val FOLDERS_FILE = "folders.enc"
        const val FOLDER_UNSORTED = "da-ordinare"
        private const val SHARE_DIR = "condivisi"

        /** Larghezza delle pagine mostrate a schermo: più o meno quella di un telefono. */
        const val PAGE_DISPLAY_WIDTH = 1200
    }

    // ------------------------------------------------------------- Cartelle

    /**
     * Elenco delle cartelle, in ordine. Al primo avvio crea quelle predefinite.
     *
     * Se il file è illeggibile ricade sulle predefinite invece di propagare
     * l'errore: senza cartelle l'app non saprebbe dove salvare nulla.
     */
    suspend fun folders(): List<Folder> = withContext(Dispatchers.IO) {
        if (!store.exists(FOLDERS_FILE)) {
            val defaults = ArchiveRules.defaultFolders()
            saveFolders(defaults)
            return@withContext defaults
        }
        val stored = runCatching {
            json.decodeFromString<List<Folder>>(String(store.read(FOLDERS_FILE)))
        }.getOrElse { ArchiveRules.defaultFolders() }

        // Il confronto è con il nome italiano, non con quello nella lingua
        // corrente: gli archivi nati prima della traduzione avevano i nomi
        // scritti in italiano, qualunque fosse la lingua del telefono.
        val italian = context.withLanguage(AppLanguage.ITALIAN)
        val migrated = ArchiveRules.migrateFolders(stored) { italian.getString(nameRes(it)) }
        if (migrated != stored) saveFolders(migrated)
        migrated.sortedBy { it.order }
    }

    /** Salva l'elenco rinumerando le posizioni. */
    suspend fun saveFolders(folders: List<Folder>) = withContext(Dispatchers.IO) {
        val normalized = folders.mapIndexed { i, f -> f.copy(order = i) }
        store.write(FOLDERS_FILE, json.encodeToString(normalized).toByteArray())
    }

    /**
     * Confronto senza distinzione di maiuscole e con gli spazi tolti: "Fatture"
     * e "fatture " sono la stessa cartella per un utente, e permetterle entrambe
     * significa creare due posti indistinguibili dove cercare la stessa cosa.
     */
    suspend fun folderNameTaken(name: String, exceptId: String? = null): Boolean =
        ArchiveRules.folderNameTaken(name, folders(), exceptId, ::displayName)

    /** Nome da mostrare: tradotto se predefinita, testuale se creata dall'utente. */
    fun displayName(folder: Folder): String =
        folder.nameKey?.let { localized().getString(nameRes(it)) } ?: folder.name

    /** Null se il nome è vuoto o già in uso. */
    suspend fun addFolder(name: String): List<Folder>? {
        val clean = name.trim()
        if (clean.isBlank() || folderNameTaken(clean)) return null
        val current = folders()
        val next = current + Folder(UUID.randomUUID().toString(), clean, current.size)
        saveFolders(next)
        return next
    }

    /**
     * Elimina la cartella e sposta i suoi documenti in "Da ordinare".
     * Cancellare in silenzio le scansioni contenute sarebbe la scelta peggiore:
     * l'utente sta riordinando, non buttando via.
     *
     * @return le cartelle rimaste, o null se la cartella non si può eliminare
     */
    suspend fun deleteFolder(folderId: String): List<Folder>? {
        // "Da ordinare" è dove finiscono i documenti delle cartelle eliminate:
        // senza, non ci sarebbe un posto dove metterli.
        if (folderId == FOLDER_UNSORTED) return null

        // Stessa invariante di [moveRecord]: in "Da ordinare" non possono
        // finire due documenti con lo stesso nome. I titoli occupati si tengono
        // in memoria e si aggiornano a ogni spostamento, invece di rileggere
        // l'archivio per ogni documento.
        val all = records()
        val taken = ArchiveRules.takenTitles(all, FOLDER_UNSORTED).toMutableSet()
        all.filter { it.folderId == folderId }.forEach { record ->
            val title = ArchiveRules.uniqueTitle(fileTitle(record.title), taken)
            taken += title.lowercase()
            updateRecord(record.copy(folderId = FOLDER_UNSORTED, title = title))
        }
        val next = folders().filterNot { it.id == folderId }
        saveFolders(next)
        return next
    }

    /** Nome di risorsa per una chiave di cartella predefinita. */
    private fun nameRes(key: String): Int = when (key) {
        "folder_documents" -> R.string.folder_documents
        "folder_cards" -> R.string.folder_cards
        "folder_receipts" -> R.string.folder_receipts
        "folder_invoices" -> R.string.folder_invoices
        "folder_contracts" -> R.string.folder_contracts
        else -> R.string.unsorted
    }

    /**
     * Rinomina conservando la posizione: l'ordine non deve cambiare da solo.
     *
     * @return null se il nome è vuoto o già usato da un'altra cartella
     */
    suspend fun renameFolder(folderId: String, newName: String): List<Folder>? {
        val clean = newName.trim()
        if (clean.isBlank() || folderNameTaken(clean, exceptId = folderId)) return null
        // Rinominare azzera la chiave: da qui in poi il nome è dell'utente e
        // non va più tradotto.
        val next = folders().map {
            if (it.id == folderId) it.copy(name = clean, nameKey = null) else it
        }
        saveFolders(next)
        return next
    }

    /** Sposta una cartella di una posizione. Se è già in cima o in fondo, non cambia nulla. */
    suspend fun moveFolder(folderId: String, delta: Int): List<Folder> {
        val current = folders().toMutableList()
        val i = current.indexOfFirst { it.id == folderId }
        val target = i + delta
        if (i < 0 || target !in current.indices) return current
        current.add(target, current.removeAt(i))
        saveFolders(current)
        return current
    }

    // ------------------------------------------------------------ Documenti

    /**
     * Documenti leggibili e file che non si riesce a decifrare o interpretare.
     *
     * Scartare i falliti in silenzio fa apparire l'archivio vuoto senza dire
     * perché: "non c'è" e "non riesco a leggerlo" sono due cose diverse.
     */
    data class ArchiveContents(
        val records: List<DocumentRecord>,
        val unreadable: List<String>,
    )

    /** Legge tutto l'archivio, separando i documenti leggibili dai file rotti. */
    suspend fun loadArchive(): ArchiveContents = withContext(Dispatchers.IO) {
        val readable = mutableListOf<DocumentRecord>()
        val broken = mutableListOf<String>()

        store.list()
            .filter { it.endsWith(META_SUFFIX) }
            .forEach { name ->
                val record = runCatching {
                    json.decodeFromString<DocumentRecord>(String(store.read(name)))
                }.getOrNull()
                if (record != null) readable += record else broken += name
            }

        ArchiveContents(
            records = readable.sortedByDescending { it.createdAtEpochMs },
            unreadable = broken,
        )
    }

    /** Solo i documenti leggibili. */
    suspend fun records(): List<DocumentRecord> = loadArchive().records

    /**
     * Rimuove i file illeggibili e i blob collegati, dedotti dal prefisso: i
     * metadati che li elencavano sono proprio quelli che non si leggono.
     */
    suspend fun purgeUnreadable(metaFiles: List<String>): Int = withContext(Dispatchers.IO) {
        var removed = 0
        // Un'unica lettura della cartella: rileggerla a ogni metadato costava
        // una scansione del filesystem per file rotto.
        val all = store.list()
        for (meta in metaFiles) {
            val id = meta.removeSuffix(META_SUFFIX)
            all.filter { it.startsWith("$id.") }.forEach {
                if (store.delete(it)) removed++
            }
        }
        removed
    }

    /**
     * Titolo libero nella cartella di destinazione.
     *
     * Due documenti con lo stesso nome nella stessa cartella non sono un
     * conflitto tecnico — sul disco ognuno è un UUID — ma per chi guarda
     * l'elenco sì: due righe identiche, e nessun modo di sapere quale aprire.
     * Quindi al secondo si aggiunge un numero, come fa qualunque gestore di
     * file: "Bolletta", "Bolletta (2)", "Bolletta (3)".
     *
     * Il confronto ignora maiuscole e spazi ai bordi, perché "bolletta" e
     * "Bolletta " sono lo stesso nome per chiunque tranne che per un `equals`.
     * Cartelle diverse non si parlano: lì un nome ripetuto è normale, come in
     * due directory qualsiasi.
     *
     * @param exceptId documento da non considerare, per la rinomina: altrimenti
     *   un documento risulterebbe in conflitto con se stesso.
     */
    suspend fun uniqueTitle(title: String, folderId: String, exceptId: String? = null): String =
        withContext(Dispatchers.IO) {
            ArchiveRules.uniqueTitle(fileTitle(title), ArchiveRules.takenTitles(records(), folderId, exceptId))
        }

    /**
     * Titolo ripulito per l'uso come nome file, con il nome di ripiego nella
     * lingua dell'app se non resta nulla.
     */
    private fun fileTitle(raw: String): String =
        ArchiveRules.cleanTitle(raw).ifBlank { localized().getString(R.string.scan_default_name) }

    /**
     * Salva pagine, PDF e metadati come un'unica unità. Se fallisce a metà
     * ripulisce: meglio nessun documento che una scansione orfana senza
     * metadati, invisibile nella UI ma presente su disco.
     *
     * Il titolo passa da [uniqueTitle]: il nome effettivo del documento è
     * quello del record restituito, non necessariamente quello richiesto.
     */
    suspend fun save(
        title: String,
        folderId: String,
        pageUris: List<Uri>,
        fields: List<ExtractedField>,
        searchText: String,
        kind: DocKind,
        scanMode: ScanMode = ScanMode.DOCUMENT,
        fitMode: FitMode = FitMode.TRUE_SCALE,
    ): DocumentRecord = withContext(Dispatchers.IO) {
        // Il nome si risolve prima di scrivere qualsiasi cosa: se l'archivio
        // non si legge, meglio saperlo adesso che a metà salvataggio.
        val finalTitle = uniqueTitle(title, folderId)
        // Il PDF viene generato ora dalle pagine effettive, non ereditato dalla
        // sessione di scansione: così resta allineato anche dopo che l'utente ha
        // eliminato o aggiunto pagine in revisione.
        // Le modalità a due facciate compongono un A4 in scala fisica reale;
        // il documento normale segue l'orientamento delle pagine.
        val format = scanMode.format
        val pdfBytes = if (format != null) {
            // Nessun ripiego su PdfBuilder: se la composizione A4 non riesce
            // meglio nessun PDF che un PDF a due pagine indistinguibile da un
            // documento normale, che è esattamente il bug che nasconderebbe.
            A4Composer.build(context, pageUris, format, fitMode)
        } else {
            PdfBuilder.build(context, pageUris)
        }
        val id = UUID.randomUUID().toString()
        val written = mutableListOf<String>()
        try {
            val pageFiles = pageUris.mapIndexedNotNull { index, uri ->
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@mapIndexedNotNull null
                val name = "$id.p$index.enc"
                store.write(name, bytes)
                written += name
                name
            }

            val pdfFile = pdfBytes?.let { bytes ->
                val name = "$id.pdf.enc"
                store.write(name, bytes)
                written += name
                name
            }

            val record = DocumentRecord(
                id = id,
                title = finalTitle,
                folderId = folderId,
                createdAtEpochMs = System.currentTimeMillis(),
                kind = kind,
                pageFiles = pageFiles,
                pdfFile = pdfFile,
                fields = fields,
                searchText = searchText,
                scanMode = scanMode,
                fitMode = fitMode,
            )
            store.write(record.metaFile, json.encodeToString(record).toByteArray())
            record
        } catch (e: Exception) {
            written.forEach { runCatching { store.delete(it) } }
            throw e
        }
    }

    /** Riscrive i metadati. Le pagine e il PDF restano quelli, non vengono rigenerati. */
    suspend fun updateRecord(record: DocumentRecord) = withContext(Dispatchers.IO) {
        store.write(record.metaFile, json.encodeToString(record).toByteArray())
        Unit
    }

    /**
     * Sposta un documento in un'altra cartella dopo il salvataggio.
     *
     * Il titolo si ricontrolla contro la cartella d'arrivo: un nome che era
     * libero dov'era può essere già occupato dove va, e l'invariante è che due
     * documenti nella stessa cartella non si chiamino allo stesso modo.
     */
    suspend fun moveRecord(record: DocumentRecord, folderId: String): DocumentRecord {
        val updated = record.copy(
            folderId = folderId,
            title = uniqueTitle(record.title, folderId, exceptId = record.id),
        )
        updateRecord(updated)
        return updated
    }

    /** Cancella metadati, pagine e PDF di un documento. Gli errori sui singoli file sono ignorati. */
    suspend fun deleteRecord(record: DocumentRecord) = withContext(Dispatchers.IO) {
        (record.pageFiles + listOfNotNull(record.pdfFile) + record.metaFile)
            .forEach { runCatching { store.delete(it) } }
    }

    /**
     * Decifra una pagina in un Bitmap in memoria, senza file temporanei in
     * chiaro. È il motivo per cui si salvano anche i JPEG: PdfRenderer pretende
     * un file seekable e costringerebbe a scrivere il PDF decifrato.
     *
     * Ridotta a [reqWidth]: a piena risoluzione una pagina occupa 40-50 MB, e
     * il dettaglio ne tiene in memoria più d'una insieme.
     */
    suspend fun pageBitmap(record: DocumentRecord, index: Int = 0, reqWidth: Int = PAGE_DISPLAY_WIDTH): Bitmap? =
        withContext(Dispatchers.IO) {
            val name = record.pageFiles.getOrNull(index) ?: return@withContext null
            runCatching { Images.decodeSampled(store.read(name), reqWidth) }.getOrNull()
        }

    /** Ricerca full-text sul testo OCR conservato, più titolo e campi. */
    fun search(records: List<DocumentRecord>, query: String): List<DocumentRecord> =
        ArchiveRules.search(records, query)

    /**
     * Scrive il PDF decifrato su una Uri scelta dall'utente via SAF: la
     * destinazione la sceglie l'utente e non serve alcun permesso runtime.
     */
    suspend fun exportPdfTo(record: DocumentRecord, destination: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val pdfName = record.pdfFile ?: return@withContext false
            val ok = runCatching {
                val bytes = store.read(pdfName)
                writeToUri(destination, bytes)
            }.getOrDefault(false)
            // Il selettore ha già creato il file vuoto: se la scrittura non è
            // andata, si toglie, invece di lasciare un PDF da zero byte.
            if (!ok) runCatching { DocumentsContract.deleteDocument(context.contentResolver, destination) }
            ok
        }

    /**
     * Scrive [bytes] su [uri] e dice se ci è riuscito davvero.
     *
     * "wt" e non il predefinito "w": alcuni provider con "w" non troncano, e
     * sovrascrivendo un file più lungo ne resterebbe la coda in fondo al PDF.
     * Uno stream nullo è un fallimento, non un successo silenzioso.
     */
    private fun writeToUri(uri: Uri, bytes: ByteArray): Boolean {
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: return false
        stream.use { it.write(bytes) }
        return true
    }

    /**
     * Scrive il PDF nella cartella predefinita.
     *
     * Usa DocumentsContract invece della libreria documentfile: serve una sola
     * operazione. Restituisce null se il permesso persistente è stato revocato,
     * così il chiamante ricade sul selettore manuale.
     */
    suspend fun exportPdfToTree(
        record: DocumentRecord,
        treeUri: Uri,
        fileName: String,
    ): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        // Si decifra prima di creare il file: se il PDF non si legge, nella
        // cartella dell'utente non deve comparire niente.
        val bytes = runCatching { store.read(pdfName) }.getOrNull() ?: return@withContext null
        val target = runCatching {
            val dirUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
            DocumentsContract.createDocument(context.contentResolver, dirUri, "application/pdf", fileName)
        }.getOrNull() ?: return@withContext null

        if (runCatching { writeToUri(target, bytes) }.getOrDefault(false)) {
            target
        } else {
            // Creato ma non scritto: un PDF vuoto con il nome giusto è peggio di
            // nessun file, perché sembra un'esportazione riuscita.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            null
        }
    }

    /**
     * PDF di una scansione non ancora salvata, pronto da condividere.
     *
     * Non tocca l'archivio: niente cifratura delle pagine, niente metadati. Chi
     * condivide vuole mandare il documento, non necessariamente conservarlo, e
     * salvarlo comunque significherebbe farlo aspettare per un lavoro che non ha
     * chiesto.
     *
     * La copia in chiaro vive in cacheDir/condivisi e viene cancellata al
     * rientro nell'app: vedi [clearShareCache].
     */
    suspend fun pdfForSharing(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        fileName: String,
    ): Uri? = withContext(Dispatchers.IO) {
        val format = scanMode.format
        val bytes = if (format != null) A4Composer.build(context, pageUris, format, fitMode)
        else PdfBuilder.build(context, pageUris)
        if (bytes == null) return@withContext null
        runCatching {
            val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
            val out = File(dir, "${fileTitle(fileName)}.pdf")
            out.writeBytes(bytes)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
        }.getOrNull()
    }

    /**
     * PDF di un documento già in archivio, decifrato in una copia condivisibile.
     *
     * Vale lo stesso avvertimento dell'altra forma: la copia è in chiaro, sta
     * in cacheDir/condivisi e sparisce al rientro nell'app.
     */
    suspend fun pdfForSharing(record: DocumentRecord): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        runCatching {
            val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
            // Il nome del file è quello che vedrà il destinatario, quindi usiamo
            // il titolo del documento e non l'UUID interno.
            val out = File(dir, "${fileTitle(record.title)}.pdf")
            out.writeBytes(store.read(pdfName))
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
        }.getOrNull()
    }

    /** Da chiamare a ogni rientro nell'app: niente PDF in chiaro dimenticati. */
    fun clearShareCache() {
        File(context.cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() }
    }
}