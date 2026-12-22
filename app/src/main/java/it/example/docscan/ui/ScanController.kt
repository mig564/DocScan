package it.example.docscan.ui

import android.content.Context
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.DocumentImporter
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

/** Pagine per sessione dello scanner nelle modalità a una facciata. */
private const val DOCUMENT_PAGE_LIMIT = 10

/**
 * Sessione di scansione: modalità, pagine in revisione, lettura OCR,
 * condivisione e salvataggio.
 *
 * Lo scanner restituisce le pagine come JPEG in chiaro nella cache dell'app.
 * Si cancellano appena la scansione è salvata cifrata o scartata, e una per
 * una quando l'utente le toglie.
 */
class ScanController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val appContext: Context,
    private val ocr: Ocr,
    private val scanCache: ScanCache,
    private val importer: DocumentImporter,
    /** Dimentica la cartella predefinita quando non è più raggiungibile. */
    private val forgetDefaultFolder: () -> Unit,
) {

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val scan get() = ctx.state.value.scan

    /** Lettura OCR in corso. Ce n'è al massimo una alla volta. */
    private var ocrJob: Job? = null

    /** Importazione in corso. Ce n'è al massimo una alla volta. */
    private var importJob: Job? = null

    /**
     * Pagine da cancellare quando finisce la condivisione in corso, che le sta
     * ancora leggendo. La usa solo il thread principale.
     */
    private val deferredDeletes = mutableListOf<File>()

    /** Cancella le pagine rimaste da sessioni perse. Da chiamare all'avvio. */
    fun sweepStalePages() {
        ctx.scope.launch(Dispatchers.IO) { scanCache.sweepStale(STALE_SCAN_MS) }
    }

    /** Cancella subito le pagine della sessione in corso. Si chiama quando il ViewModel si chiude. */
    fun deletePagesNow() {
        scanCache.delete(localFiles(scan.pending?.pageUris.orEmpty()) + deferredDeletes)
    }

    // ---------------------------------------------------------------- Modalità

    /** Apre il pannello con le modalità di scansione. */
    fun openScanModes() = ctx.updateScan { copy(showModes = true) }

    /** Chiude il pannello delle modalità. */
    fun closeScanModes() = ctx.updateScan { copy(showModes = false) }

    /** Sceglie la modalità della prossima scansione. */
    fun setScanMode(mode: ScanMode) = ctx.updateScan { copy(mode = mode) }

    /**
     * Testo del pulsante. Nelle modalità a due facciate dice quale facciata si
     * acquisisce.
     *
     * @return il testo già tradotto
     */
    fun scanButtonLabel(): String = strings.get(
        when {
            !scan.mode.isTwoSided -> R.string.scan
            scan.pending?.pageUris.isNullOrEmpty() -> R.string.scan_front
            else -> R.string.scan_back
        },
    )

    /**
     * Passo delle modalità a due facciate; null per i documenti, che non ne
     * hanno.
     *
     * @return per esempio il testo del passo 1 di 2, già tradotto
     */
    fun scanStepLabel(): String? = when {
        !scan.mode.isTwoSided -> null
        scan.pending?.pageUris.isNullOrEmpty() -> strings.get(R.string.step_one_of_two)
        else -> strings.get(R.string.step_two_of_two)
    }

    /**
     * Pagine per sessione dello scanner. Nelle modalità a due facciate è una,
     * perché fronte e retro si acquisiscono separatamente, ognuno nel suo riquadro.
     */
    fun pageLimitForMode(): Int = if (scan.mode.isTwoSided) 1 else DOCUMENT_PAGE_LIMIT

    // --------------------------------------------------------- Importazione

    /**
     * Riceve [uris] da un'altra app. L'importazione vera parte da
     * [startImport], quando l'Activity vede che l'app è sbloccata.
     */
    fun requestImport(uris: List<Uri>) = ctx.state.update { it.copy(pendingImport = uris) }

    /**
     * Trasforma i file ricevuti in pagine e apre la revisione, come dopo una
     * scansione.
     *
     * Se c'è già una scansione da salvare, delle pagine in modifica o
     * un'importazione in corso, i file nuovi non si importano e compare un
     * messaggio: unirli o sostituire il lavoro aperto lo rovinerebbe senza
     * chiederlo.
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

    /** Ferma l'importazione. Le pagine già pronte si cancellano. */
    fun cancelImport() {
        importJob?.cancel()
    }

    private fun importBlocked(): Boolean {
        val s = ctx.state.value
        return s.scan.pending != null || s.scan.importing || s.pageEdit != null
    }

    /** Apre la revisione con le pagine di [result] e dice se manca qualcosa. */
    private fun openImported(result: DocumentImporter.Result) {
        ctx.state.update {
            it.copy(
                // Un PDF o una foto è un documento normale, anche se l'ultima
                // scansione era una tessera da comporre su A4.
                scan = it.scan.copy(
                    mode = ScanMode.DOCUMENT,
                    pending = PendingScan(
                        readText = it.settings.readText,
                        fileName = result.title,
                        fileNameEdited = result.title.isNotBlank(),
                    ),
                ),
                library = it.library.copy(
                    selected = emptySet(),
                    editing = false,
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

    /** Mostra in anteprima la pagina [index]; un indice inesistente si ignora. */
    fun selectPage(index: Int) = ctx.updateScan {
        val p = pending
        if (p == null || index !in p.pageUris.indices) this else copy(pending = p.copy(selectedPage = index))
    }

    /**
     * Accende o spegne la lettura del testo per la scansione in revisione.
     *
     * Da accesa legge il testo e propone nome e tipo di documento. Da spenta
     * ferma una lettura in corso e toglie il testo già letto, così il
     * documento si salva senza testo, come se la lettura non fosse mai partita.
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

    /**
     * Cambia il nome e segna che l'ha scritto l'utente: da qui in poi la lettura
     * non lo sostituisce.
     */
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
     * testo non vengono da una pagina che non c'è più. Togliere l'ultima
     * pagina scarta la scansione.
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
     * Scarta la scansione in revisione con le sue pagine. Durante il
     * salvataggio non fa nulla, perché il salvataggio sta ancora leggendo le
     * pagine.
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
     * tipo solo se le pagine sono ancora quelle lette. Il nome si propone solo
     * se l'utente non l'ha scritto e nessuna lettura l'ha già proposto. Se
     * nessuna pagina si legge, compare un avviso: senza, sembrerebbe una
     * pagina senza testo, e il documento finirebbe in archivio senza niente
     * da cercare.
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
            // L'estrattore lavora per righe, perché cerca etichetta e valore sulla stessa riga.
            val read = withContext(Dispatchers.Default) { ocr.readPages(appContext, pages) }
            // Da qui vengono nome proposto, tipo di documento e testo per la ricerca.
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

    /**
     * Ripulisce e accorcia il nome proposto dalla lettura.
     *
     * @param raw il titolo trovato nella pagina, anche vuoto
     * @return un nome mai vuoto: se non resta nulla, quello predefinito tradotto
     */
    private fun suggestedFileName(raw: String): String =
        ArchiveRules.cleanTitle(raw, maxLength = SUGGESTED_TITLE_LENGTH)
            .ifBlank { strings.get(R.string.scan_default_name) }

    // ---------------------------------------------------------- Condivisione

    /**
     * Condivide la scansione senza salvarla: genera il PDF e resta in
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
                    pdfMethod = ctx.state.value.settings.pdfMethod,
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

    // ----------------------------------------------------------- Salvataggio

    /** Apre il pannello di salvataggio, dalla scelta della destinazione. */
    fun openExport() = ctx.updateScan { copy(exportStage = ExportStage.DESTINATIONS) }

    /** Chiude il pannello di salvataggio e torna alla revisione. */
    fun closeExport() = ctx.updateScan { copy(exportStage = ExportStage.CLOSED) }

    /** Passa alla scelta della cartella dell'archivio. */
    fun showFolderPicker() = ctx.updateScan { copy(exportStage = ExportStage.FOLDERS) }

    /** Dalla scelta della cartella torna a quella della destinazione. */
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

    /**
     * Toglie il nome proposto dallo stato, dopo che l'Activity ha aperto il
     * selettore.
     */
    fun consumeExportName() = ctx.updateScan { copy(pendingExportName = null) }

    /**
     * Salva in archivio e copia il PDF dove l'utente ha scelto col selettore.
     * Il selettore ha già creato il file, che si cancella se il salvataggio
     * fallisce.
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
     * Se prima di salvare il permesso sulla cartella non c'è più, la cartella
     * si dimentica e si apre il selettore, così l'utente sceglie dove mettere
     * questo documento e i prossimi. Se la cartella si perde durante la copia,
     * il documento resta in archivio e la cartella si dimentica comunque.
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
     *
     * @param onSaveFailed cosa fare se il salvataggio in archivio fallisce
     * @param afterSave cosa fare con il documento salvato; restituisce il
     *   messaggio da mostrare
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
                    pdfMethod = ctx.state.value.settings.pdfMethod,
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

    /**
     * Cartella in cui finiscono i documenti esportati fuori dall'archivio: "Da
     * ordinare".
     *
     * @return l'id di "Da ordinare"; se non è nell'elenco, quello della prima
     *   cartella
     */
    private fun unsortedFolderId(): String {
        val folders = ctx.state.value.library.folders
        return folders.firstOrNull { it.id == DocumentRepository.FOLDER_UNSORTED }?.id
            ?: folders.firstOrNull()?.id
            ?: DocumentRepository.FOLDER_UNSORTED
    }

    // ------------------------------------------------- Pagine in chiaro

    /** Cancella le pagine dello scanner. Se è in corso una condivisione, aspetta che finisca. */
    private fun deletePages(uris: List<Uri>) {
        val files = localFiles(uris)
        if (files.isEmpty()) return
        if (scan.sharing) {
            deferredDeletes += files
            return
        }
        ctx.scope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    /**
     * Cancella i file messi da parte durante una condivisione. Si chiama quando
     * la preparazione del PDF è finita, anche se non è riuscita.
     */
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
