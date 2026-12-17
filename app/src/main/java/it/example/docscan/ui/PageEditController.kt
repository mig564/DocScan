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

    private fun update(transform: PageEditUi.() -> PageEditUi) =
        ctx.state.update { s -> s.copy(pageEdit = s.pageEdit?.transform()) }

    private fun edit(transform: PageEditState.() -> PageEditState) =
        update { if (saving) this else copy(edit = edit.transform()) }

    /** Apre la modifica; non mentre se ne sta leggendo il testo, che rifà lo stesso PDF. */
    fun start(record: DocumentRecord) = ctx.state.update {
        when {
            record.pageFiles.isEmpty() -> it
            it.library.readingTextOf == record.id -> it.copy(toast = strings.get(R.string.reading_text))
            else -> it.copy(screen = Screen.PAGE_EDIT, pageEdit = PageEditUi(record, PageEditState.of(record)))
        }
    }

    /** Miniatura di una pagina della griglia, già salvata o appena scattata. */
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

    fun toggle(index: Int) = edit { toggle(index) }

    fun rotate() = edit { rotateSelected() }

    fun move(delta: Int) = edit { moveSelected(delta) }

    fun moveTo(from: Int, to: Int) = edit { moveTo(from, to) }

    /** Elimina le selezionate; se sono tutte, spiega come si toglie tutto. */
    fun delete() {
        val current = ui ?: return
        val pages = current.edit
        if (current.saving || !pages.canDelete) {
            // Fuori dal salvataggio, qui canDelete è falso solo perché sono selezionate tutte.
            if (!pages.isCard && pages.selected.isNotEmpty()) ctx.toast(strings.get(R.string.msg_cannot_delete_all))
            return
        }
        val removed = pages.entries.filterIndexed { i, _ -> i in pages.selected }
        edit { removeSelected() }
        deleteFresh(removed)
    }

    fun requestAdd() = update { if (saving || edit.isCard) this else copy(scanRequest = PageScanRequest.Add) }

    fun requestRetake() = update {
        val index = edit.selected.singleOrNull()
        if (saving || index == null) this else copy(scanRequest = PageScanRequest.Retake(index, edit.entries[index]))
    }

    /** L'Activity ha aperto lo scanner per la richiesta in corso. */
    fun consumeScanRequest(): PageScanRequest? {
        val request = ui?.scanRequest
        update { copy(scanRequest = null) }
        return request
    }

    /**
     * Pagine restituite dallo scanner per [request]. Una pagina rifatta
     * sostituisce quella richiesta, con la prima pagina scattata; se era già
     * nuova, il suo file si cancella. Durante il salvataggio, o se al suo
     * posto ora c'è un'altra pagina, la scansione si scarta.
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
            // Pagine il cui testo andava letto e non si è letto: si dice quante.
            var missing = 0
            val updated = runCatchingCancellable {
                repo.applyPageEdit(
                    id = current.record.id,
                    entries = current.edit.entries,
                    readText = { bytes -> readJpegText(ocr, bytes).also { if (it == null) missing++ } },
                    pdfOptions = ctx.state.value.settings.pdfOptions,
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
                    // null: eliminato, cambiato o già in modifica altrove nel
                    // frattempo; non c'è più nulla da modificare e si torna alla libreria.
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

    /** X o indietro: con modifiche in sospeso si chiede prima. */
    fun close() {
        val current = ui ?: return
        when {
            current.saving -> Unit
            current.edit.isDirty -> update { copy(confirmDiscard = true) }
            else -> closeTo(current.record)
        }
    }

    fun cancelDiscard() = update { copy(confirmDiscard = false) }

    fun discard() {
        val current = ui ?: return
        deleteFresh(current.edit.entries)
        closeTo(current.record)
    }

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
        /** Larghezza delle miniature: tre per riga bastano a riconoscere la pagina. */
        const val THUMB_WIDTH = 360
    }
}
