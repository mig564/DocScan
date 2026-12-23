package it.example.docscan.ui

import android.graphics.Bitmap
import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.Ocr
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.allLines
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Azioni su un documento in archivio. Ogni modifica parte dal documento com'è su
 * disco e non dalla copia a schermo, così due tocchi ravvicinati si applicano uno
 * dopo l'altro.
 */
class DocumentController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val ocr: Ocr,
) {

    private var readJob: Job? = null
    private val thumbnails = Thumbnails(ctx.repo)

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings

    fun openDocument(record: DocumentRecord) = ctx.state.update {
        it.copy(screen = Screen.DETAIL, library = it.library.copy(openDoc = record))
    }

    fun showActions(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = record) }

    fun hideActions() = ctx.updateDialogs { copy(actionsFor = null) }

    fun startRename(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = null, renaming = record) }

    fun cancelRename() = ctx.updateDialogs { copy(renaming = null) }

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

    fun startMove(records: List<DocumentRecord>) = ctx.updateDialogs { copy(actionsFor = null, moving = records) }

    fun cancelMove() = ctx.updateDialogs { copy(moving = emptyList()) }

    /**
     * Se si interrompe a metà l'archivio si ricarica comunque, così lo schermo
     * mostra dove sono davvero i documenti.
     */
    fun moveDocuments(records: List<DocumentRecord>, folder: Folder) {
        cancelMove()
        ctx.launchSafely {
            try {
                val moved = repo.moveRecords(records.map { it.id }, folder.id)
                val open = moved.firstOrNull { it.id == ctx.state.value.library.openDoc?.id }
                if (open != null) ctx.updateLibrary { copy(openDoc = open) }
                library.clearSelection()
                ctx.toast(strings.get(R.string.msg_moved_to, folderName(strings.resources, folder)))
            } finally {
                library.reloadRecords()
            }
        }
    }

    private suspend fun showUpdated(updated: DocumentRecord, message: String) {
        library.reloadRecords()
        ctx.state.update {
            val open = it.library.openDoc
            it.copy(
                library = it.library.copy(openDoc = if (open?.id == updated.id) updated else open),
                toast = message,
            )
        }
    }

    suspend fun thumbnail(record: DocumentRecord): Bitmap? = thumbnails.load(record)

    fun readyThumbnail(record: DocumentRecord): Bitmap? = thumbnails.ready(record)

    /** Ad app bloccata in memoria non restano pagine in chiaro. */
    fun clearThumbnails() = thumbnails.clear()

    suspend fun pageBitmap(record: DocumentRecord, index: Int): Bitmap? = repo.pageBitmap(record, index)

    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = repo.pageTexts(record)

    suspend fun pdfSize(record: DocumentRecord): Long? = repo.pdfSize(record)

    /** La Uri passa dallo stato e l'Activity apre il selettore. */
    fun openWith(record: DocumentRecord) {
        ctx.scope.launch {
            val uri = repo.pdfForSharing(record) ?: return@launch ctx.toast(strings.get(R.string.msg_pdf_unavailable))
            ctx.state.update { it.copy(pendingOpenUri = uri.toString()) }
        }
    }

    /** Se manca qualche PDF si condividono gli altri, con un avviso. */
    fun shareDocuments(records: List<DocumentRecord>) {
        ctx.scope.launch {
            val uris = repo.pdfsForSharing(records)
            if (uris.isEmpty()) return@launch ctx.toast(strings.get(R.string.msg_pdf_unavailable))
            ctx.state.update {
                it.copy(
                    pendingShareUris = uris.map(Uri::toString),
                    dialogs = it.dialogs.copy(actionsFor = null),
                    library = it.library.copy(selected = emptySet()),
                    toast = if (uris.size < records.size) strings.get(R.string.msg_some_pdf_unavailable) else it.toast,
                )
            }
        }
    }

    /** Legge il testo di un documento già salvato e rifà il PDF con il testo selezionabile. */
    fun readText(record: DocumentRecord) {
        if (readJob?.isActive == true) return
        ctx.updateDialogs { copy(actionsFor = null) }
        ctx.updateLibrary { copy(readingTextOf = record.id) }
        readJob = ctx.launchSafely(failure = R.string.msg_read_text_failed) {
            try {
                val pages = record.pageFiles.indices.map { index ->
                    repo.pageBytes(record, index)?.let { readJpegText(ocr, it) }
                }
                if (pages.isNotEmpty() && pages.all { it == null }) {
                    ctx.toast(strings.get(R.string.msg_read_text_failed))
                    return@launchSafely
                }
                val result = FieldExtractor.extract(pages.allLines())
                val updated = repo.applyReading(
                    id = record.id,
                    pageText = pages,
                    searchText = result.searchableText,
                    kind = result.kind,
                ) ?: run {
                    // Il documento è stato eliminato o le pagine sono cambiate durante la lettura.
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

    fun askDelete(records: List<DocumentRecord>) {
        if (records.isEmpty()) return
        ctx.updateDialogs { copy(actionsFor = null, confirmingDelete = DeleteRequest.Documents(records)) }
    }

    /**
     * Quelli che non finiscono nel cestino restano al loro posto; se non ci riesce
     * nessuno, il documento aperto resta aperto.
     */
    fun trashDocuments(records: List<DocumentRecord>) {
        ctx.launchSafely(failure = R.string.msg_delete_failed) {
            val trashed = repo.trashRecords(records.map { it.id })
            if (trashed == 0) return@launchSafely ctx.toast(strings.get(R.string.msg_delete_failed))
            library.reloadRecords()
            ctx.state.update {
                it.copy(
                    screen = if (it.library.openFolder != null) Screen.FOLDER else Screen.LIBRARY,
                    library = it.library.copy(openDoc = null, selected = emptySet()),
                    toast = strings.plural(R.plurals.msg_trashed, trashed, trashed),
                )
            }
        }
    }

    fun restoreDocument(record: DocumentRecord) {
        ctx.launchSafely {
            val restored = repo.restoreRecord(record.id)
            library.reloadRecords()
            val folder = ctx.state.value.library.folders.firstOrNull { it.id == restored?.folderId }
            if (folder != null) {
                ctx.toast(strings.get(R.string.msg_restored_to, folderName(strings.resources, folder)))
            }
        }
    }

    fun askDeleteForever(records: List<DocumentRecord>) {
        if (records.isEmpty()) return
        ctx.updateDialogs { copy(confirmingDelete = DeleteRequest.Forever(records)) }
    }

    fun deleteForever(records: List<DocumentRecord>) {
        ctx.launchSafely(failure = R.string.msg_delete_failed) {
            val deleted = repo.deleteForever(records.map { it.id })
            library.reloadRecords()
            ctx.toast(
                if (deleted == 0) strings.get(R.string.msg_delete_failed)
                else strings.plural(R.plurals.msg_deleted_forever, deleted, deleted),
            )
        }
    }
}
