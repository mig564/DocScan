package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import it.example.docscan.R
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.allLines
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Unico punto di accesso all'archivio: ogni lettura e scrittura su disco passa
 * da qui.
 *
 * Layout in filesDir/archivio, tutto cifrato AES-GCM:
 *   folders.enc     elenco delle cartelle
 *   {id}.meta.enc   metadati del documento
 *   {id}.p0.enc     JPEG pagina 1
 *   {id}.pdf.enc    PDF composto dall'app (SearchablePdfBuilder)
 *   {id}.text.enc   testo letto di ogni pagina, con le posizioni (PageTextFile)
 *   {id}.p{ms}_{n}.enc, {id}.pdf{ms}.enc  pagine e PDF scritti da una modifica pagine
 *   {id}.modifica.enc  diario di una modifica pagine in corso (EditJournal)
 *   folders.enc.illeggibile-{ms}  elenco cartelle messo da parte perché illeggibile
 *
 * Copie in chiaro nella cache: cacheDir/condivisi per condividere o aprire
 * con un'altra app, cacheDir/modifica-pagine durante una modifica pagine.
 */
class DocumentRepository(
    private val context: Context,
    /**
     * Context nella lingua scelta nell'app, per i testi che il repository
     * compone da sé: i nomi delle cartelle predefinite e di quelle recuperate,
     * e il nome di ripiego dei documenti. Il Context dell'applicazione usa la
     * lingua del telefono, che può essere un'altra.
     */
    private val localized: () -> Context = { context },
) {

    private val store = SecureStore(context)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        // Nomi e id scritti su disco. Restano in italiano perché sono già
        // dentro gli archivi degli utenti.
        private const val META_SUFFIX = ".meta.enc"
        private const val FOLDERS_FILE = "folders.enc"
        const val FOLDER_UNSORTED = "da-ordinare"
        private const val SHARE_DIR = "condivisi"
        private const val EDIT_DIR = "modifica-pagine"
        private const val JOURNAL_SUFFIX = ".modifica.enc"

        /**
         * Mette in fila ogni lettura, modifica e scrittura di cartelle e
         * metadati, così due operazioni ravvicinate non si sovrappongono.
         *
         * È uno per processo perché due Activity hanno due repository ma un
         * solo archivio su disco. Il Mutex non è rientrante. Lo prendono le
         * funzioni pubbliche che leggono o modificano cartelle e metadati; le
         * private (readFolders, writeFolders, readRecord, writeRecord) e
         * [uniqueTitle] non lo prendono, perché vengono chiamate anche con il
         * lock già preso.
         */
        private val processLock = Mutex()

        /**
         * Documenti con una modifica pagine in corso in questo processo. Se
         * un'altra Activity parte e lancia il recupero, il loro diario non va
         * scambiato per quello di una modifica interrotta.
         */
        private val editsInProgress: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Larghezza in pixel delle pagine mostrate a schermo, più o meno quella di un telefono. */
        const val PAGE_DISPLAY_WIDTH = 1200
    }

    data class Library(val folders: List<Folder>, val archive: ArchiveContents)

    /**
     * Cartelle e documenti con una sola lettura dell'archivio, per non decifrare
     * due volte i metadati all'avvio. Gira tutta in sottofondo, perché intanto il
     * thread principale costruisce la prima schermata.
     */
    suspend fun library(): Library = withContext(Dispatchers.IO) {
        processLock.withLock {
            val read = readFolders()
            val archive = loadArchive()
            if (!read.writable) return@withLock Library(read.folders, archive)
            val repaired = ArchiveRules.withMissingFolders(read.folders, archive.records.map { it.folderId }, ::recoveredName)
            if (repaired !== read.folders) runCatchingCancellable { writeFolders(repaired) }
            Library(repaired, archive)
        }
    }

    /**
     * Elenco delle cartelle letto da disco o ricostruito.
     *
     * @property writable falso se l'elenco è ricostruito e il file su disco non
     *   va sovrascritto (vedi [readFolders])
     */
    private class FolderList(val folders: List<Folder>, val writable: Boolean)

    /**
     * Elenco delle cartelle. Richiede il lock.
     *
     * Se il file manca o non si legge, l'elenco si ricostruisce dalle cartelle
     * predefinite e da quelle a cui puntano i documenti. Se però anche alcuni
     * documenti non si leggono (il Keystore può non rispondere per qualche
     * istante), l'elenco sarebbe incompleto: resta in memoria e il file su disco
     * non si tocca.
     */
    private suspend fun readFolders(): FolderList = withContext(Dispatchers.IO) {
        val exists = store.exists(FOLDERS_FILE)
        if (exists) {
            val stored = runCatching {
                json.decodeFromString<List<Folder>>(String(store.read(FOLDERS_FILE)))
            }.getOrNull()
            if (stored != null) return@withContext FolderList(stored.sortedBy { it.order }, writable = true)
        }
        val archive = loadArchive()
        val rebuilt = ArchiveRules.recoverFolders(archive.records.map { it.folderId }, ::recoveredName)
        // Serve anche la chiave dell'archivio sbloccata, altrimenti il file
        // illeggibile finirebbe da parte senza un elenco nuovo al suo posto.
        val safe = archive.unreadable.isEmpty() && store.isUnlocked() &&
            (!exists || store.preserve(FOLDERS_FILE, "illeggibile-${System.currentTimeMillis()}") != null)
        if (safe) runCatchingCancellable { writeFolders(rebuilt) }
        FolderList(rebuilt, writable = safe)
    }

    /**
     * L'elenco da modificare. Richiede il lock.
     *
     * @throws IOException se l'elenco è ricostruito ma non salvato: scriverlo
     *   perderebbe delle cartelle
     */
    private suspend fun writableFolders(): List<Folder> {
        val read = readFolders()
        if (!read.writable) throw IOException("$FOLDERS_FILE unreadable, folder changes refused")
        return read.folders
    }

    private fun recoveredName(n: Int): String = localized().getString(R.string.folder_recovered, n)

    /** Salva l'elenco rinumerando le posizioni. Richiede il lock. */
    private suspend fun writeFolders(folders: List<Folder>) = withContext(Dispatchers.IO) {
        val normalized = folders.mapIndexed { i, f -> f.copy(order = i) }
        store.write(FOLDERS_FILE, json.encodeToString(normalized).toByteArray())
    }

    private fun nameTaken(name: String, folders: List<Folder>, exceptId: String? = null): Boolean =
        ArchiveRules.folderNameTaken(name, folders, exceptId, ::displayName)

    fun displayName(folder: Folder): String =
        folderNameRes(folder.nameKey)?.let { localized().getString(it) } ?: folder.name

    /** Crea una cartella in fondo all'elenco. Null se il nome è vuoto o già in uso. */
    suspend fun addFolder(name: String): List<Folder>? = processLock.withLock {
        val clean = name.trim()
        val current = writableFolders()
        if (clean.isBlank() || nameTaken(clean, current)) return@withLock null
        val next = current + Folder(UUID.randomUUID().toString(), clean, current.size)
        writeFolders(next)
        next
    }

    /**
     * Elimina la cartella e sposta i suoi documenti in "Da ordinare", che per
     * questo non si può eliminare: in quel caso restituisce null.
     */
    suspend fun deleteFolder(folderId: String): List<Folder>? = processLock.withLock {
        if (folderId == FOLDER_UNSORTED) return@withLock null

        val current = writableFolders()
        val all = records()
        val taken = ArchiveRules.takenTitles(all, FOLDER_UNSORTED).toMutableSet()
        all.filter { it.folderId == folderId }.forEach { record ->
            val title = ArchiveRules.uniqueTitle(fileTitle(record.title), taken)
            taken += title.lowercase()
            writeRecord(record.copy(folderId = FOLDER_UNSORTED, title = title))
        }
        val next = current.filterNot { it.id == folderId }
        writeFolders(next)
        next
    }

    /** Null se il nome è vuoto o già usato da un'altra cartella. */
    suspend fun renameFolder(folderId: String, newName: String): List<Folder>? = processLock.withLock {
        val clean = newName.trim()
        val current = writableFolders()
        if (clean.isBlank() || nameTaken(clean, current, exceptId = folderId)) return@withLock null
        // La chiave si azzera: il nome adesso è dell'utente e non si traduce più.
        val next = current.map {
            if (it.id == folderId) it.copy(name = clean, nameKey = null) else it
        }
        writeFolders(next)
        next
    }

    /** Sposta una cartella di un posto: [delta] vale -1 per salire, 1 per scendere. */
    suspend fun moveFolder(folderId: String, delta: Int): List<Folder> = processLock.withLock {
        val current = writableFolders().toMutableList()
        val i = current.indexOfFirst { it.id == folderId }
        val target = i + delta
        if (i < 0 || target !in current.indices) return@withLock current
        current.add(target, current.removeAt(i))
        writeFolders(current)
        current
    }

    /**
     * Documenti leggibili, quelli nel cestino e i file che non si riesce a
     * decifrare o a interpretare.
     *
     * I file illeggibili si elencano a parte perché, scartati in silenzio,
     * farebbero sembrare l'archivio vuoto senza spiegare il motivo.
     */
    data class ArchiveContents(
        val records: List<DocumentRecord> = emptyList(),
        val trash: List<DocumentRecord> = emptyList(),
        val unreadable: List<String> = emptyList(),
    )

    /** Legge tutto l'archivio: documenti dal più recente, cestino dall'ultimo eliminato. */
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

        val (trash, active) = readable.partition { it.deletedAtEpochMs != null }
        ArchiveContents(
            records = active.sortedByDescending { it.createdAtEpochMs },
            trash = trash.sortedByDescending { it.deletedAtEpochMs },
            unreadable = broken,
        )
    }

    /**
     * Solo i documenti leggibili fuori dal cestino, dal più recente. Rilegge
     * tutto l'archivio a ogni chiamata.
     */
    suspend fun records(): List<DocumentRecord> = loadArchive().records

    /**
     * Cancella i metadati illeggibili e gli altri file degli stessi documenti,
     * trovati dal prefisso dell'id. Restituisce quanti file ha cancellato.
     */
    suspend fun purgeUnreadable(metaFiles: List<String>): Int = processLock.withLock {
        withContext(Dispatchers.IO) {
            var removed = 0
            val all = store.list()
            for (meta in metaFiles) {
                val id = meta.removeSuffix(META_SUFFIX)
                all.filter { it.startsWith("$id.") }.forEach {
                    if (store.delete(it)) removed++
                }
            }
            removed
        }
    }

    /**
     * Il titolo ripulito, con un numero se nella cartella è già usato (vedi
     * [ArchiveRules.uniqueTitle]).
     *
     * @param exceptId il documento che si sta rinominando
     */
    suspend fun uniqueTitle(title: String, folderId: String, exceptId: String? = null): String =
        withContext(Dispatchers.IO) {
            ArchiveRules.uniqueTitle(fileTitle(title), ArchiveRules.takenTitles(records(), folderId, exceptId))
        }

    /** Titolo usabile come nome di file, mai vuoto. */
    private fun fileTitle(raw: String): String =
        ArchiveRules.cleanTitle(raw)
            .ifBlank { localized().getString(R.string.scan_default_name) }

    /**
     * Salva pagine, PDF e metadati tutti insieme: se qualcosa fallisce a metà,
     * cancella ciò che ha già scritto. Se una pagina non si legge il salvataggio
     * fallisce, perché un documento incompleto sembrerebbe salvato bene.
     *
     * Il titolo definitivo è quello del record restituito.
     *
     * @param pageText testo con le posizioni, per il PDF; null se non è stato letto
     * @param searchText testo per la ricerca
     */
    suspend fun save(
        title: String,
        folderId: String,
        pageUris: List<Uri>,
        searchText: String,
        kind: DocKind,
        scanMode: ScanMode = ScanMode.DOCUMENT,
        fitMode: FitMode = FitMode.TRUE_SCALE,
        pageText: List<PageText?>? = null,
        textRead: Boolean = true,
    ): DocumentRecord = withContext(Dispatchers.IO) {
        val pdfBytes = buildPdf(pageUris, scanMode, fitMode, pageText, title)
            ?: throw IOException(localized().getString(R.string.save_error_pages))
        val id = UUID.randomUUID().toString()
        val written = mutableListOf<String>()
        try {
            val pageFiles = pageUris.mapIndexed { index, uri ->
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException(localized().getString(R.string.save_error_pages))
                val name = "$id.p$index.enc"
                store.write(name, bytes)
                written += name
                name
            }

            val pdfFile = DocumentRecord.pdfFileOf(id)
            store.write(pdfFile, pdfBytes)
            written += pdfFile

            if (pageText != null) {
                val textFile = DocumentRecord.textFileOf(id)
                store.write(textFile, PageTextFile.encode(pageText))
                written += textFile
            }

            // Il nome si sceglie sotto lock, subito prima dei metadati, così due
            // salvataggi ravvicinati non prendono lo stesso nome. Pagine e PDF
            // sono la parte lenta e si scrivono prima, fuori dal lock.
            processLock.withLock {
                val now = System.currentTimeMillis()
                val record = DocumentRecord(
                    id = id,
                    title = uniqueTitle(title, folderId),
                    folderId = folderId,
                    createdAtEpochMs = now,
                    kind = kind,
                    pageFiles = pageFiles,
                    pdfFile = pdfFile,
                    searchText = searchText,
                    scanMode = scanMode,
                    fitMode = fitMode,
                    textRead = textRead,
                    modifiedAtEpochMs = now,
                    pdfHasText = pageText != null,
                )
                writeRecord(record)
                record
            }
        } catch (e: Exception) {
            deleteQuietly(written)
            throw e
        }
    }

    /** Riscrive i metadati senza toccare pagine e PDF. Richiede il lock. */
    private suspend fun writeRecord(record: DocumentRecord) = withContext(Dispatchers.IO) {
        store.write(record.metaFile, json.encodeToString(record).toByteArray())
        Unit
    }

    /**
     * Il documento come è adesso su disco, o null se non c'è più. Richiede il lock.
     *
     * Se il file c'è ma non si legge, solleva un'eccezione invece di
     * restituire null: il documento esiste ancora, e chi lo stava modificando
     * deve poterlo dire all'utente.
     */
    private suspend fun readRecord(id: String): DocumentRecord? = withContext(Dispatchers.IO) {
        val name = "$id$META_SUFFIX"
        if (!store.exists(name)) return@withContext null
        json.decodeFromString<DocumentRecord>(String(store.read(name)))
    }

    /** Rinomina un documento. Null se nel frattempo è stato eliminato. */
    suspend fun renameRecord(id: String, newTitle: String): DocumentRecord? = processLock.withLock {
        val current = readRecord(id) ?: return@withLock null
        val updated = current.copy(
            title = uniqueTitle(newTitle, current.folderId, exceptId = id),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
        writeRecord(updated)
        updated
    }

    /** Sposta dei documenti in un'altra cartella. Restituisce quelli spostati davvero. */
    suspend fun moveRecords(ids: Collection<String>, folderId: String): List<DocumentRecord> = processLock.withLock {
        val taken = ArchiveRules.takenTitles(records(), folderId).toMutableSet()
        ids.mapNotNull { id ->
            val current = readRecord(id)
            if (current == null || current.deletedAtEpochMs != null || current.folderId == folderId) return@mapNotNull null
            val title = ArchiveRules.uniqueTitle(fileTitle(current.title), taken)
            taken += title.lowercase()
            current.copy(folderId = folderId, title = title, modifiedAtEpochMs = System.currentTimeMillis())
                .also { writeRecord(it) }
        }
    }

    /**
     * Mette dei documenti nel cestino: cambia solo la data di eliminazione nei
     * metadati. Restituisce quanti ne ha spostati.
     */
    suspend fun trashRecords(ids: Collection<String>): Int = processLock.withLock {
        val now = System.currentTimeMillis()
        ids.count { id ->
            runCatchingCancellable {
                val current = readRecord(id)
                if (current != null && current.deletedAtEpochMs == null) writeRecord(current.copy(deletedAtEpochMs = now))
                current != null
            }.getOrDefault(false)
        }
    }

    /**
     * Rimette un documento nella sua cartella, o in "Da ordinare" se non c'è più.
     * Null se il documento non è nel cestino.
     */
    suspend fun restoreRecord(id: String): DocumentRecord? = processLock.withLock {
        val current = readRecord(id)
        if (current?.deletedAtEpochMs == null) return@withLock null
        val folderId = current.folderId.takeIf { wanted -> readFolders().folders.any { it.id == wanted } }
            ?: FOLDER_UNSORTED
        val restored = current.copy(
            folderId = folderId,
            title = uniqueTitle(current.title, folderId),
            deletedAtEpochMs = null,
        )
        writeRecord(restored)
        restored
    }

    /**
     * Cancella per sempre documenti che sono nel cestino. Uno ripristinato nel
     * frattempo resta dov'è.
     */
    suspend fun deleteForever(ids: Collection<String>): Int = processLock.withLock {
        ids.count { id ->
            val current = runCatchingCancellable { readRecord(id) }.getOrNull()
            current?.deletedAtEpochMs != null && deleteFiles(current)
        }
    }

    suspend fun purgeExpiredTrash(nowMs: Long = System.currentTimeMillis()): Int {
        val expired = loadArchive().trash.filter { record ->
            record.deletedAtEpochMs?.let { ArchiveRules.trashExpired(it, nowMs) } == true
        }
        return if (expired.isEmpty()) 0 else deleteForever(expired.map { it.id })
    }

    /**
     * Cancella i file di un documento: prima i metadati, così un errore non lascia
     * in elenco un documento a metà. Richiede il lock.
     *
     * @return falso se i metadati sono ancora su disco
     */
    private suspend fun deleteFiles(record: DocumentRecord): Boolean = withContext(Dispatchers.IO) {
        deleteQuietly(record.metaFile)
        val gone = !store.exists(record.metaFile)
        if (gone) {
            deleteQuietly(record.pageFiles + listOfNotNull(record.pdfFile, record.textFile, "${record.id}$JOURNAL_SUFFIX"))
        }
        gone
    }

    /**
     * Decifra una pagina in memoria, senza file temporanei in chiaro, ridotta a
     * [reqWidth] perché intera occupa 40-50 MB. Null se non si legge.
     */
    suspend fun pageBitmap(record: DocumentRecord, index: Int, reqWidth: Int = PAGE_DISPLAY_WIDTH): Bitmap? =
        withContext(Dispatchers.IO) {
            val name = record.pageFiles.getOrNull(index) ?: return@withContext null
            runCatching { Images.decodeSampled(store.read(name), reqWidth) }.getOrNull()
        }

    /**
     * Scrive il PDF decifrato nel file scelto dall'utente.
     *
     * Il PDF si decifra prima di aprire la destinazione, così se non si legge un
     * file da sovrascrivere resta com'era. Se la scrittura si interrompe il file si
     * cancella, perché un PDF rotto sembrerebbe un'esportazione riuscita.
     */
    suspend fun exportPdfTo(record: DocumentRecord, destination: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val bytes = record.pdfFile?.let { name -> runCatching { store.read(name) }.getOrNull() }
            val stream = bytes?.let { runCatching { openTruncating(destination) }.getOrNull() }
            if (bytes == null || stream == null) {
                discardIfEmpty(destination)
                return@withContext false
            }
            val ok = runCatching { stream.use { it.write(bytes) } }.isSuccess
            if (!ok) runCatching { DocumentsContract.deleteDocument(context.contentResolver, destination) }
            ok
        }

    /**
     * Cancella [uri] se è vuoto, come il file che il selettore di sistema crea
     * prima che l'app ci scriva. Un file con del contenuto è dell'utente e resta.
     */
    suspend fun discardIfEmpty(uri: Uri) {
        withContext(Dispatchers.IO) {
            val size = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                }
            }.getOrNull()
            if (size == 0L) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }
    }

    /**
     * Apre [uri] in scrittura, svuotandolo. Null se il provider non lo apre.
     *
     * Usa "wt" al posto del predefinito "w" perché alcuni provider con "w" non
     * troncano: sovrascrivendo un file più lungo, la sua coda resterebbe in
     * fondo al PDF.
     */
    private fun openTruncating(uri: Uri): OutputStream? = context.contentResolver.openOutputStream(uri, "wt")

    sealed interface TreeExport {
        data class Written(val uri: Uri) : TreeExport

        /** La cartella non è più raggiungibile perché il permesso è stato revocato o la cartella eliminata. */
        data object FolderLost : TreeExport

        data object Failed : TreeExport
    }

    /**
     * Scrive il PDF nella cartella predefinita [treeUri]. Si decifra prima di
     * creare il file, così se non si legge nella cartella non compare niente.
     */
    suspend fun exportPdfToTree(
        record: DocumentRecord,
        treeUri: Uri,
        fileName: String,
    ): TreeExport = withContext(Dispatchers.IO) {
        val bytes = record.pdfFile?.let { name -> runCatching { store.read(name) }.getOrNull() }
            ?: return@withContext TreeExport.Failed
        val target = try {
            val dirUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
            DocumentsContract.createDocument(context.contentResolver, dirUri, "application/pdf", fileName)
                ?: return@withContext TreeExport.Failed
        } catch (e: SecurityException) {
            return@withContext TreeExport.FolderLost
        } catch (e: FileNotFoundException) {
            return@withContext TreeExport.FolderLost
        } catch (e: Exception) {
            return@withContext TreeExport.Failed
        }

        val written = runCatching { openTruncating(target)?.use { it.write(bytes); true } ?: false }
            .getOrDefault(false)
        if (written) {
            TreeExport.Written(target)
        } else {
            // Il file è stato creato ma non scritto. Un PDF vuoto con il nome
            // giusto sembrerebbe un'esportazione riuscita, quindi si cancella.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            TreeExport.Failed
        }
    }

    /** Il testo letto di ogni pagina, con le posizioni. Null se il file manca o non si legge. */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = withContext(Dispatchers.IO) {
        if (!store.exists(record.textFile)) return@withContext null
        runCatching { store.read(record.textFile) }.getOrNull()?.let(PageTextFile::decode)
    }

    /** Dimensione del PDF cifrato, 64 byte più di quello vero. Null se manca. */
    suspend fun pdfSize(record: DocumentRecord): Long? = withContext(Dispatchers.IO) {
        record.pdfFile?.let(store::size)
    }

    /**
     * Applica una modifica delle pagine. Il documento resta com'era finché non si
     * scrivono i metadati nuovi: se l'app si ferma a metà, un diario cifrato
     * ([EditJournal]) permette a [recoverPageEdits] di chiudere il lavoro.
     *
     * Le pagine si scrivono sempre in file nuovi, mai sopra quelle esistenti, e si
     * rilegge solo il testo delle pagine nuove o ruotate.
     *
     * @return null se nel frattempo il documento è stato eliminato o cambiato, o se
     *   è già in corso un'altra modifica
     */
    suspend fun applyPageEdit(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        require(entries.isNotEmpty()) { "no pages" }
        if (!editsInProgress.add(id)) return@withContext null
        try {
            applyPageEditLocked(id, entries, readText)
        } finally {
            editsInProgress.remove(id)
        }
    }

    /**
     * Procede in quest'ordine: scrive il diario, le pagine nuove e il PDF; poi,
     * sotto lock, controlla che il documento sia ancora quello di partenza e scrive
     * testo e metadati; infine cancella i file sostituiti. Se qualcosa va storto
     * prima dei metadati, cancella i file nuovi.
     */
    private suspend fun applyPageEditLocked(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
    ): DocumentRecord? {
        val before = processLock.withLock { readRecord(id) } ?: return null
        val oldText = if (before.textRead) pageTexts(before) else null
        val readAll = before.textRead && oldText == null
        val plan = PageEditPlan.of(before, entries, System.currentTimeMillis(), readAll)
        val finalFiles = plan.finalFiles
        val newPdf = plan.newPdf
        val newFiles = plan.newFiles
        val oldFiles = plan.oldFiles
        val journal = EditJournal(id, newFiles, oldFiles)
        val journalFile = "$id$JOURNAL_SUFFIX"

        // Copie in chiaro delle pagine finali, solo per comporre il PDF.
        val work = File(context.cacheDir, "$EDIT_DIR/$id").apply { deleteRecursively(); mkdirs() }
        var committed = false
        var textWritten = false
        try {
            store.write(journalFile, journal.encode())
            val texts = ArrayList<PageText?>(entries.size)
            val workUris = entries.mapIndexed { i, entry ->
                val plain = when (entry) {
                    is PageEntry.Existing -> store.read(entry.file)
                    is PageEntry.Fresh -> File(entry.path).readBytes()
                }
                val bytes = Images.rotateJpeg(plain, entry.quarterTurns)
                if (finalFiles[i] !in before.pageFiles) store.write(finalFiles[i], bytes)
                if (before.textRead) {
                    // Pagina intatta: il testo letto resta valido, come la sua posizione.
                    val source = plan.textSource[i]
                    texts += if (source != null) oldText?.getOrNull(source) else readText(bytes)
                }
                File(work, "p$i.jpg").apply { writeBytes(bytes) }.let(Uri::fromFile)
            }
            val pageText = if (before.textRead) texts else null
            val pdf = buildPdf(workUris, before.scanMode, before.fitMode, pageText, before.title)
                ?: throw IOException("PDF not generated")
            store.write(newPdf, pdf)

            // Da qui il lavoro non si interrompe. Se i metadati fossero scritti
            // senza aggiornare committed, il finally cancellerebbe proprio i
            // file nuovi.
            return withContext(NonCancellable) {
                processLock.withLock {
                    val current = readRecord(id)
                    // Eliminato, cambiato o riletto nel frattempo: la modifica non vale più.
                    if (current == null || current.deletedAtEpochMs != null ||
                        current.pageFiles != before.pageFiles || current.textRead != before.textRead
                    ) {
                        return@withLock null
                    }
                    // Se il diario o un file nuovo sono spariti, il recupero ha già
                    // chiuso questa modifica: i metadati non devono puntare a file assenti.
                    if (!store.exists(journalFile) || newFiles.any { !store.exists(it) }) return@withLock null
                    if (pageText != null) {
                        textWritten = true
                        store.write(current.textFile, PageTextFile.encode(pageText))
                    }
                    val record = current.copy(
                        pageFiles = finalFiles,
                        pdfFile = newPdf,
                        searchText = if (pageText != null) FieldExtractor.searchableText(pageText.allLines()) else current.searchText,
                        pdfHasText = pageText != null,
                        modifiedAtEpochMs = System.currentTimeMillis(),
                    )
                    writeRecord(record)
                    committed = true
                    deleteQuietly(oldFiles)
                    deleteQuietly(journalFile)
                    record
                }
            }
        } finally {
            if (!committed) {
                deleteQuietly(newFiles)
                deleteQuietly(journalFile)
                // Il testo nuovo non corrisponde alle pagine rimaste. Si cancella,
                // così l'app chiede di rileggerlo invece di evidenziare nel posto
                // sbagliato.
                if (textWritten) deleteQuietly(before.textFile)
            }
            work.deleteRecursively()
        }
    }

    /**
     * Chiude le modifiche pagine rimaste a metà, una per ogni diario trovato: tiene
     * i file citati dai metadati e cancella gli altri. Non tocca i documenti con i
     * metadati illeggibili né quelli con una modifica ancora in corso.
     */
    suspend fun recoverPageEdits(): Int = processLock.withLock {
        withContext(Dispatchers.IO) {
            File(context.cacheDir, EDIT_DIR).listFiles()
                ?.filter { it.name !in editsInProgress }
                ?.forEach { it.deleteRecursively() }
            var closed = 0
            for (name in store.list().filter { it.endsWith(JOURNAL_SUFFIX) }) {
                val id = name.removeSuffix(JOURNAL_SUFFIX)
                if (id in editsInProgress) continue
                // Un diario che ora non si decifra si riprova al prossimo avvio.
                // Uno che si decifra ma è rovinato non servirà più: si cancella
                // insieme al testo, che potrebbe essere già quello nuovo.
                val bytes = runCatching { store.read(name) }.getOrNull() ?: continue
                val journal = EditJournal.decode(bytes)
                if (journal == null) {
                    logProblem("page edit journal unreadable, discarded")
                    deleteQuietly(DocumentRecord.textFileOf(id))
                    if (runCatching { store.delete(name) }.getOrDefault(false)) closed++
                    continue
                }
                val read = runCatchingCancellable { readRecord(id) }
                if (read.isFailure) continue
                val record = read.getOrNull()
                if (record == null) {
                    // Il documento è stato eliminato: restano solo i file nuovi, che nessuno cita.
                    deleteQuietly(journal.newFiles)
                } else {
                    when (journal.recovery(record.pageFiles + listOfNotNull(record.pdfFile))) {
                        Recovery.KEEP_NEW_DELETE_OLD -> deleteQuietly(journal.oldFiles)
                        Recovery.KEEP_OLD_DELETE_NEW -> {
                            deleteQuietly(journal.newFiles)
                            // Il testo potrebbe essere già quello nuovo. Si cancella,
                            // così l'app chiede di rileggerlo.
                            deleteQuietly(record.textFile)
                        }
                    }
                }
                if (runCatching { store.delete(name) }.getOrDefault(false)) closed++
            }
            closed
        }
    }

    /** I byte di una pagina, decifrata in memoria. Null se manca o non si legge. */
    suspend fun pageBytes(record: DocumentRecord, index: Int): ByteArray? = withContext(Dispatchers.IO) {
        val name = record.pageFiles.getOrNull(index) ?: return@withContext null
        runCatching { store.read(name) }.getOrNull()
    }

    /**
     * Applica a un documento il testo appena riletto e rifà il PDF, così il testo
     * si può selezionare. Null se nel frattempo è stato eliminato o le pagine sono
     * cambiate.
     */
    suspend fun applyReading(
        id: String,
        pageText: List<PageText?>,
        searchText: String,
        kind: DocKind?,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        val before = processLock.withLock { readRecord(id) } ?: return@withContext null
        // Il PDF si prepara fuori dal lock, che resta libero per il resto
        // dell'archivio. Se nel frattempo le pagine cambiano, sotto il lock si
        // rinuncia.
        val pdf = SearchablePdfBuilder.build(
            pages = before.pageFiles.map { name -> { runCatching { store.read(name) }.getOrNull() } },
            scanMode = before.scanMode,
            fitMode = before.fitMode,
            text = pageText,
            title = fileTitle(before.title),
            language = pdfLanguage(),
        ) ?: throw IOException("PDF not generated")
        processLock.withLock {
            val current = readRecord(id) ?: return@withLock null
            if (current.pageFiles != before.pageFiles) return@withLock null
            val pdfFile = current.pdfFile ?: DocumentRecord.pdfFileOf(id)
            store.write(pdfFile, pdf)
            store.write(current.textFile, PageTextFile.encode(pageText))
            val updated = current.copy(
                pdfFile = pdfFile,
                pdfHasText = true,
                modifiedAtEpochMs = System.currentTimeMillis(),
                searchText = searchText,
                kind = if (!current.textRead && kind != null) kind else current.kind,
                textRead = true,
            )
            writeRecord(updated)
            updated
        }
    }

    /**
     * Il PDF delle pagine, o null se una non si legge o il PDF non si genera.
     */
    private suspend fun buildPdf(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        pageText: List<PageText?>?,
        title: String,
    ): ByteArray? = SearchablePdfBuilder.build(
        context = context,
        pageUris = pageUris,
        scanMode = scanMode,
        fitMode = fitMode,
        text = pageText,
        title = fileTitle(title),
        language = pdfLanguage(),
    )

    /**
     * PDF di una scansione non ancora salvata, da condividere. La copia in chiaro
     * va in cacheDir/condivisi e la cancella [clearShareCache].
     */
    suspend fun pdfForSharing(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        fileName: String,
        pageText: List<PageText?>? = null,
    ): Uri? = withContext(Dispatchers.IO) {
        val bytes = buildPdf(pageUris, scanMode, fitMode, pageText, fileName)
            ?: return@withContext null
        runCatching { writeShareCopy(fileName, bytes) }
            .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /**
     * PDF di un documento in archivio, decifrato nella stessa cartella. Null se
     * manca o non si legge.
     */
    suspend fun pdfForSharing(record: DocumentRecord): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        runCatching { writeShareCopy(record.title, store.read(pdfName)) }
            .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /**
     * I PDF di più documenti. Due con lo stesso nome ricevono file diversi,
     * altrimenti il secondo sostituirebbe il primo.
     */
    suspend fun pdfsForSharing(records: List<DocumentRecord>): List<Uri> = withContext(Dispatchers.IO) {
        val taken = mutableSetOf<String>()
        records.mapNotNull { record ->
            val pdfName = record.pdfFile ?: return@mapNotNull null
            val title = ArchiveRules.uniqueTitle(fileTitle(record.title), taken)
            taken += title.lowercase()
            runCatching { writeShareCopy(title, store.read(pdfName)) }
                .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
        }
    }

    private fun writeShareCopy(title: String, bytes: ByteArray): Uri {
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        val out = File(dir, "${fileTitle(title)}.pdf")
        out.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
    }

    /** Lingua dichiarata nel PDF, per esempio "it-IT". */
    private fun pdfLanguage(): String? = localized().resources.configuration.locales.get(0)?.toLanguageTag()

    private fun deleteQuietly(names: Iterable<String>) = names.forEach { deleteQuietly(it) }

    private fun deleteQuietly(name: String) {
        runCatching { store.delete(name) }
    }

    /** Cancella i PDF in chiaro preparati per altre app. */
    fun clearShareCache() {
        File(context.cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() }
    }
}