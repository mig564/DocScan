package it.example.docscan.ui

import android.content.Context
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentImporter
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.ScanCache
import it.example.docscan.data.ScanMode
import it.example.docscan.data.runCatchingCancellable
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.Ocr
import it.example.docscan.ocr.allLines
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lunghezza massima dei titoli proposti dall'OCR, più corti di quelli scritti a mano. */
private const val SUGGESTED_TITLE_LENGTH = 60

/** Età oltre la quale una pagina dello scanner rimasta in cache appartiene a una sessione persa. */
private const val STALE_SCAN_MS = 60L * 60 * 1000

private const val DOCUMENT_PAGE_LIMIT = 10

/**
 * Sessione di scansione: pagine in revisione, lettura, condivisione e salvataggio.
 * Le pagine sono in chiaro nella cache e si cancellano appena la scansione è
 * salvata o scartata.
 */
class ScanController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val appContext: Context,
    private val ocr: Ocr,
    private val scanCache: ScanCache,
    private val importer: DocumentImporter,
    private val forgetDefaultFolder: () -> Unit,
    private val prepareThumbnail: suspend (DocumentRecord) -> Unit,
) {

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val scan get() = ctx.state.value.scan

    private var ocrJob: Job? = null

    private var importJob: Job? = null

    /**
     * Pagine da cancellare quando finisce la condivisione in corso, che le sta
     * ancora leggendo. La usa solo il thread principale.
     */
    private val deferredDeletes = mutableListOf<File>()

    fun sweepStalePages() {
        ctx.scope.launch(Dispatchers.IO) { scanCache.sweepStale(STALE_SCAN_MS) }
    }

    fun deletePagesNow() {
        scanCache.delete(localFiles(scan.pending?.pageUris.orEmpty()) + deferredDeletes)
    }

    fun openScanModes() = ctx.updateScan { copy(showModes = true) }

    fun closeScanModes() = ctx.updateScan { copy(showModes = false) }

    fun setScanMode(mode: ScanMode) = ctx.updateScan { copy(mode = mode) }

    fun scanButtonLabel(): String = strings.get(
        when {
            !scan.mode.isTwoSided -> R.string.scan
            scan.pending?.pageUris.isNullOrEmpty() -> R.string.scan_front
            else -> R.string.scan_back
        },
    )

    fun scanStepLabel(): String? = when {
        !scan.mode.isTwoSided -> null
        scan.pending?.pageUris.isNullOrEmpty() -> strings.get(R.string.step_one_of_two)
        else -> strings.get(R.string.step_two_of_two)
    }

    /** Una per le tessere: fronte e retro si acquisiscono separatamente. */
    fun pageLimitForMode(): Int = if (scan.mode.isTwoSided) 1 else DOCUMENT_PAGE_LIMIT

    /** L'importazione vera parte da [startImport], ad app sbloccata. */
    fun requestImport(uris: List<Uri>) = ctx.state.update { it.copy(pendingImport = uris) }

    /**
     * Se c'è già un lavoro aperto i file nuovi non si importano: unirli o
     * sostituirlo lo rovinerebbe senza chiederlo.
     */
    fun startImport() {
        val uris = ctx.state.value.pendingImport
        if (uris.isEmpty()) return
        ctx.state.update { it.copy(pendingImport = emptyList()) }
        if (importBlocked()) return ctx.toast(strings.get(R.string.msg_import_busy))

        ctx.updateScan { copy(importing = true) }
        importJob = ctx.launchSafely(failure = R.string.msg_import_failed) {
            try {
                val result = importer.import(uris)
                if (result.pages.isEmpty()) {
                    return@launchSafely ctx.toast(strings.get(R.string.msg_import_failed))
                }
                openImported(result)
            } finally {
                ctx.updateScan { copy(importing = false) }
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    private fun importBlocked(): Boolean {
        val s = ctx.state.value
        return s.scan.pending != null || s.scan.importing || s.pageEdit != null
    }

    private fun openImported(result: DocumentImporter.Result) {
        ctx.state.update {
            it.copy(
                // Un PDF o una foto è un documento normale, anche se l'ultima
                // scansione era una tessera da comporre su A4.
                scan = it.scan.copy(
                    mode = ScanMode.DOCUMENT,
                    pending = PendingScan(
                        fileName = result.title,
                        fileNameEdited = result.title.isNotBlank(),
                    ),
                ),
                library = it.library.copy(
                    selected = emptySet(),
                    openDoc = null,
                    openFolder = null,
                ),
                dialogs = Dialogs(),
                toast = when {
                    result.skipped > 0 -> strings.plural(R.plurals.msg_import_skipped, result.skipped, result.skipped)
                    result.truncated -> strings.get(R.string.msg_import_truncated, DocumentImporter.MAX_PAGES)
                    else -> it.toast
                },
            )
        }
        onScanned(result.pages)
        selectPage(0)
    }

    /**
     * L'OCR riparte su tutte le pagine, perché la MRZ o il totale possono stare su
     * quella appena aggiunta.
     */
    fun onScanned(newPages: List<Uri>) {
        if (newPages.isEmpty()) return
        ctx.state.update { s ->
            val existing = s.scan.pending
            val pages = existing?.pageUris.orEmpty() + newPages
            s.copy(
                screen = Screen.REVIEW,
                scan = s.scan.copy(
                    showModes = false,
                    pending = (existing ?: PendingScan()).copy(
                        scanMode = s.scan.mode,
                        pageUris = pages,
                        selectedPage = if (existing == null) 0 else pages.lastIndex,
                    ),
                ),
            )
        }
        analyzePending()
    }

    fun selectPage(index: Int) = ctx.updateScan {
        val p = pending
        if (p == null || index !in p.pageUris.indices) this else copy(pending = p.copy(selectedPage = index))
    }

    /** Da spenta ferma una lettura in corso e toglie il testo già letto. */
    fun setReadText(on: Boolean) {
        val pending = scan.pending ?: return
        if (on == pending.readText) return
        if (on) {
            ctx.updateScan { copy(pending = this.pending?.copy(readText = true, analyzed = false)) }
        } else {
            ctx.updateScan {
                copy(
                    pending = this.pending?.copy(
                        readText = false,
                        searchText = "",
                        pageText = emptyList(),
                        pageTextFor = emptyList(),
                    ),
                )
            }
        }
        analyzePending()
    }

    /** Da qui in poi la lettura non propone più il nome. */
    fun setFileName(name: String) = ctx.updateScan {
        copy(pending = pending?.copy(fileName = name, fileNameEdited = true))
    }

    fun setFitMode(mode: FitMode) = ctx.updateScan { copy(pending = pending?.copy(fitMode = mode)) }

    /**
     * Rilegge le pagine rimaste, così nome e testo non vengono da una tolta.
     * Togliere l'ultima scarta la scansione.
     */
    fun removePage(index: Int) {
        val pending = scan.pending ?: return
        val removed = pending.pageUris.getOrNull(index) ?: return
        if (pending.pageUris.size == 1) {
            discardScan()
            return
        }
        ctx.state.update { s ->
            val current = s.scan.pending ?: return@update s
            val i = current.pageUris.indexOf(removed)
            if (i < 0) return@update s
            val remaining = current.pageUris.toMutableList().apply { removeAt(i) }
            s.copy(
                scan = s.scan.copy(
                    pending = current.copy(pageUris = remaining, selectedPage = i.coerceAtMost(remaining.lastIndex)),
                ),
                toast = strings.get(R.string.msg_page_deleted),
            )
        }
        deletePages(listOf(removed))
        analyzePending()
    }

    /** Durante il salvataggio non fa nulla, perché le pagine si stanno ancora leggendo. */
    fun discardScan() {
        if (scan.exportStage == ExportStage.BUSY) return
        ocrJob?.cancel()
        val pending = scan.pending
        ctx.state.update {
            it.copy(
                screen = Screen.LIBRARY,
                scan = it.scan.copy(pending = null, reading = false, exportStage = ExportStage.CLOSED),
            )
        }
        pending?.let { deletePages(it.pageUris) }
    }

    /**
     * Legge le pagine in revisione, annullando la lettura precedente. Il nome si
     * propone solo se l'utente non l'ha scritto. Se nessuna pagina si legge compare
     * un avviso, altrimenti sembrerebbe una scansione senza testo.
     */
    private fun analyzePending() {
        val pages = scan.pending?.pageUris ?: return
        ocrJob?.cancel()
        val readText = scan.pending?.readText ?: return
        if (!readText) {
            // Con la lettura spenta la revisione è subito pronta, con il nome predefinito.
            ctx.updateScan {
                copy(
                    reading = false,
                    pending = pending?.let { current ->
                        current.copy(
                            analyzed = true,
                            fileName = current.fileName.ifBlank { strings.get(R.string.scan_default_name) },
                        )
                    },
                )
            }
            return
        }
        ctx.updateScan { copy(reading = true) }
        ocrJob = ctx.scope.launch {
            val read = withContext(Dispatchers.Default) { ocr.readPages(appContext, pages) }
            val result = FieldExtractor.extract(read.pages.allLines())
            ctx.updateScan {
                val current = pending
                when {
                    current == null -> copy(reading = false)
                    // Le pagine sono cambiate e un'altra lettura è già partita.
                    current.pageUris != pages -> this
                    else -> copy(
                        reading = false,
                        pending = current.copy(
                            pageText = read.pages,
                            pageTextFor = pages,
                            searchText = result.searchableText,
                            kind = result.kind,
                            analyzed = true,
                            fileName = if (current.fileNameEdited || current.fileName.isNotBlank()) {
                                current.fileName
                            } else {
                                suggestedFileName(result.suggestedTitle)
                            },
                        ),
                    )
                }
            }
            if (read.failedPages == pages.size && scan.pending?.pageUris == pages) {
                ctx.toast(strings.get(R.string.msg_ocr_failed))
            }
        }
    }

    private fun suggestedFileName(raw: String): String =
        ArchiveRules.cleanTitle(raw, maxLength = SUGGESTED_TITLE_LENGTH)
            .ifBlank { strings.get(R.string.scan_default_name) }

    /** Se intanto la scansione è stata scartata, il selettore non si apre. */
    fun shareScan() {
        val pending = scan.pending ?: return
        ctx.scope.launch {
            ctx.updateScan { copy(sharing = true) }
            val uri = try {
                repo.pdfForSharing(
                    pageUris = pending.pageUris,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                    fileName = pending.fileName,
                    pageText = pending.textForPdf,
                )
            } finally {
                ctx.updateScan { copy(sharing = false) }
                flushDeferredDeletes()
            }
            ctx.state.update {
                if (it.scan.pending == null) it
                else it.copy(
                    pendingShareUris = listOfNotNull(uri?.toString()),
                    toast = if (uri == null) strings.get(R.string.msg_pdf_failed) else it.toast,
                )
            }
        }
    }

    fun openExport() = ctx.updateScan { copy(exportStage = ExportStage.DESTINATIONS) }

    fun closeExport() = ctx.updateScan { copy(exportStage = ExportStage.CLOSED) }

    fun showFolderPicker() = ctx.updateScan { copy(exportStage = ExportStage.FOLDERS) }

    fun backToDestinations() = ctx.updateScan { copy(exportStage = ExportStage.DESTINATIONS) }

    fun saveToFolder(folder: Folder) = savePending(folder.id) {
        strings.get(R.string.msg_saved_in, folderName(strings.resources, folder))
    }

    /** Il nome proposto è quello che il documento avrà in archivio, già ripulito e numerato. */
    fun requestExternalExport() {
        val pending = scan.pending ?: return
        ctx.launchSafely {
            val title = repo.uniqueTitle(pending.fileName, unsortedFolderId())
            ctx.updateScan {
                if (this.pending == null || exportStage == ExportStage.CLOSED) this
                else copy(pendingExportName = "$title.pdf")
            }
        }
    }

    fun consumeExportName() = ctx.updateScan { copy(pendingExportName = null) }

    /** Il selettore ha già creato il file, che si cancella se il salvataggio fallisce. */
    fun onExternalDestinationChosen(destination: Uri) = savePending(
        folderId = unsortedFolderId(),
        onSaveFailed = { repo.discardIfEmpty(destination) },
    ) { record ->
        if (repo.exportPdfTo(record, destination)) {
            strings.get(R.string.msg_exported)
        } else {
            strings.get(R.string.msg_export_failed)
        }
    }

    /**
     * Se il permesso sulla cartella non c'è più, la cartella si dimentica e si apre
     * il selettore. Se si perde durante la copia, il documento resta in archivio.
     */
    fun exportToDefaultFolder(treeUri: Uri) {
        if (!canWriteTo(treeUri)) {
            forgetDefaultFolder()
            ctx.toast(strings.get(R.string.msg_folder_access_lost))
            requestExternalExport()
            return
        }
        savePending(unsortedFolderId()) { record ->
            val label = ctx.state.value.settings.defaultFolderLabel ?: strings.get(R.string.export_folder)
            when (repo.exportPdfToTree(record, treeUri, "${record.title}.pdf")) {
                is DocumentRepository.TreeExport.Written -> strings.get(R.string.msg_exported_in, label)
                DocumentRepository.TreeExport.FolderLost -> {
                    forgetDefaultFolder()
                    strings.get(R.string.msg_permission_lost)
                }
                DocumentRepository.TreeExport.Failed -> strings.get(R.string.msg_export_failed)
            }
        }
    }

    private fun canWriteTo(treeUri: Uri): Boolean =
        appContext.contentResolver.persistedUriPermissions.any { it.uri == treeUri && it.isWritePermission }

    /**
     * Salva la scansione nella cartella [folderId] e apre il documento con il
     * messaggio di [afterSave]. Se il salvataggio fallisce la revisione resta
     * aperta.
     */
    private fun savePending(
        folderId: String,
        onSaveFailed: suspend () -> Unit = {},
        afterSave: suspend (DocumentRecord) -> String,
    ) {
        val pending = scan.pending ?: return
        ctx.scope.launch {
            ctx.updateScan { copy(exportStage = ExportStage.BUSY) }
            val record = try {
                repo.save(
                    title = pending.fileName,
                    folderId = folderId,
                    pageUris = pending.pageUris,
                    searchText = pending.searchText,
                    kind = pending.kind,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                    pageText = pending.textForPdf,
                    textRead = pending.readText,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ctx.updateScan { copy(exportStage = ExportStage.CLOSED) }
                ctx.toast(strings.get(R.string.msg_save_failed, e.message.orEmpty()))
                runCatchingCancellable { onSaveFailed() }
                return@launch
            }
            // Il documento è già in archivio. Se il passo successivo fallisce,
            // lo si segnala e il salvataggio resta valido.
            val message = runCatchingCancellable { afterSave(record) }
                .getOrElse { strings.get(R.string.msg_export_failed) }
            deletePages(pending.pageUris)
            library.reloadRecords()
            // Il documento si apre subito con la miniatura al posto della pagina,
            // che va ancora decifrata. Se non riesce si vede solo un attimo dopo.
            runCatchingCancellable { prepareThumbnail(record) }
            ctx.state.update {
                it.copy(
                    screen = Screen.DETAIL,
                    scan = it.scan.copy(pending = null, exportStage = ExportStage.CLOSED),
                    library = it.library.copy(openDoc = record),
                    toast = message,
                )
            }
        }
    }

    /** "Da ordinare" o, se manca, la prima cartella. */
    private fun unsortedFolderId(): String {
        val folders = ctx.state.value.library.folders
        return folders.firstOrNull { it.id == DocumentRepository.FOLDER_UNSORTED }?.id
            ?: folders.firstOrNull()?.id
            ?: DocumentRepository.FOLDER_UNSORTED
    }

    /** Se è in corso una condivisione, aspetta che finisca. */
    private fun deletePages(uris: List<Uri>) {
        val files = localFiles(uris)
        if (files.isEmpty()) return
        if (scan.sharing) {
            deferredDeletes += files
            return
        }
        ctx.scope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    private fun flushDeferredDeletes() {
        if (deferredDeletes.isEmpty()) return
        val files = deferredDeletes.toList()
        deferredDeletes.clear()
        ctx.scope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    /** I file locali delle Uri `file://`. Le altre Uri non sono dell'app e si ignorano. */
    private fun localFiles(uris: List<Uri>): List<File> =
        uris.mapNotNull { uri -> uri.takeIf { it.scheme == "file" }?.path?.let(::File) }
}
