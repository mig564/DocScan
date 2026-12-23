package it.example.docscan.data

import android.content.Context
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.ocr.PageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
 * Lettura e scrittura dei file dell'archivio. È la base comune di
 * [DocumentRepository], [FolderStore], [PageEdits] e [PdfExporter].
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
 * @property strings Context nella lingua scelta nell'app, per i testi composti qui: i
 *   nomi delle cartelle e quello di ripiego dei documenti. Il Context
 *   dell'applicazione usa la lingua del telefono, che può essere un'altra.
 */
class ArchiveFiles(private val context: Context, val strings: () -> Context) {

    val store = SecureStore(context)

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Mette in fila ogni lettura, modifica e scrittura di cartelle e metadati, così
     * due operazioni ravvicinate non si sovrappongono.
     *
     * Non è rientrante: lo prendono le funzioni pubbliche delle classi che usano
     * l'archivio. Quelle di questa classe non lo prendono mai, perché vengono
     * chiamate anche con il lock già preso.
     */
    val lock: Mutex get() = processLock

    companion object {
        // Nomi scritti su disco. Restano in italiano perché sono già dentro gli
        // archivi degli utenti.
        const val META_SUFFIX = ".meta.enc"
        const val JOURNAL_SUFFIX = ".modifica.enc"

        /** Uno per processo, perché due Activity hanno due repository ma un solo archivio su disco. */
        private val processLock = Mutex()
    }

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
     * Il documento come è adesso su disco, o null se non c'è più. Richiede il lock.
     *
     * Se il file c'è ma non si legge, solleva un'eccezione invece di
     * restituire null: il documento esiste ancora, e chi lo stava modificando
     * deve poterlo dire all'utente.
     */
    suspend fun readRecord(id: String): DocumentRecord? = withContext(Dispatchers.IO) {
        val name = "$id$META_SUFFIX"
        if (!store.exists(name)) return@withContext null
        json.decodeFromString<DocumentRecord>(String(store.read(name)))
    }

    /** Riscrive i metadati senza toccare pagine e PDF. Richiede il lock. */
    suspend fun writeRecord(record: DocumentRecord) = withContext(Dispatchers.IO) {
        store.write(record.metaFile, json.encodeToString(record).toByteArray())
        Unit
    }

    /** Il testo letto di ogni pagina, con le posizioni. Null se il file manca o non si legge. */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = withContext(Dispatchers.IO) {
        if (!store.exists(record.textFile)) return@withContext null
        runCatching { store.read(record.textFile) }.getOrNull()?.let(PageTextFile::decode)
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
    fun fileTitle(raw: String): String =
        ArchiveRules.cleanTitle(raw)
            .ifBlank { strings().getString(R.string.scan_default_name) }

    /**
     * Il PDF delle pagine, o null se una non si legge o il PDF non si genera.
     */
    suspend fun buildPdf(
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

    /** Lingua dichiarata nel PDF, per esempio "it-IT". */
    fun pdfLanguage(): String? = strings().resources.configuration.locales.get(0)?.toLanguageTag()

    fun deleteQuietly(names: Iterable<String>) = names.forEach { deleteQuietly(it) }

    fun deleteQuietly(name: String) {
        runCatching { store.delete(name) }
    }
}
