package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.searchText
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Unico punto di accesso all'archivio per il resto dell'app. Qui ci sono i documenti;
 * cartelle, modifica delle pagine e PDF da esportare hanno una classe a testa.
 *
 * @param localized Context nella lingua scelta nell'app (vedi [ArchiveFiles.strings])
 */
class DocumentRepository(
    private val context: Context,
    localized: () -> Context = { context },
) {

    private val files = ArchiveFiles(context, localized)

    val folders = FolderStore(files)
    val pageEdits = PageEdits(context, files)
    val pdf = PdfExporter(context, files)

    companion object {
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
        files.lock.withLock {
            val stored = folders.read()
            val archive = files.loadArchive()
            Library(folders.withMissing(stored, archive.records), archive)
        }
    }

    /** Documenti, cestino e file illeggibili, riletti da disco. */
    suspend fun loadArchive(): ArchiveContents = files.loadArchive()

    /** Il testo letto di ogni pagina, con le posizioni. Null se il file manca o non si legge. */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = files.pageTexts(record)

    /** Il titolo ripulito, con un numero se nella cartella è già usato. */
    suspend fun uniqueTitle(title: String, folderId: String): String = files.uniqueTitle(title, folderId)

    /**
     * Cancella i metadati illeggibili e gli altri file degli stessi documenti,
     * trovati dal prefisso dell'id. Restituisce quanti file ha cancellato.
     */
    suspend fun purgeUnreadable(metaFiles: List<String>): Int = files.lock.withLock {
        withContext(Dispatchers.IO) {
            var removed = 0
            val all = files.store.list()
            for (meta in metaFiles) {
                val id = meta.removeSuffix(ArchiveFiles.META_SUFFIX)
                all.filter { it.startsWith("$id.") }.forEach {
                    if (files.store.delete(it)) removed++
                }
            }
            removed
        }
    }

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
        scanMode: ScanMode = ScanMode.DOCUMENT,
        fitMode: FitMode = FitMode.TRUE_SCALE,
        pageText: List<PageText?>? = null,
        textRead: Boolean = true,
    ): DocumentRecord = withContext(Dispatchers.IO) {
        val pdfBytes = files.buildPdf(pageUris, scanMode, fitMode, pageText, title)
            ?: throw IOException(files.strings().getString(R.string.save_error_pages))
        val id = UUID.randomUUID().toString()
        val written = mutableListOf<String>()
        try {
            val pageFiles = pageUris.mapIndexed { index, uri ->
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException(files.strings().getString(R.string.save_error_pages))
                val name = "$id.p$index.enc"
                files.store.write(name, bytes)
                written += name
                name
            }

            val pdfFile = DocumentRecord.pdfFileOf(id)
            files.store.write(pdfFile, pdfBytes)
            written += pdfFile

            if (pageText != null) {
                val textFile = DocumentRecord.textFileOf(id)
                files.store.write(textFile, PageTextFile.encode(pageText))
                written += textFile
            }

            // Il nome si sceglie sotto lock, subito prima dei metadati, così due
            // salvataggi ravvicinati non prendono lo stesso nome. Pagine e PDF
            // sono la parte lenta e si scrivono prima, fuori dal lock.
            files.lock.withLock {
                val now = System.currentTimeMillis()
                val record = DocumentRecord(
                    id = id,
                    title = files.uniqueTitle(title, folderId),
                    folderId = folderId,
                    createdAtEpochMs = now,
                    pageFiles = pageFiles,
                    pdfFile = pdfFile,
                    searchText = searchText,
                    scanMode = scanMode,
                    fitMode = fitMode,
                    textRead = textRead,
                    modifiedAtEpochMs = now,
                    pdfHasText = pageText != null,
                )
                files.writeRecord(record)
                record
            }
        } catch (e: Exception) {
            files.deleteQuietly(written)
            throw e
        }
    }

    /** Rinomina un documento. Null se nel frattempo è stato eliminato. */
    suspend fun renameRecord(id: String, newTitle: String): DocumentRecord? = files.lock.withLock {
        val current = files.readRecord(id) ?: return@withLock null
        val updated = current.copy(
            title = files.uniqueTitle(newTitle, current.folderId, exceptId = id),
            modifiedAtEpochMs = System.currentTimeMillis(),
        )
        files.writeRecord(updated)
        updated
    }

    /** Sposta dei documenti in un'altra cartella. Restituisce quelli spostati davvero. */
    suspend fun moveRecords(ids: Collection<String>, folderId: String): List<DocumentRecord> = files.lock.withLock {
        val taken = ArchiveRules.takenTitles(files.records(), folderId).toMutableSet()
        ids.mapNotNull { id ->
            val current = files.readRecord(id)
            if (current == null || current.deletedAtEpochMs != null || current.folderId == folderId) return@mapNotNull null
            val title = ArchiveRules.uniqueTitle(files.fileTitle(current.title), taken)
            taken += title.lowercase()
            current.copy(folderId = folderId, title = title, modifiedAtEpochMs = System.currentTimeMillis())
                .also { files.writeRecord(it) }
        }
    }

    /**
     * Mette dei documenti nel cestino: cambia solo la data di eliminazione nei
     * metadati. Restituisce quanti ne ha spostati.
     */
    suspend fun trashRecords(ids: Collection<String>): Int = files.lock.withLock {
        val now = System.currentTimeMillis()
        ids.count { id ->
            runCatchingCancellable {
                val current = files.readRecord(id)
                if (current != null && current.deletedAtEpochMs == null) files.writeRecord(current.copy(deletedAtEpochMs = now))
                current != null
            }.getOrDefault(false)
        }
    }

    /**
     * Rimette un documento nella sua cartella, o in "Da ordinare" se non c'è più.
     * Null se il documento non è nel cestino.
     */
    suspend fun restoreRecord(id: String): DocumentRecord? = files.lock.withLock {
        val current = files.readRecord(id)
        if (current?.deletedAtEpochMs == null) return@withLock null
        val folderId = current.folderId.takeIf { wanted -> folders.read().folders.any { it.id == wanted } }
            ?: FolderStore.UNSORTED_ID
        val restored = current.copy(
            folderId = folderId,
            title = files.uniqueTitle(current.title, folderId),
            deletedAtEpochMs = null,
        )
        files.writeRecord(restored)
        restored
    }

    /**
     * Cancella per sempre documenti che sono nel cestino. Uno ripristinato nel
     * frattempo resta dov'è.
     */
    suspend fun deleteForever(ids: Collection<String>): Int = files.lock.withLock {
        ids.count { id ->
            val current = runCatchingCancellable { files.readRecord(id) }.getOrNull()
            current?.deletedAtEpochMs != null && deleteFiles(current)
        }
    }

    suspend fun purgeExpiredTrash(nowMs: Long = System.currentTimeMillis()): Int {
        val expired = files.loadArchive().trash.filter { record ->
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
        files.deleteQuietly(record.metaFile)
        val gone = !files.store.exists(record.metaFile)
        if (gone) {
            files.deleteQuietly(record.pageFiles + listOfNotNull(record.pdfFile, record.textFile, "${record.id}${ArchiveFiles.JOURNAL_SUFFIX}"))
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
            runCatching { Images.decodeSampled(files.store.read(name), reqWidth) }.getOrNull()
        }

    /** Dimensione del PDF cifrato, 64 byte più di quello vero. Null se manca. */
    suspend fun pdfSize(record: DocumentRecord): Long? = withContext(Dispatchers.IO) {
        record.pdfFile?.let(files.store::size)
    }

    /** I byte di una pagina, decifrata in memoria. Null se manca o non si legge. */
    suspend fun pageBytes(record: DocumentRecord, index: Int): ByteArray? = withContext(Dispatchers.IO) {
        val name = record.pageFiles.getOrNull(index) ?: return@withContext null
        runCatching { files.store.read(name) }.getOrNull()
    }

    /**
     * Applica a un documento il testo appena riletto e rifà il PDF, così il testo
     * si può selezionare. Null se nel frattempo è stato eliminato o le pagine sono
     * cambiate.
     */
    suspend fun applyReading(
        id: String,
        pageText: List<PageText?>,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        val before = files.lock.withLock { files.readRecord(id) } ?: return@withContext null
        // Il PDF si prepara fuori dal lock, che resta libero per il resto
        // dell'archivio. Se nel frattempo le pagine cambiano, sotto il lock si
        // rinuncia.
        val pdf = SearchablePdfBuilder.build(
            pages = before.pageFiles.map { name -> { runCatching { files.store.read(name) }.getOrNull() } },
            scanMode = before.scanMode,
            fitMode = before.fitMode,
            text = pageText,
            title = files.fileTitle(before.title),
            language = files.pdfLanguage(),
        ) ?: throw IOException("PDF not generated")
        files.lock.withLock {
            val current = files.readRecord(id) ?: return@withLock null
            if (current.pageFiles != before.pageFiles) return@withLock null
            val pdfFile = current.pdfFile ?: DocumentRecord.pdfFileOf(id)
            files.store.write(pdfFile, pdf)
            files.store.write(current.textFile, PageTextFile.encode(pageText))
            val updated = current.copy(
                pdfFile = pdfFile,
                pdfHasText = true,
                modifiedAtEpochMs = System.currentTimeMillis(),
                searchText = pageText.searchText(),
                textRead = true,
            )
            files.writeRecord(updated)
            updated
        }
    }

}
