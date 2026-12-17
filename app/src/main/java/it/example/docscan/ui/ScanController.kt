package it.example.docscan.ui

import android.content.Context
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.ScanCache
import it.example.docscan.data.ScanMode
import it.example.docscan.data.Timing
import it.example.docscan.data.runCatchingCancellable
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.Ocr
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

/** Pagine per sessione dello scanner nelle modalità a una facciata. */
private const val DOCUMENT_PAGE_LIMIT = 10

/**
 * Sessione di scansione: modalità, pagine in revisione, lettura OCR,
 * condivisione e salvataggio.
 *
 * Le pagine restituite dallo scanner sono JPEG in chiaro nella cache dell'app:
 * vengono cancellate appena la scansione è salvata cifrata, scartata o
 * ridotta di una pagina.
 */
class ScanController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val appContext: Context,
    private val ocr: Ocr,
    private val scanCache: ScanCache,
    /** Dimentica la cartella predefinita, quando non è più raggiungibile. */
    private val forgetDefaultFolder: () -> Unit,
) {

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val scan get() = ctx.state.value.scan

    /** Lettura OCR in corso: una sola alla volta. */
    private var ocrJob: Job? = null

    /**
     * Pagine da cancellare quando finisce la condivisione in corso, che le sta
     * ancora leggendo. Toccata solo dal thread principale.
     */
    private val deferredDeletes = mutableListOf<File>()

    /** Cancella le pagine rimaste da sessioni perse. Da chiamare all'avvio. */
    fun sweepStalePages() {
        ctx.scope.launch(Dispatchers.IO) { scanCache.sweepStale(STALE_SCAN_MS) }
    }

    /** Cancella subito le pagine della sessione in corso. Per la chiusura del ViewModel. */
    fun deletePagesNow() {
        scanCache.delete(localFiles(scan.pending?.pageUris.orEmpty()) + deferredDeletes)
    }

    // ---------------------------------------------------------------- Modalità

    fun openScanModes() = ctx.updateScan { copy(showModes = true) }

    fun closeScanModes() = ctx.updateScan { copy(showModes = false) }

    fun setScanMode(mode: ScanMode) = ctx.updateScan { copy(mode = mode) }

    /** Testo del pulsante: nelle modalità a due facciate dice quale si acquisisce. */
    fun scanButtonLabel(): String = strings.get(
        when {
            !scan.mode.isTwoSided -> R.string.scan
            scan.pending?.pageUris.isNullOrEmpty() -> R.string.scan_front
            else -> R.string.scan_back
        },
    )

    /** Passo delle modalità a due facciate; null per i documenti, che non ne hanno. */
    fun scanStepLabel(): String? = when {
        !scan.mode.isTwoSided -> null
        scan.pending?.pageUris.isNullOrEmpty() -> strings.get(R.string.step_one_of_two)
        else -> strings.get(R.string.step_two_of_two)
    }

    /**
     * Pagine per sessione dello scanner. Nelle modalità a due facciate è una:
     * fronte e retro si acquisiscono separatamente, ognuno nel suo riquadro.
     */
    fun pageLimitForMode(): Int = if (scan.mode.isTwoSided) 1 else DOCUMENT_PAGE_LIMIT

    // ------------------------------------------------------------- Revisione

    /**
     * Pagine restituite dallo scanner. Si accodano a quelle in revisione e
     * l'OCR riparte sull'insieme, perché la MRZ o il totale possono stare
     * sulla pagina appena aggiunta.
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
                    pending = (existing ?: PendingScan(readText = s.settings.readText)).copy(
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

    /**
     * Accende o spegne la lettura del testo per la scansione in revisione.
     *
     * Accesa, legge il testo e propone nome e tipo di documento. Spenta, ferma
     * una lettura in corso e toglie quello che era già stato letto, così il
     * documento si salva senza testo come se la lettura non ci fosse mai stata.
     */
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

    fun setFileName(name: String) = ctx.updateScan {
        copy(pending = pending?.copy(fileName = name, fileNameEdited = true))
    }

    /**
     * Adattamento dell'immagine sul foglio A4, per le modalità a due facciate.
     * Il PDF si compone al salvataggio, quindi si può cambiare fino ad allora.
     */
    fun setFitMode(mode: FitMode) = ctx.updateScan { copy(pending = pending?.copy(fitMode = mode)) }

    /**
     * Toglie una pagina e rilegge le rimanenti, così nome proposto, tipo e
     * testo non vengono da una pagina che non c'è più. L'ultima pagina scarta la scansione.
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

    /**
     * Butta la scansione in revisione, con le sue pagine. Durante il
     * salvataggio non fa nulla: il salvataggio sta ancora leggendo le pagine.
     */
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
     * Legge le pagine in revisione, se la lettura del testo è accesa.
     *
     * Annulla la lettura precedente. Il risultato aggiorna testo, posizioni e
     * tipo, e solo se le pagine sono ancora quelle lette; il nome lo propone
     * solo se l'utente non l'ha scritto e nessuna lettura l'ha già proposto.
     * Se non si legge nessuna pagina lo si dice: senza avviso sembrerebbe una
     * pagina senza testo, e il documento finirebbe in archivio senza testo
     * per la ricerca.
     */
    private fun analyzePending() {
        val pages = scan.pending?.pageUris ?: return
        ocrJob?.cancel()
        val readText = scan.pending?.readText ?: return
        if (!readText) {
            // Niente da leggere: la revisione è subito pronta, con il nome predefinito.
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
            // Righe, non testo appiattito: l'estrattore si orienta con le etichette sulla stessa riga.
            val read = Timing.measure("--- lettura testo (OCR) di ${pages.size} pagine") {
                withContext(Dispatchers.Default) { ocr.readAllLines(appContext, pages) }
            }
            // Serve a nome proposto, tipo di documento e testo per la ricerca,
            // con i numeri di carta mascherati.
            val result = Timing.measure("estrazione campi") { FieldExtractor.extract(read.lines) }
            ctx.updateScan {
                val current = pending
                when {
                    current == null -> copy(reading = false)
                    // Pagine cambiate: un'altra lettura è già partita.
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

    // ---------------------------------------------------------- Condivisione

    /**
     * Condivide la scansione senza salvarla: genera solo il PDF e resta in
     * revisione. Se nel frattempo la scansione è stata scartata, il selettore
     * di condivisione non si apre.
     */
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
                    pdfOptions = ctx.state.value.settings.pdfOptions,
                )
            } finally {
                ctx.updateScan { copy(sharing = false) }
                flushDeferredDeletes()
            }
            ctx.state.update {
                if (it.scan.pending == null) it
                else it.copy(
                    pendingShareUri = uri?.toString(),
                    toast = if (uri == null) strings.get(R.string.msg_pdf_failed) else it.toast,
                )
            }
        }
    }

    // ----------------------------------------------------------- Salvataggio

    fun openExport() = ctx.updateScan { copy(exportStage = ExportStage.DESTINATIONS) }

    fun closeExport() = ctx.updateScan { copy(exportStage = ExportStage.CLOSED) }

    fun showFolderPicker() = ctx.updateScan { copy(exportStage = ExportStage.FOLDERS) }

    fun backToDestinations() = ctx.updateScan { copy(exportStage = ExportStage.DESTINATIONS) }

    /** Salva nell'archivio cifrato, nella cartella scelta. */
    fun saveToFolder(folder: Folder) = savePending(folder.id) { record ->
        val res = strings.resources
        strings.get(R.string.msg_saved_in, folderName(res, folder), record.pageLabel(res))
    }

    /**
     * Prepara l'esportazione con il selettore di sistema. Il nome proposto è
     * quello che il documento avrà in archivio, già ripulito e numerato. Se
     * intanto la scansione è stata scartata o il pannello chiuso, il selettore
     * non si apre.
     */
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

    /**
     * Salva in archivio e copia il PDF dove l'utente ha scelto col selettore.
     * Il selettore ha già creato il file: se il salvataggio fallisce, quel file
     * vuoto si toglie.
     */
    fun onExternalDestinationChosen(destination: Uri) = savePending(
        folderId = unsortedFolderId(),
        onSaveFailed = { repo.discardIfEmpty(destination) },
    ) { record ->
        if (repo.exportPdfTo(record, destination)) {
            strings.get(R.string.msg_exported, record.pageLabel(strings.resources))
        } else {
            strings.get(R.string.msg_export_failed)
        }
    }

    /**
     * Salva in archivio e copia il PDF nella cartella fissa delle impostazioni.
     * Il file prende il nome del documento in archivio.
     *
     * Se il permesso sulla cartella non c'è più, prima di salvare: la cartella
     * si dimentica e si apre il selettore, così l'utente sceglie dove mettere
     * questo documento e i prossimi. Se la cartella si perde durante la copia,
     * il documento resta in archivio e la cartella si dimentica lo stesso.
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

    /** Vero se l'app ha ancora il permesso persistente di scrivere in [treeUri]. */
    private fun canWriteTo(treeUri: Uri): Boolean =
        appContext.contentResolver.persistedUriPermissions.any { it.uri == treeUri && it.isWritePermission }

    /**
     * Salva la scansione in revisione nella cartella [folderId], poi esegue
     * [afterSave] (per esempio una copia esterna) e chiude la sessione aprendo
     * il documento salvato con il messaggio restituito da [afterSave]. Se il
     * salvataggio fallisce, la revisione resta aperta ed esegue [onSaveFailed].
     */
    private fun savePending(
        folderId: String,
        onSaveFailed: suspend () -> Unit = {},
        afterSave: suspend (DocumentRecord) -> String,
    ) {
        val pending = scan.pending ?: return
        ctx.scope.launch {
            val totalStart = System.nanoTime()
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
                    pdfOptions = ctx.state.value.settings.pdfOptions,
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
            // Il documento è già in archivio: se il passo successivo fallisce,
            // lo si dice senza perdere il salvataggio.
            Timing.log("salvataggio in archivio: ${Timing.ms(totalStart)} ms")
            val message = Timing.measure("passo dopo il salvataggio (copia esterna, se c'è)") {
                runCatchingCancellable { afterSave(record) }
                    .getOrElse { strings.get(R.string.msg_export_failed) }
            }
            deletePages(pending.pageUris)
            Timing.measure("libreria ricaricata") { library.reloadRecords() }
            Timing.log("TOTALE dal tocco al documento aperto: ${Timing.ms(totalStart)} ms")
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

    /** Cartella dei documenti esportati fuori dall'archivio: "Da ordinare". */
    private fun unsortedFolderId(): String {
        val folders = ctx.state.value.library.folders
        return folders.firstOrNull { it.id == DocumentRepository.FOLDER_UNSORTED }?.id
            ?: folders.firstOrNull()?.id
            ?: DocumentRepository.FOLDER_UNSORTED
    }

    // ------------------------------------------------- Pagine in chiaro

    /** Cancella le pagine dello scanner; durante una condivisione aspetta che finisca. */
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

    /** I file locali dietro le Uri `file://`; le altre Uri non sono dell'app e si ignorano. */
    private fun localFiles(uris: List<Uri>): List<File> =
        uris.mapNotNull { uri -> uri.takeIf { it.scheme == "file" }?.path?.let(::File) }
}
