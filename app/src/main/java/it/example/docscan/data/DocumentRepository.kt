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
 * Unico punto di accesso all'archivio: tutto ciò che tocca il disco passa da
 * qui.
 *
 * Layout in filesDir/archivio, tutto cifrato AES-GCM:
 *   folders.enc     elenco delle cartelle
 *   {id}.meta.enc   metadati del documento
 *   {id}.p0.enc     JPEG pagina 1
 *   {id}.pdf.enc    PDF composto dall'app (PdfBuilder o A4Composer)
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
     * costruisce da sé: nomi delle cartelle predefinite e di quelle
     * recuperate, e nome di ripiego dei documenti. Il Context dell'applicazione parla la lingua del telefono, che
     * non è per forza quella dell'app.
     */
    private val localized: () -> Context = { context },
) {

    private val store = SecureStore(context)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        // Nomi e id salvati su disco: restano in italiano perché gli archivi
        // esistenti li contengono già.
        private const val META_SUFFIX = ".meta.enc"
        private const val FOLDERS_FILE = "folders.enc"
        const val FOLDER_UNSORTED = "da-ordinare"
        private const val SHARE_DIR = "condivisi"
        private const val EDIT_DIR = "modifica-pagine"
        private const val JOURNAL_SUFFIX = ".modifica.enc"

        /**
         * Serializza ogni lettura-modifica-scrittura di cartelle e metadati,
         * così due operazioni ravvicinate si applicano una dopo l'altra.
         *
         * Unico per processo: due Activity hanno due repository ma un solo
         * archivio su disco. Il Mutex non è rientrante: le funzioni pubbliche
         * che leggono o modificano cartelle e metadati prendono il lock; quelle
         * private (readFolders, writeFolders, readRecord, writeRecord) e
         * [uniqueTitle] non lo prendono, perché si chiamano anche da dentro il
         * lock.
         */
        private val processLock = Mutex()

        /**
         * Documenti con una modifica pagine in corso in questo processo: il
         * recupero all'avvio di un'altra Activity non deve scambiare il loro
         * diario per quello di una modifica interrotta.
         */
        private val editsInProgress: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Larghezza delle pagine mostrate a schermo: più o meno quella di un telefono. */
        const val PAGE_DISPLAY_WIDTH = 1200
    }

    // ------------------------------------------------------------- Cartelle

    /** Cartelle e documenti letti nello stesso momento. */
    data class Library(val folders: List<Folder>, val archive: ArchiveContents)

    /**
     * Cartelle e documenti, con una sola lettura dell'archivio: è quello che
     * serve all'avvio, e decifrare tutti i metadati due volte di seguito
     * raddoppierebbe l'attesa.
     *
     * Le cartelle sono in ordine; al primo avvio si creano quelle predefinite.
     * Non fallisce mai, perché senza cartelle l'app non saprebbe dove salvare.
     * Se il file non si legge lo ricostruisce ([readFolders]). Se un documento
     * punta a una cartella che nell'elenco non c'è, la ricrea con un nome
     * provvisorio, così nessun documento resta senza mensola. Tutto sotto il
     * lock, così nessuno sposta documenti fra la lettura e il controllo.
     *
     * Tutto su un thread in sottofondo, senza tornare sul thread principale fra
     * un passo e l'altro: all'avvio quello è occupato a costruire la prima
     * schermata, e ogni ritorno lo farebbe aspettare.
     */
    suspend fun library(): Library = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        processLock.withLock {
            val read = readFolders()
            val archive = loadArchive()
            if (!read.writable) return@withLock Library(read.folders, archive)
            val repaired = ArchiveRules.withMissingFolders(read.folders, archive.records.map { it.folderId }, ::recoveredName)
            if (repaired !== read.folders) runCatchingCancellable { writeFolders(repaired) }
            Library(repaired, archive)
        }.also { Timing.log("cartelle e documenti pronti: ${Timing.ms(start)} ms") }
    }

    /**
     * Elenco delle cartelle come si legge ora.
     *
     * @property writable falso se l'elenco è ricostruito e il file su disco non
     *   va sovrascritto: vedi [readFolders]
     */
    private class FolderList(val folders: List<Folder>, val writable: Boolean)

    /**
     * Elenco delle cartelle per chi ha già il lock, senza le cartelle da ricreare di [library]. Può scrivere: primo avvio e recupero.
     *
     * Se il file manca o non si legge, l'elenco si ricostruisce dalle
     * predefinite più le cartelle a cui puntano i documenti. Si salva solo se è
     * completo e il vecchio file è al sicuro. Con documenti illeggibili (per
     * esempio il Keystore che per un momento non risponde) l'elenco ricostruito
     * perderebbe le loro cartelle: allora vale solo in memoria, e il file resta
     * dov'è per la prossima lettura.
     */
    private suspend fun readFolders(): FolderList = withContext(Dispatchers.IO) {
        val exists = store.exists(FOLDERS_FILE)
        if (exists) {
            val stored = runCatching {
                val plain = Timing.measure("  elenco cartelle decifrato") { store.read(FOLDERS_FILE) }
                Timing.measure("  elenco cartelle interpretato (JSON)") {
                    json.decodeFromString<List<Folder>>(String(plain))
                }
            }.getOrNull()
            if (stored != null) return@withContext FolderList(stored.sortedBy { it.order }, writable = true)
        }
        val archive = loadArchive()
        val rebuilt = ArchiveRules.recoverFolders(archive.records.map { it.folderId }, ::recoveredName)
        // Anche la chiave dell'archivio deve sbloccarsi: altrimenti il vecchio
        // file verrebbe messo da parte senza poterne scrivere uno nuovo.
        val safe = archive.unreadable.isEmpty() && store.isUnlocked() &&
            (!exists || store.preserve(FOLDERS_FILE, "illeggibile-${System.currentTimeMillis()}") != null)
        if (safe) runCatchingCancellable { writeFolders(rebuilt) }
        FolderList(rebuilt, writable = safe)
    }

    /**
     * L'elenco da modificare. Richiede il lock.
     *
     * @throws IOException se l'elenco è ricostruito ma non salvato: salvarne una
     *   modifica sovrascriverebbe il file illeggibile con un elenco incompleto
     */
    private suspend fun writableFolders(): List<Folder> {
        val read = readFolders()
        if (!read.writable) throw IOException("$FOLDERS_FILE unreadable, folder changes refused")
        return read.folders
    }

    /** Nome provvisorio della n-esima cartella ricreata. */
    private fun recoveredName(n: Int): String = localized().getString(R.string.folder_recovered, n)

    /** Salva l'elenco rinumerando le posizioni. Richiede il lock. */
    private suspend fun writeFolders(folders: List<Folder>) = withContext(Dispatchers.IO) {
        val normalized = folders.mapIndexed { i, f -> f.copy(order = i) }
        store.write(FOLDERS_FILE, json.encodeToString(normalized).toByteArray())
    }

    private fun nameTaken(name: String, folders: List<Folder>, exceptId: String? = null): Boolean =
        ArchiveRules.folderNameTaken(name, folders, exceptId, ::displayName)

    /** Nome da mostrare: tradotto se predefinita, testuale se creata dall'utente. */
    fun displayName(folder: Folder): String =
        folderNameRes(folder.nameKey)?.let { localized().getString(it) } ?: folder.name

    /** Null se il nome è vuoto o già in uso. */
    suspend fun addFolder(name: String): List<Folder>? = processLock.withLock {
        val clean = name.trim()
        val current = writableFolders()
        if (clean.isBlank() || nameTaken(clean, current)) return@withLock null
        val next = current + Folder(UUID.randomUUID().toString(), clean, current.size)
        writeFolders(next)
        next
    }

    /**
     * Elimina la cartella e sposta i suoi documenti in "Da ordinare", che
     * quindi non si può eliminare. I documenti spostati ricevono un nome unico
     * nella cartella d'arrivo, come in [moveRecord].
     *
     * @return le cartelle rimaste, o null se la cartella non si può eliminare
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

    /**
     * Rinomina conservando la posizione: l'ordine non deve cambiare da solo.
     *
     * @return null se il nome è vuoto o già usato da un'altra cartella
     */
    suspend fun renameFolder(folderId: String, newName: String): List<Folder>? = processLock.withLock {
        val clean = newName.trim()
        val current = writableFolders()
        if (clean.isBlank() || nameTaken(clean, current, exceptId = folderId)) return@withLock null
        // Rinominare azzera la chiave: da qui in poi il nome è dell'utente e
        // non va più tradotto.
        val next = current.map {
            if (it.id == folderId) it.copy(name = clean, nameKey = null) else it
        }
        writeFolders(next)
        next
    }

    /** Sposta una cartella di una posizione. Se è già in cima o in fondo, non cambia nulla. */
    suspend fun moveFolder(folderId: String, delta: Int): List<Folder> = processLock.withLock {
        val current = writableFolders().toMutableList()
        val i = current.indexOfFirst { it.id == folderId }
        val target = i + delta
        if (i < 0 || target !in current.indices) return@withLock current
        current.add(target, current.removeAt(i))
        writeFolders(current)
        current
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
        val start = System.nanoTime()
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

        Timing.log("  archivio letto: ${readable.size + broken.size} metadati decifrati in ${Timing.ms(start)} ms")
        ArchiveContents(
            records = readable.sortedByDescending { it.createdAtEpochMs },
            unreadable = broken,
        )
    }

    /**
     * Riscrive nel formato nuovo i metadati e l'elenco delle cartelle ancora
     * nel formato precedente, con lo stesso contenuto byte per byte.
     *
     * Sono file piccoli, quindi basta un attimo. Si fa sotto il lock perché i
     * metadati cambiano con le modifiche; pagine e PDF restano nel formato in
     * cui sono stati scritti. Un file che non si legge si lascia stare: lo
     * gestisce la libreria come ogni file illeggibile.
     *
     * Il lock si prende e si lascia in sottofondo: se lo si lasciasse sul
     * thread principale, chi aspetta il lock aspetterebbe anche l'interfaccia.
     *
     * @return quanti file sono stati riscritti
     */
    suspend fun upgradeMetadata(): Int = withContext(Dispatchers.IO) {
        processLock.withLock {
            if (!store.isUnlocked()) return@withLock 0
            store.list()
                .filter { it.endsWith(META_SUFFIX) || it == FOLDERS_FILE }
                .filterNot { store.isCurrentFormat(it) }
                .count { name -> runCatching { store.write(name, store.read(name)) }.isSuccess }
                .also { if (it > 0) Timing.log("metadati portati al formato nuovo: $it") }
        }
    }

    /** Solo i documenti leggibili. */
    suspend fun records(): List<DocumentRecord> = loadArchive().records

    /**
     * Rimuove i file illeggibili e i blob collegati, dedotti dal prefisso: i
     * metadati che li elencavano sono proprio quelli che non si leggono.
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
     * Titolo libero nella cartella: "Bolletta", poi "Bolletta (2)" e così via.
     *
     * Sul disco ogni documento è un UUID, ma due righe uguali nello stesso
     * elenco non si distinguono. Il confronto ignora maiuscole e spazi ai
     * bordi; in cartelle diverse lo stesso nome è permesso. Il titolo passa
     * prima da [fileTitle].
     *
     * @param exceptId documento da non considerare: quello che si sta rinominando
     */
    suspend fun uniqueTitle(title: String, folderId: String, exceptId: String? = null): String =
        withContext(Dispatchers.IO) {
            ArchiveRules.uniqueTitle(fileTitle(title), ArchiveRules.takenTitles(records(), folderId, exceptId))
        }

    /**
     * Titolo usabile come nome file: numeri di carta mascherati (il titolo è il
     * nome del PDF condiviso ed esportato, fuori dall'archivio cifrato),
     * caratteri vietati sostituiti, e il nome di ripiego se non resta nulla.
     */
    private fun fileTitle(raw: String): String =
        ArchiveRules.cleanTitle(FieldExtractor.redactPaymentNumbers(raw))
            .ifBlank { localized().getString(R.string.scan_default_name) }

    /**
     * Salva pagine, PDF e metadati come un'unica unità: se fallisce a metà
     * cancella ciò che ha scritto, così non restano file senza metadati.
     *
     * Il PDF si genera dalle pagine attuali con [buildPdf]; se non si riesce a
     * generarlo il salvataggio fallisce, perché un documento che non si può
     * condividere né esportare sembrerebbe salvato bene. Il titolo passa da
     * [uniqueTitle]: il nome effettivo è quello del record restituito.
     *
     * @param pageText il testo di ogni pagina con le posizioni, per il testo
     *   selezionabile del PDF; null se non è stato letto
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
        pdfOptions: PdfOptions = PdfOptions(),
        textRead: Boolean = true,
    ): DocumentRecord = withContext(Dispatchers.IO) {
        Timing.log("--- salvataggio: ${pageUris.size} pagine, modalità $scanMode, PDF ${pdfOptions.method}")
        val pdfBytes = Timing.measure("creazione PDF", { b: ByteArray? -> b?.let { Timing.size(it.size.toLong()) }.orEmpty() }) {
            buildPdf(pageUris, scanMode, fitMode, pageText, pdfOptions, title)
        } ?: throw IOException("PDF not generated")
        val id = UUID.randomUUID().toString()
        val written = mutableListOf<String>()
        try {
            val pageFiles = Timing.measure("pagine lette e cifrate") {
                pageUris.mapIndexedNotNull { index, uri ->
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@mapIndexedNotNull null
                    val name = "$id.p$index.enc"
                    store.write(name, bytes)
                    written += name
                    name
                }
            }

            val pdfFile = "$id.pdf.enc"
            Timing.measure("PDF cifrato") { store.write(pdfFile, pdfBytes) }
            written += pdfFile

            if (pageText != null) {
                store.write("$id.text.enc", PageTextFile.encode(pageText))
                written += "$id.text.enc"
            }

            // Il nome si sceglie sotto lock, subito prima dei metadati, così due
            // salvataggi ravvicinati non prendono lo stesso nome. Pagine e PDF,
            // la parte lenta, si scrivono prima e fuori dal lock.
            val lockStart = System.nanoTime()
            processLock.withLock {
                Timing.log("attesa del lock: ${Timing.ms(lockStart)} ms")
                val record = DocumentRecord(
                    id = id,
                    title = Timing.measure("scelta del nome") { uniqueTitle(title, folderId) },
                    folderId = folderId,
                    createdAtEpochMs = System.currentTimeMillis(),
                    kind = kind,
                    pageFiles = pageFiles,
                    pdfFile = pdfFile,
                    searchText = searchText,
                    scanMode = scanMode,
                    fitMode = fitMode,
                    textRead = textRead,
                    modifiedAtEpochMs = System.currentTimeMillis(),
                    pdfHasText = pdfOptions.method == PdfMethod.SEARCHABLE && pageText != null,
                )
                Timing.measure("metadati scritti") { writeRecord(record) }
                record
            }
        } catch (e: Exception) {
            deleteQuietly(written)
            throw e
        }
    }

    /** Riscrive i metadati. Le pagine e il PDF restano quelli. Richiede il lock. */
    private suspend fun writeRecord(record: DocumentRecord) = withContext(Dispatchers.IO) {
        store.write(record.metaFile, json.encodeToString(record.forStorage()).toByteArray())
        Unit
    }

    /**
     * Il documento come è adesso su disco, o null se non c'è più. Richiede il lock.
     *
     * Un file che c'è ma non si legge solleva un'eccezione: non è un documento
     * sparito, e chi lo stava modificando deve poterlo dire all'utente.
     */
    private suspend fun readRecord(id: String): DocumentRecord? = withContext(Dispatchers.IO) {
        val name = "$id$META_SUFFIX"
        if (!store.exists(name)) return@withContext null
        json.decodeFromString<DocumentRecord>(String(store.read(name)))
    }

    /**
     * Rinomina un documento, numerando il nome se nella sua cartella è già usato.
     *
     * @return il documento aggiornato, o null se nel frattempo è stato eliminato
     */
    suspend fun renameRecord(id: String, newTitle: String): DocumentRecord? = processLock.withLock {
        val current = readRecord(id) ?: return@withLock null
        val updated = current.copy(
            title = uniqueTitle(newTitle, current.folderId, exceptId = id),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
        writeRecord(updated)
        updated
    }

    /**
     * Sposta un documento in un'altra cartella. Il nome si ricontrolla nella
     * cartella d'arrivo, dove potrebbe essere già usato.
     *
     * @return il documento aggiornato, o null se nel frattempo è stato eliminato
     */
    suspend fun moveRecord(id: String, folderId: String): DocumentRecord? = processLock.withLock {
        val current = readRecord(id) ?: return@withLock null
        val updated = current.copy(
            folderId = folderId,
            title = uniqueTitle(current.title, folderId, exceptId = id),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
        writeRecord(updated)
        updated
    }

    /**
     * Cancella un documento: prima i metadati, poi pagine e PDF.
     *
     * In quest'ordine un errore non lascia un documento a metà in elenco: se i
     * metadati restano, non si tocca nient'altro; se spariscono, sparisce il
     * documento, e una pagina che non si è cancellata resta solo come file
     * cifrato senza riferimenti.
     *
     * @return false se i metadati sono ancora su disco
     */
    suspend fun deleteRecord(record: DocumentRecord): Boolean = processLock.withLock {
        withContext(Dispatchers.IO) {
            deleteQuietly(record.metaFile)
            val gone = !store.exists(record.metaFile)
            if (gone) {
                deleteQuietly(record.pageFiles + listOfNotNull(record.pdfFile, record.textFile, "${record.id}$JOURNAL_SUFFIX"))
            }
            gone
        }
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

    /**
     * Scrive il PDF decifrato su una Uri scelta dall'utente via SAF: la
     * destinazione la sceglie l'utente e non serve alcun permesso runtime.
     *
     * Si decifra prima di aprire la destinazione. Se il PDF manca o non si
     * legge, la destinazione non si apre e si toglie solo se è vuota, cioè il
     * file appena creato dal selettore: un file dell'utente scelto per
     * sovrascriverlo resta com'era. Se invece la scrittura si interrompe, il
     * file è già stato troncato: si toglie, invece di lasciare un PDF rotto che
     * sembra un'esportazione riuscita.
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
     * Toglie [uri] se è un file vuoto: quello che il selettore di sistema crea
     * prima che l'app scriva. Un file con del contenuto è dell'utente e resta.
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
     * "wt" e non il predefinito "w": alcuni provider con "w" non troncano, e
     * sovrascrivendo un file più lungo ne resterebbe la coda in fondo al PDF.
     */
    private fun openTruncating(uri: Uri): OutputStream? = context.contentResolver.openOutputStream(uri, "wt")

    /** Esito di [exportPdfToTree]. */
    sealed interface TreeExport {
        data class Written(val uri: Uri) : TreeExport

        /** La cartella non è più raggiungibile: permesso revocato o cartella eliminata. */
        data object FolderLost : TreeExport

        /** Qualsiasi altro errore: PDF mancante o illeggibile, spazio finito, scrittura interrotta. */
        data object Failed : TreeExport
    }

    /**
     * Scrive il PDF nella cartella predefinita.
     *
     * Usa DocumentsContract invece della libreria documentfile: serve una sola
     * operazione. Si decifra prima di creare il file: se il PDF non si legge,
     * nella cartella dell'utente non deve comparire niente.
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
            // Creato ma non scritto: un PDF vuoto con il nome giusto è peggio di
            // nessun file, perché sembra un'esportazione riuscita.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            TreeExport.Failed
        }
    }

    /**
     * Il testo letto di ogni pagina, con le posizioni delle righe. Null se il
     * file con le posizioni manca (documento non letto, letto senza posizioni
     * o da rileggere dopo una modifica interrotta) o non si legge.
     */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = withContext(Dispatchers.IO) {
        if (!store.exists(record.textFile)) return@withContext null
        runCatching { store.read(record.textFile) }.getOrNull()?.let(PageTextFile::decode)
    }

    /** Dimensione del PDF del documento, o null se manca. */
    suspend fun pdfSize(record: DocumentRecord): Long? = withContext(Dispatchers.IO) {
        record.pdfFile?.let(store::size)
    }

    // ------------------------------------------------------ Modifica pagine

    /**
     * Applica una modifica delle pagine: nuove, tolte, ruotate, riordinate o
     * rifatte. Il documento resta com'era finché i metadati nuovi non sono
     * scritti; un diario cifrato ([EditJournal]) permette a
     * [recoverPageEdits] di finire il lavoro se l'app si ferma a metà.
     *
     * Le pagine si scrivono come file nuovi, mai sopra quelle vecchie. Se il
     * testo era stato letto, si rilegge solo quello delle pagine nuove o
     * ruotate; se mancano le posizioni salvate, di tutte.
     *
     * @param readText legge il testo di una pagina JPEG
     * @return il documento aggiornato, o null se nel frattempo è stato
     *   eliminato, cambiato o riletto, o se è già in corso un'altra modifica
     *   dello stesso documento
     * @throws Exception se pagine, PDF o metadati non si scrivono: pagine e PDF
     *   restano com'erano; se il testo con le posizioni era già stato
     *   riscritto, si toglie e va riletto
     */
    suspend fun applyPageEdit(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
        pdfOptions: PdfOptions,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        require(entries.isNotEmpty()) { "no pages" }
        if (!editsInProgress.add(id)) return@withContext null
        try {
            applyPageEditLocked(id, entries, readText, pdfOptions)
        } finally {
            editsInProgress.remove(id)
        }
    }

    /** Corpo di [applyPageEdit], con il documento già segnato come in modifica. */
    private suspend fun applyPageEditLocked(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
        pdfOptions: PdfOptions,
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
            val pdf = buildPdf(workUris, before.scanMode, before.fitMode, pageText, pdfOptions, before.title)
                ?: throw IOException("PDF not generated")
            store.write(newPdf, pdf)

            // Da qui in poi niente interruzioni: metadati scritti e flag non
            // aggiornato farebbero cancellare dal finally proprio i file nuovi.
            return withContext(NonCancellable) {
                processLock.withLock {
                    val current = readRecord(id)
                    // Eliminato, cambiato o riletto nel frattempo: la modifica non vale più.
                    if (current == null || current.pageFiles != before.pageFiles || current.textRead != before.textRead) {
                        return@withLock null
                    }
                    // Il diario o un file nuovo spariti vogliono dire che qualcuno ha
                    // già deciso per questo documento: non si scrivono metadati verso file assenti.
                    if (!store.exists(journalFile) || newFiles.any { !store.exists(it) }) return@withLock null
                    if (pageText != null) {
                        textWritten = true
                        store.write(current.textFile, PageTextFile.encode(pageText))
                    }
                    val lines = pageText.orEmpty().flatMap { page -> page?.lines.orEmpty().map { it.text } }
                    val record = current.copy(
                        pageFiles = finalFiles,
                        pdfFile = newPdf,
                        searchText = if (pageText != null) FieldExtractor.searchableText(lines) else current.searchText,
                        pdfHasText = pdfOptions.method == PdfMethod.SEARCHABLE && pageText != null,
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
                // Il testo nuovo non corrisponde alle pagine rimaste: meglio
                // chiedere di rileggerlo che evidenziare nel posto sbagliato.
                if (textWritten) deleteQuietly(before.textFile)
            }
            work.deleteRecursively()
        }
    }

    /**
     * Completa le modifiche pagine rimaste a metà, una per diario trovato:
     * tiene la versione citata dai metadati e cancella l'altra. Un documento
     * i cui metadati non si leggono non si tocca, e nemmeno uno con una
     * modifica ancora in corso in questo processo. Toglie anche le copie in
     * chiaro rimaste da una modifica interrotta.
     *
     * @return quanti diari sono stati chiusi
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
                // Se ora non si legge, si riprova al prossimo avvio; se si legge ma
                // è rovinato non servirà mai più: si toglie, con il testo, che
                // potrebbe essere già quello nuovo.
                val bytes = runCatching { store.read(name) }.getOrNull() ?: continue
                val journal = EditJournal.decode(bytes)
                if (journal == null) {
                    logProblem("page edit journal unreadable, discarded")
                    deleteQuietly("$id.text.enc")
                    if (runCatching { store.delete(name) }.getOrDefault(false)) closed++
                    continue
                }
                val read = runCatchingCancellable { readRecord(id) }
                if (read.isFailure) continue
                val record = read.getOrNull()
                if (record == null) {
                    // Documento eliminato: restano solo i file nuovi, senza riferimenti.
                    deleteQuietly(journal.newFiles)
                } else {
                    when (journal.recovery(record.pageFiles + listOfNotNull(record.pdfFile))) {
                        Recovery.KEEP_NEW_DELETE_OLD -> deleteQuietly(journal.oldFiles)
                        Recovery.KEEP_OLD_DELETE_NEW -> {
                            deleteQuietly(journal.newFiles)
                            // Il testo potrebbe essere già quello nuovo: meglio
                            // chiedere di rileggerlo che evidenziare nel posto sbagliato.
                            deleteQuietly(record.textFile)
                        }
                    }
                }
                if (runCatching { store.delete(name) }.getOrDefault(false)) closed++
            }
            closed
        }
    }

    /** Una pagina salvata, decifrata in memoria così com'è, o null se manca o non si legge. */
    suspend fun pageBytes(record: DocumentRecord, index: Int): ByteArray? = withContext(Dispatchers.IO) {
        val name = record.pageFiles.getOrNull(index) ?: return@withContext null
        runCatching { store.read(name) }.getOrNull()
    }

    /**
     * Applica a un documento salvato il testo appena riletto dalle sue pagine.
     *
     * Il PDF si rifà con le impostazioni attuali, perché è il modo per avere il
     * testo selezionabile in un documento salvato senza. Con il metodo classico
     * il PDF non ha testo e resta quello che c'era.
     *
     * Il tipo di documento si aggiorna solo se il testo non era mai stato letto.
     *
     * @return il documento aggiornato, o null se nel frattempo è stato
     *   eliminato o le sue pagine sono cambiate
     */
    suspend fun applyReading(
        id: String,
        pageText: List<PageText?>,
        searchText: String,
        kind: DocKind?,
        pdfOptions: PdfOptions,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        val before = processLock.withLock { readRecord(id) } ?: return@withContext null
        // Il PDF si prepara fuori dal lock, che resta libero per il resto
        // dell'archivio; se intanto le pagine cambiano, sotto il lock si rinuncia.
        val pdf = if (pdfOptions.method == PdfMethod.SEARCHABLE) {
            SearchablePdfBuilder.build(
                pages = before.pageFiles.map { name -> { runCatching { store.read(name) }.getOrNull() } },
                scanMode = before.scanMode,
                fitMode = before.fitMode,
                text = pageText,
                hideCardNumbers = pdfOptions.hideCardNumbers,
                title = fileTitle(before.title),
                language = localized().resources.configuration.locales.get(0)?.toLanguageTag(),
            ) ?: throw IOException("PDF not generated")
        } else {
            null
        }
        processLock.withLock {
            val current = readRecord(id) ?: return@withLock null
            if (current.pageFiles != before.pageFiles) return@withLock null
            val pdfFile = current.pdfFile ?: "$id.pdf.enc"
            if (pdf != null) store.write(pdfFile, pdf)
            store.write(current.textFile, PageTextFile.encode(pageText))
            val updated = current.copy(
                pdfFile = if (pdf != null) pdfFile else current.pdfFile,
                pdfHasText = if (pdf != null) true else current.pdfHasText,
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
     * Il PDF delle pagine, con il metodo scelto nelle impostazioni.
     *
     * Le modalità a due facciate compongono un A4 in scala reale con entrambi
     * i metodi, senza ripiego sul PDF a pagine: un PDF a due pagine
     * sembrerebbe giusto e nasconderebbe l'errore.
     *
     * @return i byte del PDF, o null se nessuna pagina è leggibile
     */
    private suspend fun buildPdf(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        pageText: List<PageText?>?,
        options: PdfOptions,
        title: String,
    ): ByteArray? = when (options.method) {
        PdfMethod.SEARCHABLE -> SearchablePdfBuilder.build(
            context = context,
            pageUris = pageUris,
            scanMode = scanMode,
            fitMode = fitMode,
            text = pageText,
            hideCardNumbers = options.hideCardNumbers,
            title = fileTitle(title),
            language = localized().resources.configuration.locales.get(0)?.toLanguageTag(),
        )
        PdfMethod.CLASSIC -> {
            val format = scanMode.format
            if (format != null) A4Composer.build(context, pageUris, format, fitMode)
            else PdfBuilder.build(context, pageUris)
        }
    }

    /**
     * PDF di una scansione non ancora salvata, pronto da condividere. Non tocca
     * l'archivio. La copia in chiaro sta in cacheDir/condivisi: vedi
     * [clearShareCache] per quando sparisce.
     */
    suspend fun pdfForSharing(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        fileName: String,
        pageText: List<PageText?>? = null,
        pdfOptions: PdfOptions = PdfOptions(),
    ): Uri? = withContext(Dispatchers.IO) {
        val bytes = buildPdf(pageUris, scanMode, fitMode, pageText, pdfOptions, fileName)
            ?: return@withContext null
        runCatching {
            val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
            val out = File(dir, "${fileTitle(fileName)}.pdf")
            out.writeBytes(bytes)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
        }.getOrNull()
    }

    /** PDF di un documento in archivio, decifrato nella stessa cartella temporanea dell'altra forma. */
    suspend fun pdfForSharing(record: DocumentRecord): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        runCatching {
            val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
            // Il destinatario vede il nome del file: il titolo, non l'UUID.
            val out = File(dir, "${fileTitle(record.title)}.pdf")
            out.writeBytes(store.read(pdfName))
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
        }.onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /** Cancella [names] dall'archivio, ignorando i file che mancano o non si cancellano. */
    private fun deleteQuietly(names: Iterable<String>) = names.forEach { deleteQuietly(it) }

    private fun deleteQuietly(name: String) {
        runCatching { store.delete(name) }
    }

    /**
     * Cancella i PDF in chiaro preparati per condividere o aprire con
     * un'altra app. Quando chiamarla lo decide l'Activity.
     */
    fun clearShareCache() {
        File(context.cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() }
    }
}