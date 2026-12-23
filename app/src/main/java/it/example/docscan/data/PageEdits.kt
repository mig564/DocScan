package it.example.docscan.data

import android.content.Context
import android.net.Uri
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.searchText
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Salva le modifiche alle pagine di un documento e chiude quelle rimaste a metà. */
class PageEdits(private val context: Context, private val files: ArchiveFiles) {

    private companion object {
        /** Cartella nella cache con le pagine in chiaro, solo durante una modifica. */
        const val EDIT_DIR = "modifica-pagine"

        /**
         * Documenti con una modifica in corso in questo processo. Se un'altra
         * Activity parte e lancia il recupero, il loro diario non va scambiato per
         * quello di una modifica interrotta.
         */
        val editsInProgress: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }

    /**
     * Applica una modifica delle pagine. Il documento resta com'era finché non si
     * scrivono i metadati nuovi: se l'app si ferma a metà, un diario cifrato
     * ([EditJournal]) permette a [recover] di chiudere il lavoro.
     *
     * Le pagine si scrivono sempre in file nuovi, mai sopra quelle esistenti, e si
     * rilegge solo il testo delle pagine nuove o ruotate.
     *
     * @return null se nel frattempo il documento è stato eliminato o cambiato, o se
     *   è già in corso un'altra modifica
     */
    suspend fun apply(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
    ): DocumentRecord? = withContext(Dispatchers.IO) {
        require(entries.isNotEmpty()) { "no pages" }
        if (!editsInProgress.add(id)) return@withContext null
        try {
            writeEdit(id, entries, readText)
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
    private suspend fun writeEdit(
        id: String,
        entries: List<PageEntry>,
        readText: suspend (ByteArray) -> PageText?,
    ): DocumentRecord? {
        val before = files.lock.withLock { files.readRecord(id) } ?: return null
        val oldText = if (before.textRead) files.pageTexts(before) else null
        val readAll = before.textRead && oldText == null
        val plan = PageEditPlan.of(before, entries, System.currentTimeMillis(), readAll)
        val journalFile = "$id${ArchiveFiles.JOURNAL_SUFFIX}"

        // Copie in chiaro delle pagine finali, solo per comporre il PDF.
        val work = File(context.cacheDir, "$EDIT_DIR/$id").apply { deleteRecursively(); mkdirs() }
        var committed = false
        var textWritten = false
        try {
            files.store.write(journalFile, EditJournal(id, plan.newFiles, plan.oldFiles).encode())
            val pages = writePages(before, entries, plan, oldText, readText, work)
            val pdf = files.buildPdf(pages.uris, before.scanMode, before.fitMode, pages.text, before.title)
                ?: throw IOException("PDF not generated")
            files.store.write(plan.newPdf, pdf)

            // Da qui il lavoro non si interrompe. Se i metadati fossero scritti
            // senza aggiornare committed, il finally cancellerebbe proprio i
            // file nuovi.
            return withContext(NonCancellable) {
                files.lock.withLock {
                    val current = files.readRecord(id)
                    if (current == null || !sameDocument(before, current)) return@withLock null
                    // Se il diario o un file nuovo sono spariti, il recupero ha già
                    // chiuso questa modifica: i metadati non devono puntare a file assenti.
                    if ((plan.newFiles + journalFile).any { !files.store.exists(it) }) return@withLock null
                    if (pages.text != null) {
                        textWritten = true
                        files.store.write(current.textFile, PageTextFile.encode(pages.text))
                    }
                    val record = current.copy(
                        pageFiles = plan.finalFiles,
                        pdfFile = plan.newPdf,
                        searchText = pages.text?.searchText() ?: current.searchText,
                        pdfHasText = pages.text != null,
                        modifiedAtEpochMs = System.currentTimeMillis(),
                    )
                    files.writeRecord(record)
                    committed = true
                    files.deleteQuietly(plan.oldFiles)
                    files.deleteQuietly(journalFile)
                    record
                }
            }
        } finally {
            if (!committed) {
                files.deleteQuietly(plan.newFiles)
                files.deleteQuietly(journalFile)
                // Il testo nuovo non corrisponde alle pagine rimaste. Si cancella,
                // così l'app chiede di rileggerlo invece di evidenziare nel posto
                // sbagliato.
                if (textWritten) files.deleteQuietly(before.textFile)
            }
            work.deleteRecursively()
        }
    }

    /**
     * Le pagine finali, pronte per comporre il PDF.
     *
     * @property text testo di ogni pagina; null se il documento non ha la lettura
     */
    private class EditedPages(val uris: List<Uri>, val text: List<PageText?>?)

    /** Scrive in archivio le pagine nuove o ruotate e mette in [work] una copia in chiaro di tutte. */
    private suspend fun writePages(
        before: DocumentRecord,
        entries: List<PageEntry>,
        plan: PageEditPlan,
        oldText: List<PageText?>?,
        readText: suspend (ByteArray) -> PageText?,
        work: File,
    ): EditedPages {
        val texts = ArrayList<PageText?>(entries.size)
        val uris = entries.mapIndexed { i, entry ->
            val plain = when (entry) {
                is PageEntry.Existing -> files.store.read(entry.file)
                is PageEntry.Fresh -> File(entry.path).readBytes()
            }
            val bytes = Images.rotateJpeg(plain, entry.quarterTurns)
            if (plan.finalFiles[i] !in before.pageFiles) files.store.write(plan.finalFiles[i], bytes)
            if (before.textRead) {
                // Pagina intatta: il testo letto resta valido, come la sua posizione.
                val source = plan.textSource[i]
                texts += if (source != null) oldText?.getOrNull(source) else readText(bytes)
            }
            File(work, "p$i.jpg").apply { writeBytes(bytes) }.let(Uri::fromFile)
        }
        return EditedPages(uris, texts.takeIf { before.textRead })
    }

    /** Falso se nel frattempo il documento è stato eliminato, cambiato o riletto. */
    private fun sameDocument(before: DocumentRecord, current: DocumentRecord): Boolean =
        current.deletedAtEpochMs == null &&
            current.pageFiles == before.pageFiles &&
            current.textRead == before.textRead

    /**
     * Chiude le modifiche pagine rimaste a metà, una per ogni diario trovato: tiene
     * i file citati dai metadati e cancella gli altri. Non tocca i documenti con i
     * metadati illeggibili né quelli con una modifica ancora in corso.
     */
    suspend fun recover(): Int = files.lock.withLock {
        withContext(Dispatchers.IO) {
            File(context.cacheDir, EDIT_DIR).listFiles()
                ?.filter { it.name !in editsInProgress }
                ?.forEach { it.deleteRecursively() }
            var closed = 0
            for (name in files.store.list().filter { it.endsWith(ArchiveFiles.JOURNAL_SUFFIX) }) {
                val id = name.removeSuffix(ArchiveFiles.JOURNAL_SUFFIX)
                if (id in editsInProgress) continue
                // Un diario che ora non si decifra si riprova al prossimo avvio.
                // Uno che si decifra ma è rovinato non servirà più: si cancella
                // insieme al testo, che potrebbe essere già quello nuovo.
                val bytes = runCatching { files.store.read(name) }.getOrNull() ?: continue
                val journal = EditJournal.decode(bytes)
                if (journal == null) {
                    logProblem("page edit journal unreadable, discarded")
                    files.deleteQuietly(DocumentRecord.textFileOf(id))
                    if (runCatching { files.store.delete(name) }.getOrDefault(false)) closed++
                    continue
                }
                val read = runCatchingCancellable { files.readRecord(id) }
                if (read.isFailure) continue
                val record = read.getOrNull()
                if (record == null) {
                    // Il documento è stato eliminato: restano solo i file nuovi, che nessuno cita.
                    files.deleteQuietly(journal.newFiles)
                } else {
                    when (journal.recovery(record.pageFiles + listOfNotNull(record.pdfFile))) {
                        Recovery.KEEP_NEW_DELETE_OLD -> files.deleteQuietly(journal.oldFiles)
                        Recovery.KEEP_OLD_DELETE_NEW -> {
                            files.deleteQuietly(journal.newFiles)
                            // Il testo potrebbe essere già quello nuovo. Si cancella,
                            // così l'app chiede di rileggerlo.
                            files.deleteQuietly(record.textFile)
                        }
                    }
                }
                if (runCatching { files.store.delete(name) }.getOrDefault(false)) closed++
            }
            closed
        }
    }
}
