package it.example.docscan.ui

import android.graphics.Bitmap
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.ExtractedField
import it.example.docscan.data.Folder
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Azioni su un documento già in archivio: apertura, menu, rinomina,
 * spostamento, condivisione, campi ed eliminazione.
 *
 * Ogni modifica parte dal documento com'è su disco, letto sotto il lock del
 * repository, non dalla copia mostrata a schermo: due tocchi ravvicinati si
 * applicano uno dopo l'altro.
 */
class DocumentController(
    private val ctx: ControllerContext,
    private val library: LibraryController,
) {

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

    // ------------------------------------------------------------------- Campi

    /**
     * Sostituisce il valore di un campo e ne porta la confidenza al massimo:
     * è una correzione fatta a mano.
     */
    fun updateField(record: DocumentRecord, index: Int, newValue: String) {
        val target = record.fields.getOrNull(index) ?: return
        edit(record.id) { current ->
            val i = indexOfField(current.fields, target, index)
            if (i < 0) return@edit current
            val fields = current.fields.toMutableList()
            fields[i] = fields[i].copy(value = newValue, confidence = 1f)
            current.copy(fields = fields)
        }
    }

    /** Campo aggiunto a mano, con confidenza piena. */
    fun addField(record: DocumentRecord, label: String, value: String) {
        val l = label.trim()
        val v = value.trim()
        if (l.isBlank() || v.isBlank()) {
            ctx.toast(strings.get(R.string.msg_name_empty))
            return
        }
        edit(record.id, successMessage = { strings.get(R.string.msg_field_added, l) }) { current ->
            current.copy(fields = current.fields + ExtractedField(l, v, 1f))
        }
    }

    fun removeField(record: DocumentRecord, index: Int) {
        val target = record.fields.getOrNull(index) ?: return
        edit(record.id, successMessage = { strings.get(R.string.msg_field_removed, fieldLabel(strings.resources, target.label)) }) { current ->
            val i = indexOfField(current.fields, target, index)
            if (i < 0) current else current.copy(fields = current.fields.toMutableList().apply { removeAt(i) })
        }
    }

    /**
     * Marca come verificati i campi a bassa confidenza. Non ricontrolla nulla:
     * l'utente si assume la responsabilità di ciò che ha letto.
     */
    fun confirmAllFields(record: DocumentRecord) {
        edit(record.id, successMessage = { strings.get(R.string.msg_fields_confirmed) }) { current ->
            current.copy(fields = current.fields.map { if (it.needsReview) it.copy(confidence = 1f) else it })
        }
    }

    /**
     * Posizione attuale del campo che a schermo era [target] all'indice [hint].
     *
     * Lo stesso indice se lì c'è ancora lo stesso campo, altrimenti il primo con
     * la stessa etichetta e lo stesso valore; -1 se non c'è più. La confidenza
     * non conta: "Conferma tutti" la cambia senza cambiare il campo.
     */
    private fun indexOfField(fields: List<ExtractedField>, target: ExtractedField, hint: Int): Int {
        fun same(f: ExtractedField) = f.label == target.label && f.value == target.value
        if (fields.getOrNull(hint)?.let(::same) == true) return hint
        return fields.indexOfFirst(::same)
    }

    /**
     * Applica [transform] al documento com'è su disco e aggiorna lo schermo.
     * Se non cambia nulla (campo già tolto, documento eliminato) non succede
     * niente e non compare nessun messaggio; se il documento non si legge o
     * non si scrive, compare l'errore.
     */
    private fun edit(
        id: String,
        successMessage: (() -> String)? = null,
        transform: (DocumentRecord) -> DocumentRecord,
    ) {
        ctx.launchSafely {
            val updated = repo.editRecord(id, transform) ?: return@launchSafely
            showUpdated(updated, successMessage?.invoke())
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

    /** Tutti i campi come testo, una riga "etichetta: valore" per campo, con le etichette tradotte. */
    fun copyAllText(record: DocumentRecord): String {
        val res = strings.resources
        return record.fields.joinToString("\n") { "${fieldLabel(res, it.label)}: ${it.value}" }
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
