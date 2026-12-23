package it.example.docscan.ui

import android.content.Context
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentImporter
import it.example.docscan.data.FitMode
import it.example.docscan.data.ScanMode
import it.example.docscan.ocr.Ocr
import it.example.docscan.ocr.TitleSuggester
import it.example.docscan.ocr.allLines
import it.example.docscan.ocr.searchText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lunghezza massima dei titoli proposti dall'OCR, più corti di quelli scritti a mano. */
private const val SUGGESTED_TITLE_LENGTH = 60

private const val DOCUMENT_PAGE_LIMIT = 10

/**
 * Sessione di scansione: pagine in revisione e lettura del testo. Condivisione e
 * salvataggio stanno in [ScanExportController].
 *
 * Le pagine sono in chiaro nella cache e si cancellano appena la scansione è
 * salvata o scartata.
 */
class ScanController(
    private val ctx: ControllerContext,
    private val appContext: Context,
    private val ocr: Ocr,
    private val scanPages: ScanPages,
    private val importer: DocumentImporter,
) {

    private val strings get() = ctx.strings
    private val scan get() = ctx.state.value.scan

    private var ocrJob: Job? = null

    private var importJob: Job? = null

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

    /** Lo scanner si apre dopo [prepareQuickScan], ad app sbloccata. */
    fun requestQuickScan() = ctx.state.update { it.copy(pendingQuickScan = true) }

    /**
     * Torna alla schermata iniziale e sceglie la modalità documento, senza passare
     * dal pannello delle modalità.
     *
     * @return falso se c'è un lavoro aperto, che la nuova scansione rovinerebbe
     */
    fun prepareQuickScan(): Boolean {
        ctx.state.update { it.copy(pendingQuickScan = false) }
        if (workOpen()) {
            ctx.toast(strings.get(R.string.msg_quick_scan_busy))
            return false
        }
        ctx.state.update {
            it.copy(
                screen = Screen.LIBRARY,
                scan = it.scan.copy(mode = ScanMode.DOCUMENT, showModes = false),
                library = it.library.copy(selected = emptySet(), openDoc = null, openFolder = null),
                dialogs = Dialogs(),
            )
        }
        return true
    }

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
        if (workOpen()) return ctx.toast(strings.get(R.string.msg_import_busy))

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

    /** Vero con una scansione in revisione, un'importazione in corso o delle pagine in modifica. */
    private fun workOpen(): Boolean {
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
     * L'OCR riparte su tutte le pagine, perché il nome da proporre può stare su quella
     * appena aggiunta.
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
        scanPages.delete(listOf(removed))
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
        pending?.let { scanPages.delete(it.pageUris) }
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
            val suggestedTitle = TitleSuggester.suggest(read.pages.allLines())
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
                            searchText = read.pages.searchText(),
                            analyzed = true,
                            fileName = if (current.fileNameEdited || current.fileName.isNotBlank()) {
                                current.fileName
                            } else {
                                suggestedFileName(suggestedTitle)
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

}
