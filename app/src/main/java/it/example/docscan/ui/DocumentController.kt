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
 * Azioni su un documento già in archivio: apertura, menu, rinomina,
 * spostamento, condivisione, "Apri con…", lettura del testo ed eliminazione.
 *
 * Ogni modifica parte dal documento com'è su disco, letto sotto il lock del
 * repository, e non dalla copia mostrata a schermo. Così due tocchi
 * ravvicinati si applicano uno dopo l'altro.
 */
class DocumentController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
    private val ocr: Ocr,
) {

    /** La rilettura in corso. Ce n'è al massimo una alla volta. */
    private var readJob: Job? = null

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings

    /** Mostra [record] nella schermata di dettaglio. */
    fun openDocument(record: DocumentRecord) = ctx.state.update {
        it.copy(screen = Screen.DETAIL, library = it.library.copy(openDoc = record))
    }

    /** Apre il menu delle azioni di [record], quello della pressione prolungata. */
    fun showActions(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = record) }

    /** Chiude il menu delle azioni. */
    fun hideActions() = ctx.updateDialogs { copy(actionsFor = null) }

    // ----------------------------------------------------------------- Rinomina

    /** Apre il dialogo del nome al posto del menu delle azioni. */
    fun startRename(record: DocumentRecord) = ctx.updateDialogs { copy(actionsFor = null, renaming = record) }

    /** Chiude il dialogo del nome. */
    fun cancelRename() = ctx.updateDialogs { copy(renaming = null) }

    /**
     * Rinomina un documento. Il repository ripulisce il nome e lo numera se
     * nella cartella è già usato, quindi riceve il testo digitato così com'è.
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

    /** Apre la scelta della cartella per [records], al posto del menu delle azioni. */
    fun startMove(records: List<DocumentRecord>) = ctx.updateDialogs { copy(actionsFor = null, moving = records) }

    /** Chiude la scelta della cartella. */
    fun cancelMove() = ctx.updateDialogs { copy(moving = emptyList()) }

    /**
     * Sposta [records] in un'altra cartella e annulla la selezione. Cambiano solo
     * i metadati. Se si interrompe a metà, l'archivio si ricarica comunque, così
     * lo schermo mostra dove sono davvero i documenti.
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

    /** Ricarica l'archivio e, se [updated] è il documento aperto, ne mostra la nuova versione. */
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

    // ------------------------------------------------------ Pagine e contenuto

    /**
     * Una pagina decifrata, o null se manca o è illeggibile.
     *
     * @param index posizione della pagina, da 0
     */
    suspend fun pageBitmap(record: DocumentRecord, index: Int): Bitmap? = repo.pageBitmap(record, index)

    /** Testo per pagina con le posizioni, o null se il documento non l'ha. */
    suspend fun pageTexts(record: DocumentRecord): List<PageText?>? = repo.pageTexts(record)

    /**
     * Dimensione del PDF del documento, per le informazioni.
     *
     * @return la dimensione in byte, o null se il PDF manca
     */
    suspend fun pdfSize(record: DocumentRecord): Long? = repo.pdfSize(record)

    /**
     * Prepara il PDF da aprire in sola lettura in un'altra app. La Uri passa
     * dallo stato e l'Activity apre il selettore. È la stessa copia in chiaro
     * della condivisione, che DocScanViewModel.clearShareCache cancella.
     */
    fun openWith(record: DocumentRecord) {
        ctx.scope.launch {
            val uri = repo.pdfForSharing(record) ?: return@launch ctx.toast(strings.get(R.string.msg_pdf_unavailable))
            ctx.state.update { it.copy(pendingOpenUri = uri.toString()) }
        }
    }

    /**
     * Prepara i PDF di [records] per la condivisione e annulla la selezione. Le
     * Uri passano dallo stato e l'Activity apre il selettore di sistema. Se
     * manca qualche PDF si condividono gli altri, con un avviso.
     */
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

    // --------------------------------------------------------- Lettura del testo

    /**
     * Legge il testo di un documento già salvato, dalle sue pagine decifrate
     * in memoria, e rifà il PDF con il testo selezionabile.
     *
     * Legge sempre, qualunque sia l'impostazione, perché chi lo chiede a mano
     * vuole il testo. Il salvataggio lo fa DocumentRepository.applyReading.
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
                val result = FieldExtractor.extract(pages.allLines())
                val updated = repo.applyReading(
                    id = record.id,
                    pageText = pages,
                    searchText = result.searchableText,
                    kind = result.kind,
                    pdfMethod = settings.pdfMethod,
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

    // ------------------------------------------------------------ Eliminazione

    /** Chiede conferma; il dialogo prende il posto del menu delle azioni. */
    fun askDelete(records: List<DocumentRecord>) {
        if (records.isEmpty()) return
        ctx.updateDialogs { copy(actionsFor = null, confirmingDelete = DeleteRequest.Documents(records)) }
    }

    /**
     * Mette [records] nel cestino, dopo la conferma, e torna all'elenco. Quelli
     * che non ci riescono restano al loro posto, e se non ci riesce nessuno il
     * documento aperto resta aperto.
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

    // --------------------------------------------------------------- Cestino

    /** Rimette [record] nella sua cartella e dice quale. */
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

    /** Chiede conferma prima di cancellare per sempre [records]. */
    fun askDeleteForever(records: List<DocumentRecord>) {
        if (records.isEmpty()) return
        ctx.updateDialogs { copy(confirmingDelete = DeleteRequest.Forever(records)) }
    }

    /** Cancella per sempre [records], quelli contati nel dialogo di conferma. */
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
