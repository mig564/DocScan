package it.example.docscan.ui

import android.graphics.Bitmap
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Images
import it.example.docscan.data.PageEntry
import it.example.docscan.data.ScanCache
import it.example.docscan.data.logProblem
import it.example.docscan.data.runCatchingCancellable
import it.example.docscan.ocr.Ocr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Modifica pagine" del documento aperto: tiene le modifiche in memoria
 * ([PageEditState]) e le scrive tutte insieme con "Fatto".
 *
 * Le pagine scattate durante la modifica restano nella cache dello scanner
 * finché la modifica non finisce o non si scarta, poi si cancellano.
 */
class PageEditController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val ocr: Ocr,
    private val scanCache: ScanCache,
) {
    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val ui: PageEditUi? get() = ctx.state.value.pageEdit

    /**
     * Modifica lo stato della schermata; non fa nulla se la modifica pagine è
     * chiusa.
     */
    private fun update(transform: PageEditUi.() -> PageEditUi) =
        ctx.state.update { s -> s.copy(pageEdit = s.pageEdit?.transform()) }

    /** Modifica le pagine; durante il salvataggio non fa nulla. */
    private fun edit(transform: PageEditState.() -> PageEditState) =
        update { if (saving) this else copy(edit = edit.transform()) }

    /** Apre la modifica, ma non durante la lettura del testo, che riscrive lo stesso PDF. */
    fun start(record: DocumentRecord) = ctx.state.update {
        when {
            record.pageFiles.isEmpty() -> it
            it.library.readingTextOf == record.id -> it.copy(toast = strings.get(R.string.reading_text))
            else -> it.copy(screen = Screen.PAGE_EDIT, pageEdit = PageEditUi(record, PageEditState.of(record)))
        }
    }

    /**
     * Miniatura di una pagina della griglia, già salvata o appena scattata.
     *
     * @return l'immagine ridotta, senza la rotazione ancora da salvare; null se
     *   la pagina non si legge
     */
    suspend fun thumbnail(entry: PageEntry): Bitmap? {
        val record = ui?.record ?: return null
        return when (entry) {
            is PageEntry.Existing -> {
                val index = record.pageFiles.indexOf(entry.file)
                if (index < 0) null else repo.pageBitmap(record, index, THUMB_WIDTH)
            }
            is PageEntry.Fresh -> withContext(Dispatchers.IO) {
                runCatching { Images.decodeSampled(File(entry.path).readBytes(), THUMB_WIDTH) }.getOrNull()
            }
        }
    }

    /** Seleziona la pagina [index], o toglie la selezione. */
    fun toggle(index: Int) = edit { toggle(index) }

    /** Ruota le pagine selezionate di un quarto di giro in senso orario. */
    fun rotate() = edit { rotateSelected() }

    /**
     * Sposta le pagine selezionate di un posto: indietro con [delta] negativo,
     * avanti con [delta] positivo.
     */
    fun move(delta: Int) = edit { moveSelected(delta) }

    /** Porta la pagina [from] in posizione [to], dopo un trascinamento. */
    fun moveTo(from: Int, to: Int) = edit { moveTo(from, to) }

    /** Elimina le pagine selezionate. Se sono tutte, spiega come si elimina il documento. */
    fun delete() {
        val current = ui ?: return
        val pages = current.edit
        if (current.saving || !pages.canDelete) {
            // Se non si sta salvando, canDelete è falso solo quando sono selezionate tutte.
            if (!pages.isCard && pages.selected.isNotEmpty()) ctx.toast(strings.get(R.string.msg_cannot_delete_all))
            return
        }
        val removed = pages.entries.filterIndexed { i, _ -> i in pages.selected }
        edit { removeSelected() }
        deleteFresh(removed)
    }

    /**
     * Chiede all'Activity di aprire lo scanner per aggiungere pagine in fondo.
     * Per le carte non fa nulla.
     */
    fun requestAdd() = update { if (saving || edit.isCard) this else copy(scanRequest = PageScanRequest.Add) }

    /**
     * Chiede all'Activity di aprire lo scanner per rifare la pagina selezionata,
     * che deve essere una sola.
     */
    fun requestRetake() = update {
        val index = edit.selected.singleOrNull()
        if (saving || index == null) this else copy(scanRequest = PageScanRequest.Retake(index, edit.entries[index]))
    }

    /**
     * Consegna all'Activity la richiesta di aprire lo scanner e la toglie dallo
     * stato, così non si ripete.
     *
     * @return la richiesta, o null se non ce n'è una
     */
    fun consumeScanRequest(): PageScanRequest? {
        val request = ui?.scanRequest
        update { copy(scanRequest = null) }
        return request
    }

    /**
     * Pagine restituite dallo scanner per [request]. Per una pagina da
     * rifare si usa la prima pagina scattata; se la pagina sostituita era già
     * nuova, il suo file si cancella. La scansione si scarta durante il
     * salvataggio, o se in quella posizione adesso c'è un'altra pagina.
     */
    fun onScanned(request: PageScanRequest, uris: List<Uri>) {
        val paths = uris.mapNotNull { uri -> uri.takeIf { it.scheme == "file" }?.path }
        if (paths.isEmpty()) return
        when (request) {
            PageScanRequest.Add -> edit { append(paths) }
            is PageScanRequest.Retake -> {
                val current = ui ?: return
                val replaced = current.edit.entries.getOrNull(request.index)
                if (current.saving || replaced != request.target) {
                    deleteFresh(paths.map { PageEntry.Fresh(it) })
                    return
                }
                edit { replace(request.index, paths.first()) }
                deleteFresh(listOf(request.target))
                deleteFresh(paths.drop(1).map { PageEntry.Fresh(it) })
            }
        }
    }

    /** "Fatto": senza modifiche si chiude, altrimenti si scrive tutto. */
    fun done() {
        val current = ui ?: return
        if (current.saving) return
        if (!current.edit.isDirty) {
            closeTo(current.record)
            return
        }
        update { copy(saving = true) }
        ctx.scope.launch {
            // Si segnala quante pagine andavano lette e non si sono lette.
            var missing = 0
            val updated = runCatchingCancellable {
                repo.applyPageEdit(
                    id = current.record.id,
                    entries = current.edit.entries,
                    readText = { bytes -> readJpegText(ocr, bytes).also { if (it == null) missing++ } },
                    pdfMethod = ctx.state.value.settings.pdfMethod,
                )
            }.getOrElse { error ->
                logProblem("page edit not saved", error)
                update { copy(saving = false) }
                ctx.toast(strings.get(R.string.msg_pages_not_saved))
                return@launch
            }
            deleteFresh(current.edit.entries)
            library.reloadRecords()
            ctx.state.update {
                it.copy(
                    // null vuol dire che nel frattempo il documento è stato eliminato,
                    // cambiato o aperto in un'altra modifica: si torna alla libreria.
                    screen = if (updated != null) Screen.DETAIL else Screen.LIBRARY,
                    pageEdit = null,
                    library = it.library.copy(openDoc = updated),
                    toast = when {
                        updated == null -> strings.get(R.string.msg_pages_not_saved)
                        missing > 0 -> strings.plural(R.plurals.msg_text_missing_pages, missing, missing)
                        else -> strings.get(R.string.msg_pages_saved)
                    },
                )
            }
        }
    }

    /** X o tasto indietro. Se ci sono modifiche non salvate, prima si chiede conferma. */
    fun close() {
        val current = ui ?: return
        when {
            current.saving -> Unit
            current.edit.isDirty -> update { copy(confirmDiscard = true) }
            else -> closeTo(current.record)
        }
    }

    /** Chiude la conferma e torna alla modifica. */
    fun cancelDiscard() = update { copy(confirmDiscard = false) }

    /**
     * Scarta le modifiche, cancella le pagine appena scattate e torna al
     * documento.
     */
    fun discard() {
        val current = ui ?: return
        deleteFresh(current.edit.entries)
        closeTo(current.record)
    }

    /** Chiude la modifica e mostra [record]. */
    private fun closeTo(record: DocumentRecord) = ctx.state.update {
        it.copy(screen = Screen.DETAIL, pageEdit = null, library = it.library.copy(openDoc = record))
    }

    /** Cancella dalla cache dello scanner i file delle pagine nuove tra [entries]. */
    private fun deleteFresh(entries: List<PageEntry>) {
        val files = entries.filterIsInstance<PageEntry.Fresh>().map { File(it.path) }
        if (files.isEmpty()) return
        ctx.scope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    private companion object {
        /** Larghezza delle miniature, pensata per tre per riga, quanto basta a riconoscere la pagina. */
        const val THUMB_WIDTH = 360
    }
}
