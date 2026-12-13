package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import it.example.docscan.R
import it.example.docscan.ocr.FieldExtractor
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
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
 *   folders.enc.illeggibile-{ms}  elenco cartelle messo da parte perché illeggibile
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

        /** Larghezza delle pagine mostrate a schermo: più o meno quella di un telefono. */
        const val PAGE_DISPLAY_WIDTH = 1200
    }

    // ------------------------------------------------------------- Cartelle

    /**
     * Elenco delle cartelle, in ordine. Al primo avvio crea quelle predefinite.
     *
     * Non fallisce mai, perché senza cartelle l'app non saprebbe dove salvare.
     * Se il file non si legge lo ricostruisce ([readFolders]). Se un documento
     * punta a una cartella che nell'elenco non c'è, la ricrea con un nome
     * provvisorio, così nessun documento resta senza mensola.
     */
    suspend fun folders(): List<Folder> = processLock.withLock {
        val read = readFolders()
        if (!read.writable) return@withLock read.folders
        val repaired = ArchiveRules.withMissingFolders(read.folders, records().map { it.folderId }, ::recoveredName)
        if (repaired !== read.folders) runCatchingCancellable { writeFolders(repaired) }
        repaired
    }

    /**
     * Elenco delle cartelle come si legge ora.
     *
     * @property writable falso se l'elenco è ricostruito e il file su disco non
     *   va sovrascritto: vedi [readFolders]
     */
    private class FolderList(val folders: List<Folder>, val writable: Boolean)

    /**
     * Corpo di [folders], per chi ha già il lock. Può scrivere: primo avvio e recupero.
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
                json.decodeFromString<List<Folder>>(String(store.read(FOLDERS_FILE)))
            }.getOrNull()
            if (stored != null) return@withContext FolderList(stored.sortedBy { it.order }, writable = true)
        }
        val archive = loadArchive()
        val rebuilt = ArchiveRules.recoverFolders(archive.records.map { it.folderId }, ::recoveredName)
        val safe = archive.unreadable.isEmpty() &&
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
     * Il PDF si genera dalle pagine attuali; se non si riesce a generarlo il
     * salvataggio fallisce, perché un documento che non si può condividere né
     * esportare sembrerebbe salvato bene. Il titolo passa da [uniqueTitle]: il
     * nome effettivo è quello del record restituito.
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
        // Le modalità a due facciate compongono un A4 in scala reale, senza
        // ripiego su PdfBuilder: un PDF a due pagine sembrerebbe giusto e
        // nasconderebbe l'errore.
        val format = scanMode.format
        val pdfBytes = if (format != null) {
            A4Composer.build(context, pageUris, format, fitMode)
        } else {
            PdfBuilder.build(context, pageUris)
        } ?: throw IOException("PDF not generated")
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

            val pdfFile = "$id.pdf.enc"
            store.write(pdfFile, pdfBytes)
            written += pdfFile

            // Il nome si sceglie sotto lock, subito prima dei metadati, così due
            // salvataggi ravvicinati non prendono lo stesso nome. Pagine e PDF,
            // la parte lenta, si scrivono prima e fuori dal lock.
            processLock.withLock {
                val record = DocumentRecord(
                    id = id,
                    title = uniqueTitle(title, folderId),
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
                writeRecord(record)
                record
            }
        } catch (e: Exception) {
            written.forEach { runCatching { store.delete(it) } }
            throw e
        }
    }

    /** Riscrive i metadati. Le pagine e il PDF restano quelli. Richiede il lock. */
    private suspend fun writeRecord(record: DocumentRecord) = withContext(Dispatchers.IO) {
        store.write(record.metaFile, json.encodeToString(record).toByteArray())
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
     * Modifica un documento partendo da com'è su disco, con lettura e
     * scrittura sotto lo stesso lock: due modifiche ravvicinate si applicano
     * una dopo l'altra, senza che la seconda cancelli la prima.
     *
     * @param transform la modifica; se restituisce il documento invariato non si scrive nulla
     * @return il documento aggiornato, o null se non c'è stato nulla da cambiare
     *   (documento eliminato nel frattempo, o modifica già senza effetto)
     * @throws Exception se il documento non si legge o non si riesce a scriverlo
     */
    suspend fun editRecord(id: String, transform: (DocumentRecord) -> DocumentRecord): DocumentRecord? =
        processLock.withLock {
            val current = readRecord(id) ?: return@withLock null
            val updated = transform(current)
            if (updated == current) return@withLock null
            writeRecord(updated)
            updated
        }

    /**
     * Rinomina un documento, numerando il nome se nella sua cartella è già usato.
     *
     * @return il documento aggiornato, o null se nel frattempo è stato eliminato
     */
    suspend fun renameRecord(id: String, newTitle: String): DocumentRecord? = processLock.withLock {
        val current = readRecord(id) ?: return@withLock null
        val updated = current.copy(title = uniqueTitle(newTitle, current.folderId, exceptId = id))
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
            runCatching { store.delete(record.metaFile) }
            val gone = !store.exists(record.metaFile)
            if (gone) (record.pageFiles + listOfNotNull(record.pdfFile)).forEach { runCatching { store.delete(it) } }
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
     * PDF di una scansione non ancora salvata, pronto da condividere. Non tocca
     * l'archivio. La copia in chiaro sta in cacheDir/condivisi e sparisce al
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

    /** PDF di un documento in archivio, decifrato nella stessa cartella temporanea dell'altra forma. */
    suspend fun pdfForSharing(record: DocumentRecord): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        runCatching {
            val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
            // Il destinatario vede il nome del file: il titolo, non l'UUID.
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