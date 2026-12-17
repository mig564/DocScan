package it.example.docscan.ui

import android.graphics.Bitmap
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.Ocr
import it.example.docscan.ocr.PageText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Azioni su un documento già in archivio: apertura, menu, rinomina,
 * spostamento, condivisione, "Apri con…", lettura del testo ed eliminazione.
 *
 * Ogni modifica parte dal documento com'è su disco, letto sotto il lock del
 * repository, non dalla copia mostrata a schermo: due tocchi ravvicinati si
 * applicano uno dopo l'altro.
 */
class DocumentController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val ocr: Ocr,
) {

    /** La rilettura in corso: una alla volta. */
    private var readJob: Job? = null

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings

    fun openDocument(record: DocumentRecord) = ctx.state.update {
        it.copy(screen = Screen.DETAIL, library = it.library.copy(openDoc = record))
    }

    fun showActions(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = record) }

    fun hideActions() = ctx.updateDialogs { copy(actionsFor = null) }

    // ----------------------------------------------------------------- Rinomina

    fun startRename(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = null, renaming = record) }

    fun cancelRename() = ctx.updateDialogs { copy(renaming = null) }

    /**
     * Rinomina un documento. Il repository maschera i numeri di carta, ripulisce
     * il nome e lo numera se nella cartella è già usato, quindi riceve il testo
     * digitato così com'è.
     */
    fun renameDocument(record: DocumentRecord, newTitle: String) {
        if (ArchiveRules.cleanTitle(newTitle).isBlank()) {
            cancelRename()
            ctx.toast(strings.get(R.string.msg_name_empty))
            return
        }
        ctx.launchSafely {
            val updated = repo.renameRecord(record.id, newTitle) ?: return@launchSafely cancelRename()
            showUpdated(updated, strings.get(R.string.msg_renamed_to, updated.title))
            cancelRename()
        }
    }

    // ------------------------------------------------------------- Spostamento

    fun startMove(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = null, movingDoc = record) }

    fun cancelMove() = ctx.updateDialogs { copy(movingDoc = null) }

    /** Sposta un documento in un'altra cartella. Cambiano solo i metadati. */
    fun moveDocument(record: DocumentRecord, folder: Folder) {
        ctx.launchSafely {
            val updated = repo.moveRecord(record.id, folder.id) ?: return@launchSafely cancelMove()
            showUpdated(updated, strings.get(R.string.msg_moved_to, folderName(strings.resources, folder)))
            cancelMove()
        }
    }

    /** Ricarica l'archivio e, se [updated] è il documento aperto, ne mostra la nuova versione. */
    private suspend fun showUpdated(updated: DocumentRecord, message: String?) {
        library.reloadRecords()
        ctx.state.update {
            val open = it.library.openDoc
            it.copy(
                library = it.library.copy(openDoc = if (open?.id == updated.id) updated else open),
                toast = message ?: it.toast,
            )
        }
    }

    // ------------------------------------------------------ Pagine e contenuto

    /** Una pagina decifrata, o null se manca o è illeggibile. */
    suspend fun pageBitmap(record: DocumentRecord, index: Int = 0): Bitmap? = repo.pageBitmap(record, index)

    /** Testo per pagina con le posizioni, o null se il documento non l'ha. */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = repo.pageTexts(record)

    /** Dimensione del PDF del documento, per le informazioni. */
    suspend fun pdfSize(record: DocumentRecord): Long? = repo.pdfSize(record)

    /**
     * Prepara il PDF per aprirlo in un'altra app, in sola lettura: la Uri
     * passa dallo stato e l'Activity apre il selettore. È la stessa copia in
     * chiaro della condivisione; vedi DocScanViewModel.clearShareCache.
     */
    fun openWith(record: DocumentRecord) {
        ctx.scope.launch {
            val uri = repo.pdfForSharing(record) ?: return@launch ctx.toast(strings.get(R.string.msg_pdf_unavailable))
            ctx.state.update { it.copy(pendingOpenUri = uri.toString()) }
        }
    }

    /**
     * Prepara il PDF del documento per la condivisione. La Uri passa dallo
     * stato e l'Activity apre il selettore di sistema.
     */
    fun shareDocument(record: DocumentRecord) {
        ctx.scope.launch {
            val uri = repo.pdfForSharing(record) ?: return@launch ctx.toast(strings.get(R.string.msg_pdf_unavailable))
            ctx.state.update {
                it.copy(pendingShareUri = uri.toString(), dialogs = it.dialogs.copy(actionsFor = null))
            }
        }
    }

    // --------------------------------------------------------- Lettura del testo

    /**
     * Legge il testo di un documento già salvato, dalle sue pagine decifrate
     * in memoria, e rifà il PDF con il testo selezionabile.
     *
     * Si legge sempre, qualunque sia l'impostazione: chi lo chiede a mano
     * vuole il testo. Vedi DocumentRepository.applyReading.
     */
    fun readText(record: DocumentRecord) {
        if (readJob?.isActive == true) return
        ctx.updateDialogs { copy(actionsFor = null) }
        ctx.updateLibrary { copy(readingTextOf = record.id) }
        readJob = ctx.launchSafely(failure = R.string.msg_read_text_failed) {
            try {
                val settings = ctx.state.value.settings
                val pages = record.pageFiles.indices.map { index ->
                    repo.pageBytes(record, index)?.let { readJpegText(ocr, it) }
                }
                if (pages.isNotEmpty() && pages.all { it == null }) {
                    ctx.toast(strings.get(R.string.msg_read_text_failed))
                    return@launchSafely
                }
                val lines = pages.flatMap { page -> page?.lines.orEmpty().map { it.text } }
                val result = FieldExtractor.extract(lines)
                val updated = repo.applyReading(
                    id = record.id,
                    pageText = pages,
                    searchText = result.searchableText,
                    kind = result.kind,
                    pdfOptions = settings.pdfOptions,
                ) ?: run {
                    // Eliminato o con le pagine cambiate mentre si leggeva: niente da salvare.
                    ctx.toast(strings.get(R.string.msg_text_read_changed))
                    return@launchSafely
                }
                val missing = pages.count { it == null }
                showUpdated(
                    updated,
                    if (missing > 0) strings.plural(R.plurals.msg_text_missing_pages, missing, missing)
                    else strings.get(R.string.msg_text_read),
                )
            } finally {
                ctx.updateLibrary { copy(readingTextOf = null) }
            }
        }
    }

    // ------------------------------------------------------------ Eliminazione

    /** Chiede conferma; il dialogo prende il posto del menu delle azioni. */
    fun askDeleteDocument(record: DocumentRecord) =
        ctx.updateDialogs { copy(actionsFor = null, confirmingDelete = DeleteRequest.Document(record)) }

    /**
     * Elimina un documento e i suoi file. Solo dopo la conferma. Se non si
     * riesce, il documento resta aperto e lo si dice.
     */
    fun deleteDocument(record: DocumentRecord) {
        ctx.launchSafely(failure = R.string.msg_delete_failed) {
            if (!repo.deleteRecord(record)) return@launchSafely ctx.toast(strings.get(R.string.msg_delete_failed))
            library.reloadRecords()
            ctx.state.update {
                it.copy(
                    screen = if (it.library.openFolder != null) Screen.FOLDER else Screen.LIBRARY,
                    library = it.library.copy(openDoc = null),
                    dialogs = it.dialogs.copy(actionsFor = null),
                    toast = strings.get(R.string.msg_document_deleted),
                )
            }
        }
    }
}
