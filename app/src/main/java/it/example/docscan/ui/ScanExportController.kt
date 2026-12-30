package it.example.docscan.ui

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderStore
import it.example.docscan.data.PdfExporter
import it.example.docscan.data.UnreadablePageException
import it.example.docscan.data.isStorageFull
import it.example.docscan.data.logProblem
import it.example.docscan.data.runCatchingCancellable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Ciò che si fa con la scansione in revisione: condividerla, salvarla in archivio, esportarla. */
class ScanExportController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val appContext: Context,
    private val scanPages: ScanPages,
    private val forgetDefaultFolder: () -> Unit,
    private val prepareThumbnail: suspend (DocumentRecord) -> Unit,
) {

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val scan get() = ctx.state.value.scan

    /** Se intanto la scansione è stata scartata, il selettore non si apre. */
    fun shareScan() {
        val pending = scan.pending ?: return
        ctx.scope.launch {
            ctx.updateScan { copy(sharing = true) }
            val uri = try {
                repo.pdf.forSharing(
                    pageUris = pending.pageUris,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                    fileName = pending.fileName,
                    pageText = pending.textForPdf,
                )
            } finally {
                ctx.updateScan { copy(sharing = false) }
                scanPages.flushDeferred()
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
        onSaveFailed = { repo.pdf.discardIfEmpty(destination) },
    ) { record ->
        if (repo.pdf.exportTo(record, destination)) {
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
            when (repo.pdf.exportToTree(record, treeUri, "${record.title}.pdf")) {
                is PdfExporter.TreeExport.Written -> strings.get(R.string.msg_exported_in, label)
                PdfExporter.TreeExport.FolderLost -> {
                    forgetDefaultFolder()
                    strings.get(R.string.msg_permission_lost)
                }
                PdfExporter.TreeExport.Failed -> strings.get(R.string.msg_export_failed)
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
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                    pageText = pending.textForPdf,
                    textRead = pending.readText,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ctx.updateScan { copy(exportStage = ExportStage.CLOSED) }
                logProblem("scan not saved", e)
                ctx.toast(strings.get(saveErrorMessage(e)))
                runCatchingCancellable { onSaveFailed() }
                return@launch
            }
            // Il documento è già in archivio. Se il passo successivo fallisce,
            // lo si segnala e il salvataggio resta valido.
            val message = runCatchingCancellable { afterSave(record) }
                .getOrElse { strings.get(R.string.msg_export_failed) }
            scanPages.delete(pending.pageUris)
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

    @StringRes
    private fun saveErrorMessage(error: Exception): Int = when {
        error is UnreadablePageException -> R.string.msg_save_failed_pages
        error.isStorageFull() -> R.string.msg_save_failed_space
        else -> R.string.msg_save_failed
    }

    /** "Da ordinare" o, se manca, la prima cartella. */
    private fun unsortedFolderId(): String {
        val folders = ctx.state.value.library.folders
        return folders.firstOrNull { it.id == FolderStore.UNSORTED_ID }?.id
            ?: folders.firstOrNull()?.id
            ?: FolderStore.UNSORTED_ID
    }
}
