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

    // ------------------------------------------------------------- Cartelle

    /** Cartelle e documenti letti nello stesso momento. */
    data class Library(val folders: List<Folder>, val archive: ArchiveContents)

    /**
     * Cartelle e documenti con una sola lettura dell'archivio. Serve all'avvio:
     * decifrare tutti i metadati due volte di seguito raddoppierebbe l'attesa.
     *
     * Le cartelle arrivano in ordine, e al primo avvio si creano le
     * predefinite. La funzione non fallisce mai, perché senza cartelle l'app
     * non saprebbe dove salvare: se il file non si legge, [readFolders] lo
     * ricostruisce. Se un documento punta a una cartella assente dall'elenco,
     * la cartella si ricrea con un nome provvisorio e il documento non resta
     * senza mensola. Il lock copre tutto il lavoro, così nessuno sposta
     * documenti fra la lettura e il controllo.
     *
     * Gira tutta su un thread in sottofondo senza tornare su quello
     * principale fra un passo e l'altro. All'avvio il thread principale sta
     * costruendo la prima schermata, e ogni ritorno lo rallenterebbe.
     *
     * @return le cartelle in ordine e il contenuto dell'archivio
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
     * Elenco delle cartelle, da chiamare con il lock già preso. A differenza di
     * [library] non ricrea le cartelle mancanti. Scrive su disco solo al primo
     * avvio o quando ricostruisce l'elenco.
     *
     * Se il file manca o non si legge, l'elenco si ricostruisce dalle cartelle
     * predefinite e da quelle a cui puntano i documenti. Si salva solo se è
     * completo e il file illeggibile è stato messo da parte. Se alcuni
     * documenti non si leggono (il Keystore può non rispondere per qualche
     * istante), l'elenco ricostruito perderebbe le loro cartelle: in quel caso
     * resta in memoria e il file su disco non si tocca, così la prossima
     * lettura può riprovare.
     *
     * @return l'elenco in ordine, e se si può sovrascrivere il file su disco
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
     * @return le cartelle in ordine
     * @throws IOException se l'elenco è ricostruito ma non salvato, perché
     *   salvarne una modifica sostituirebbe il file illeggibile con un elenco
     *   incompleto
     */
    private suspend fun writableFolders(): List<Folder> {
        val read = readFolders()
        if (!read.writable) throw IOException("$FOLDERS_FILE unreadable, folder changes refused")
        return read.folders
    }

    /**
     * Nome provvisorio della n-esima cartella ricreata.
     *
     * @param n numero progressivo, da 1
     */
    private fun recoveredName(n: Int): String = localized().getString(R.string.folder_recovered, n)

    /** Salva l'elenco rinumerando le posizioni. Richiede il lock. */
    private suspend fun writeFolders(folders: List<Folder>) = withContext(Dispatchers.IO) {
        val normalized = folders.mapIndexed { i, f -> f.copy(order = i) }
        store.write(FOLDERS_FILE, json.encodeToString(normalized).toByteArray())
    }

    /**
     * Vero se una cartella diversa da [exceptId] mostra già questo nome, anche se
     * tradotto.
     */
    private fun nameTaken(name: String, folders: List<Folder>, exceptId: String? = null): Boolean =
        ArchiveRules.folderNameTaken(name, folders, exceptId, ::displayName)

    /** Nome da mostrare: quello tradotto per una cartella predefinita, quello dell'utente per le altre. */
    fun displayName(folder: Folder): String =
        folderNameRes(folder.nameKey)?.let { localized().getString(it) } ?: folder.name

    /**
     * Crea una cartella in fondo all'elenco.
     *
     * @return l'elenco aggiornato, o null se il nome è vuoto o già in uso
     * @throws IOException se l'elenco su disco non si legge
     */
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
     * questo non si può eliminare. Come in [moveRecords], i documenti spostati
     * ricevono un nome unico nella cartella d'arrivo.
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
     * Rinomina una cartella lasciandola nella sua posizione.
     *
     * @return null se il nome è vuoto o già usato da un'altra cartella
     */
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

    /**
     * Sposta una cartella di una posizione. Se è già in cima o in fondo, non
     * cambia nulla.
     *
     * @param delta -1 per salire di un posto, 1 per scendere
     * @return l'elenco nel nuovo ordine
     */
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

    /**
     * Legge tutto l'archivio, separando documenti, cestino e file rotti.
     *
     * @return i documenti dal più recente, il cestino dall'ultimo eliminato e i
     *   nomi dei file che non si leggono
     */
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
     * Cancella i metadati illeggibili e gli altri file dello stesso documento.
     * Quei file si trovano dal prefisso dell'id, perché l'elenco che li
     * nominava è proprio nei metadati che non si leggono.
     *
     * @param metaFiles i file di metadati da togliere, da
     *   [ArchiveContents.unreadable]
     * @return quanti file sono stati cancellati, comprese pagine e PDF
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
     * Un titolo non ancora usato nella cartella: "Bolletta", poi "Bolletta (2)"
     * e così via.
     *
     * Su disco ogni documento ha un UUID, ma a schermo due righe con lo stesso
     * nome non si distinguono. Il confronto ignora maiuscole e spazi ai bordi,
     * e in cartelle diverse lo stesso nome è ammesso. Il titolo passa prima da
     * [fileTitle].
     *
     * @param exceptId documento da non considerare: quello che si sta rinominando
     * @return il titolo ripulito, con il numero se serve
     */
    suspend fun uniqueTitle(title: String, folderId: String, exceptId: String? = null): String =
        withContext(Dispatchers.IO) {
            ArchiveRules.uniqueTitle(fileTitle(title), ArchiveRules.takenTitles(records(), folderId, exceptId))
        }

    /**
     * Titolo usabile come nome di file: i caratteri vietati si sostituiscono e,
     * se non resta niente, si usa il nome di ripiego.
     *
     * @return un titolo mai vuoto
     */
    private fun fileTitle(raw: String): String =
        ArchiveRules.cleanTitle(raw)
            .ifBlank { localized().getString(R.string.scan_default_name) }

    /**
     * Salva pagine, PDF e metadati tutti insieme. Se qualcosa fallisce a metà,
     * cancella ciò che ha già scritto, così non restano file senza metadati.
     *
     * Il PDF si genera dalle pagine con [buildPdf]. Se non si genera, o se una
     * pagina non si legge, il salvataggio fallisce: un documento incompleto
     * sembrerebbe salvato bene. Il titolo passa da [uniqueTitle],
     * quindi il nome definitivo è quello del record restituito.
     *
     * @param pageText il testo di ogni pagina con le posizioni, per il testo
     *   selezionabile del PDF; null se non è stato letto
     * @param title nome scelto dall'utente
     * @param searchText testo letto, per la ricerca nell'archivio
     * @param textRead falso se la lettura del testo era spenta
     * @return i metadati del documento salvato
     * @throws IOException se una pagina non si legge, il PDF non si genera o un
     *   file non si scrive. Per i primi due casi il messaggio è già tradotto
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
        pdfMethod: PdfMethod,
        textRead: Boolean = true,
    ): DocumentRecord = withContext(Dispatchers.IO) {
        val pdfBytes = buildPdf(pageUris, scanMode, fitMode, pageText, pdfMethod, title)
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
                    pdfHasText = pdfMethod == PdfMethod.SEARCHABLE && pageText != null,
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
     * Sposta dei documenti in un'altra cartella, numerando i nomi che lì sono
     * già usati. Quelli che ci sono già restano come sono.
     *
     * @return i documenti spostati, senza quelli eliminati nel frattempo
     */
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

    // -------------------------------------------------------------- Cestino

    /**
     * Mette dei documenti nel cestino. I file restano cifrati dove sono: cambia
     * solo la data di eliminazione nei metadati.
     *
     * @return quanti documenti sono finiti nel cestino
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
     * Rimette un documento nella sua cartella, o in "Da ordinare" se la cartella
     * non c'è più. Se il nome nel frattempo è stato usato, lo numera.
     *
     * @return il documento ripristinato, o null se non è nel cestino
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
     * Cancella per sempre dei documenti che sono nel cestino. Uno ripristinato
     * nel frattempo resta dov'è.
     *
     * @return quanti documenti sono stati cancellati
     */
    suspend fun deleteForever(ids: Collection<String>): Int = processLock.withLock {
        ids.count { id ->
            val current = runCatchingCancellable { readRecord(id) }.getOrNull()
            current?.deletedAtEpochMs != null && deleteFiles(current)
        }
    }

    /**
     * Cancella per sempre i documenti rimasti nel cestino più di
     * [ArchiveRules.TRASH_DAYS] giorni.
     *
     * @return quanti documenti sono stati cancellati
     */
    suspend fun purgeExpiredTrash(nowMs: Long = System.currentTimeMillis()): Int {
        val expired = loadArchive().trash.filter { record ->
            record.deletedAtEpochMs?.let { ArchiveRules.trashExpired(it, nowMs) } == true
        }
        return if (expired.isEmpty()) 0 else deleteForever(expired.map { it.id })
    }

    /**
     * Cancella i file di un documento: prima i metadati, poi pagine e PDF.
     * Richiede il lock.
     *
     * Con quest'ordine un errore non lascia in elenco un documento a metà. Se
     * i metadati non si cancellano, il resto non si tocca. Se si cancellano,
     * il documento sparisce, e una pagina rimasta per errore è solo un file
     * cifrato a cui niente rimanda.
     *
     * @return false se i metadati sono ancora su disco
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
     * Decifra una pagina in un Bitmap in memoria, senza file temporanei in
     * chiaro. Per questo l'archivio tiene anche i JPEG delle pagine:
     * PdfRenderer vuole un file su cui spostarsi, e obbligherebbe a scrivere
     * su disco il PDF decifrato.
     *
     * La pagina si riduce a [reqWidth]: a piena risoluzione occupa 40-50 MB,
     * e il dettaglio ne tiene in memoria più d'una.
     *
     * @param index posizione della pagina, da 0
     * @param reqWidth larghezza voluta, in pixel
     * @return l'immagine, o null se la pagina non esiste o non si legge
     */
    suspend fun pageBitmap(record: DocumentRecord, index: Int, reqWidth: Int = PAGE_DISPLAY_WIDTH): Bitmap? =
        withContext(Dispatchers.IO) {
            val name = record.pageFiles.getOrNull(index) ?: return@withContext null
            runCatching { Images.decodeSampled(store.read(name), reqWidth) }.getOrNull()
        }

    /**
     * Scrive il PDF decifrato sulla Uri che l'utente ha scelto con il selettore
     * di sistema (SAF), senza bisogno di permessi runtime.
     *
     * Il PDF si decifra prima di aprire la destinazione. Se manca o non si
     * legge, la destinazione non si apre e si cancella solo se è vuota, cioè se
     * è il file appena creato dal selettore; un file dell'utente scelto per
     * sovrascriverlo resta com'era. Se invece la scrittura si interrompe, il
     * file è già stato troncato e si cancella: un PDF rotto sembrerebbe
     * un'esportazione riuscita.
     *
     * @return vero se il PDF è stato scritto per intero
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

    /** Esito di [exportPdfToTree]. */
    sealed interface TreeExport {
        /** Copia riuscita; [uri] è il file creato. */
        data class Written(val uri: Uri) : TreeExport

        /** La cartella non è più raggiungibile perché il permesso è stato revocato o la cartella eliminata. */
        data object FolderLost : TreeExport

        /** Ogni altro errore, per esempio PDF mancante o illeggibile, spazio esaurito, scrittura interrotta. */
        data object Failed : TreeExport
    }

    /**
     * Scrive il PDF nella cartella predefinita.
     *
     * Usa DocumentsContract direttamente perché serve una sola operazione e
     * la libreria documentfile sarebbe di troppo. Il PDF si decifra prima di
     * creare il file, così se non si legge nella cartella dell'utente non
     * compare niente.
     *
     * @param treeUri la cartella scelta dall'utente nelle impostazioni
     * @param fileName nome del file, con l'estensione; se esiste già lo cambia il
     *   provider
     * @return l'esito, che distingue una cartella persa da ogni altro errore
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

    /**
     * Il testo letto di ogni pagina, con le posizioni delle righe. Null se il
     * file manca (documento non letto, o da rileggere dopo una modifica
     * interrotta) o non si legge.
     *
     * @return una voce per pagina, null dove la lettura non è riuscita
     */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = withContext(Dispatchers.IO) {
        if (!store.exists(record.textFile)) return@withContext null
        runCatching { store.read(record.textFile) }.getOrNull()?.let(PageTextFile::decode)
    }

    /**
     * Dimensione del PDF cifrato, che supera quella del PDF vero di 64 byte.
     *
     * @return la dimensione in byte, o null se il PDF manca
     */
    suspend fun pdfSize(record: DocumentRecord): Long? = withContext(Dispatchers.IO) {
        record.pdfFile?.let(store::size)
    }

    // ------------------------------------------------------ Modifica pagine

    /**
     * Applica una modifica delle pagine: aggiunte, tolte, ruotate, riordinate
     * o rifatte. Il documento resta com'era finché non si scrivono i metadati
     * nuovi. Se l'app si ferma a metà, un diario cifrato ([EditJournal])
     * permette a [recoverPageEdits] di chiudere il lavoro.
     *
     * Le pagine si scrivono sempre in file nuovi, mai sopra quelle esistenti.
     * Se il testo era stato letto, si rilegge solo quello delle pagine nuove o
     * ruotate; se il file con le posizioni manca, si rileggono tutte.
     *
     * @param readText legge il testo di una pagina JPEG
     * @return il documento aggiornato, o null se nel frattempo è stato
     *   eliminato, cambiato o riletto, o se è già in corso un'altra modifica
     *   dello stesso documento
     * @throws Exception se pagine, PDF o metadati non si scrivono. Pagine e PDF
     *   restano com'erano; il testo con le posizioni, se era già stato
     *   riscritto, si cancella e va riletto
     */
    suspend fun applyPageEdit(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
        pdfMethod: PdfMethod,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        require(entries.isNotEmpty()) { "no pages" }
        if (!editsInProgress.add(id)) return@withContext null
        try {
            applyPageEditLocked(id, entries, readText, pdfMethod)
        } finally {
            editsInProgress.remove(id)
        }
    }

    /**
     * Corpo di [applyPageEdit], con il documento già segnato come in modifica.
     *
     * Procede in quest'ordine: scrive il diario, le pagine nuove e il PDF; poi,
     * sotto lock, controlla che il documento sia ancora quello di partenza e
     * scrive testo e metadati; infine cancella i file sostituiti. Se qualcosa va
     * storto prima dei metadati, cancella i file nuovi.
     *
     * @return come [applyPageEdit]
     */
    private suspend fun applyPageEditLocked(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
        pdfMethod: PdfMethod,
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
            val pdf = buildPdf(workUris, before.scanMode, before.fitMode, pageText, pdfMethod, before.title)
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
                        pdfHasText = pdfMethod == PdfMethod.SEARCHABLE && pageText != null,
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
     * Chiude le modifiche pagine rimaste a metà, una per ogni diario trovato:
     * tiene i file citati dai metadati e cancella gli altri. Non tocca i
     * documenti con i metadati illeggibili né quelli con una modifica ancora
     * in corso in questo processo. Cancella anche le copie in chiaro rimaste
     * da una modifica interrotta.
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

    /**
     * Una pagina salvata, decifrata in memoria così com'è, o null se manca o non
     * si legge.
     *
     * @param index posizione della pagina, da 0
     * @return i byte del JPEG
     */
    suspend fun pageBytes(record: DocumentRecord, index: Int): ByteArray? = withContext(Dispatchers.IO) {
        val name = record.pageFiles.getOrNull(index) ?: return@withContext null
        runCatching { store.read(name) }.getOrNull()
    }

    /**
     * Applica a un documento salvato il testo appena riletto dalle sue pagine.
     *
     * Con il metodo SEARCHABLE il PDF si rifà, perché è l'unico modo per dare
     * il testo selezionabile a un documento salvato senza. Con il metodo
     * classico il PDF non ha testo e resta com'è.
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
        pdfMethod: PdfMethod,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        val before = processLock.withLock { readRecord(id) } ?: return@withContext null
        // Il PDF si prepara fuori dal lock, che resta libero per il resto
        // dell'archivio. Se nel frattempo le pagine cambiano, sotto il lock si
        // rinuncia.
        val pdf = if (pdfMethod == PdfMethod.SEARCHABLE) {
            SearchablePdfBuilder.build(
                pages = before.pageFiles.map { name -> { runCatching { store.read(name) }.getOrNull() } },
                scanMode = before.scanMode,
                fitMode = before.fitMode,
                text = pageText,
                title = fileTitle(before.title),
                language = pdfLanguage(),
            ) ?: throw IOException("PDF not generated")
        } else {
            null
        }
        processLock.withLock {
            val current = readRecord(id) ?: return@withLock null
            if (current.pageFiles != before.pageFiles) return@withLock null
            val pdfFile = current.pdfFile ?: DocumentRecord.pdfFileOf(id)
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
     * i metodi. Se la composizione fallisce non si ripiega su un PDF a due
     * pagine, che sembrerebbe giusto e nasconderebbe l'errore.
     *
     * @return i byte del PDF, o null se una pagina non si legge o il PDF non si
     *   genera
     */
    private suspend fun buildPdf(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        pageText: List<PageText?>?,
        method: PdfMethod,
        title: String,
    ): ByteArray? = when (method) {
        PdfMethod.SEARCHABLE -> SearchablePdfBuilder.build(
            context = context,
            pageUris = pageUris,
            scanMode = scanMode,
            fitMode = fitMode,
            text = pageText,
            title = fileTitle(title),
            language = pdfLanguage(),
        )
        PdfMethod.CLASSIC -> {
            val format = scanMode.format
            if (format != null) A4Composer.build(context, pageUris, format, fitMode)
            else PdfBuilder.build(context, pageUris)
        }
    }

    /**
     * PDF di una scansione non ancora salvata, pronto da condividere, senza
     * toccare l'archivio. La copia in chiaro va in cacheDir/condivisi e la
     * cancella [clearShareCache].
     *
     * @param fileName nome che vedrà chi riceve il file, senza estensione
     * @return la Uri da passare all'altra app, o null se il PDF non si genera
     */
    suspend fun pdfForSharing(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        fileName: String,
        pageText: List<PageText?>? = null,
        pdfMethod: PdfMethod,
    ): Uri? = withContext(Dispatchers.IO) {
        val bytes = buildPdf(pageUris, scanMode, fitMode, pageText, pdfMethod, fileName)
            ?: return@withContext null
        runCatching { writeShareCopy(fileName, bytes) }
            .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /**
     * PDF di un documento in archivio, decifrato nella stessa cartella
     * temporanea della funzione sopra.
     *
     * @return la Uri da passare all'altra app, o null se il PDF manca o non si
     *   legge
     */
    suspend fun pdfForSharing(record: DocumentRecord): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        runCatching { writeShareCopy(record.title, store.read(pdfName)) }
            .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /**
     * I PDF di più documenti, come [pdfForSharing]. Due documenti con lo stesso
     * nome in cartelle diverse ricevono file con nomi diversi, altrimenti il
     * secondo sostituirebbe il primo.
     *
     * @return le Uri dei PDF pronti; ne mancano se qualche PDF non si legge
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

    /**
     * Scrive la copia in chiaro da passare a un'altra app. Il file prende il
     * nome dal titolo, perché è il nome che vede chi lo riceve.
     *
     * @return la Uri del FileProvider, che l'altra app può aprire
     */
    private fun writeShareCopy(title: String, bytes: ByteArray): Uri {
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        val out = File(dir, "${fileTitle(title)}.pdf")
        out.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
    }

    /**
     * Lingua dichiarata nel PDF con testo: quella dell'interfaccia.
     *
     * @return per esempio "it-IT"
     */
    private fun pdfLanguage(): String? = localized().resources.configuration.locales.get(0)?.toLanguageTag()

    /** Cancella [names] dall'archivio, ignorando i file che mancano o non si cancellano. */
    private fun deleteQuietly(names: Iterable<String>) = names.forEach { deleteQuietly(it) }

    /** Cancella [name] dall'archivio, ignorando gli errori. */
    private fun deleteQuietly(name: String) {
        runCatching { store.delete(name) }
    }

    /**
     * Cancella i PDF in chiaro preparati per condividere o aprire con
     * un'altra app. La chiama l'Activity.
     */
    fun clearShareCache() {
        File(context.cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() }
    }
}