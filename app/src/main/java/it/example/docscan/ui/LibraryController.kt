package it.example.docscan.ui

import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.FolderStore
import it.example.docscan.data.Folder
import it.example.docscan.data.logProblem
import it.example.docscan.data.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LibraryController(private val ctx: ControllerContext) {

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val library get() = ctx.state.value.library

    /** L'ultimo caricamento completo avviato, che il lavoro successivo aspetta. */
    private var refreshJob: Job? = null

    /**
     * Anche lo stato si aggiorna in sottofondo: all'avvio il thread principale è
     * occupato a costruire la prima schermata.
     */
    fun refresh() {
        refreshJob = ctx.scope.launch(Dispatchers.IO) {
            val loaded = runCatchingCancellable { repo.library() }.getOrNull()
            if (loaded == null) {
                reloadRecords()
                return@launch
            }
            ctx.updateLibrary {
                copy(
                    loaded = true,
                    folders = loaded.folders,
                    records = loaded.archive.records,
                    trash = loaded.archive.trash,
                    unreadable = loaded.archive.unreadable,
                )
            }
        }
    }

    /**
     * Chiude le modifiche pagine rimaste a metà e toglie dal cestino i documenti
     * scaduti. Parte in sottofondo dopo il caricamento della libreria, per non
     * rallentarlo; quello che non riesce si riprova al prossimo avvio.
     */
    fun maintainArchive() {
        val after = refreshJob
        ctx.scope.launch {
            after?.join()
            runCatchingCancellable { repo.pageEdits.recover() }.onFailure { logProblem("page edit recovery failed", it) }
            val purged = runCatchingCancellable { repo.purgeExpiredTrash() }
                .onFailure { logProblem("trash not purged", it) }.getOrDefault(0)
            if (purged > 0) reloadRecords()
        }
    }

    /**
     * Dalla selezione escono i documenti che non ci sono più. Se l'archivio non si
     * rilegge l'elenco resta com'era: vuoto, sembrerebbe che i documenti siano spariti.
     */
    suspend fun reloadRecords() {
        val archive = runCatchingCancellable { repo.loadArchive() }
            .onFailure { logProblem("archive not reloaded", it) }
            .getOrNull() ?: return ctx.updateLibrary { copy(loaded = true) }
        val ids = archive.records.mapTo(HashSet()) { it.id }
        ctx.updateLibrary {
            copy(
                loaded = true,
                records = archive.records,
                trash = archive.trash,
                unreadable = archive.unreadable,
                selected = selected.intersect(ids),
            )
        }
    }

    /** La selezione si annulla, perché potrebbe contenere documenti che non si vedono più. */
    fun setQuery(query: String) = ctx.updateLibrary { copy(query = query, selected = emptySet()) }

    fun openTrash() = ctx.state.update {
        it.copy(screen = Screen.TRASH, library = it.library.copy(selected = emptySet()))
    }

    fun startSelection(record: DocumentRecord) = ctx.state.update {
        it.copy(
            library = it.library.copy(selected = setOf(record.id)),
            dialogs = it.dialogs.copy(actionsFor = null),
        )
    }

    /** Tolto l'ultimo, la selezione finisce. */
    fun toggleSelected(record: DocumentRecord) = ctx.updateLibrary {
        copy(selected = if (record.id in selected) selected - record.id else selected + record.id)
    }

    fun clearSelection() = ctx.updateLibrary { copy(selected = emptySet()) }

    fun openFolder(folder: Folder) = ctx.state.update {
        it.copy(screen = Screen.FOLDER, library = it.library.copy(openFolder = folder, selected = emptySet()))
    }

    fun closeFolder() = ctx.state.update {
        it.copy(screen = Screen.LIBRARY, library = it.library.copy(openFolder = null, selected = emptySet()))
    }

    fun setSortField(field: SortField) = ctx.updateLibrary { copy(sortField = field) }

    fun toggleSortDirection() = ctx.updateLibrary { copy(sortAscending = !sortAscending) }

    fun showFolderActions(folder: Folder) = ctx.updateDialogs { copy(folderActions = folder) }

    fun hideFolderActions() = ctx.updateDialogs { copy(folderActions = null) }

    fun startFolderCreate() = ctx.updateDialogs { copy(creatingFolder = true) }

    fun cancelFolderCreate() = ctx.updateDialogs { copy(creatingFolder = false) }

    fun startFolderRename(folder: Folder) = ctx.updateDialogs { copy(folderActions = null, renamingFolder = folder) }

    fun cancelFolderRename() = ctx.updateDialogs { copy(renamingFolder = null) }

    /**
     * Errore da mostrare nel dialogo del nome, o null se va bene.
     *
     * @param exceptId la cartella che si sta rinominando
     */
    fun folderNameError(name: String, exceptId: String? = null): String? {
        val res = strings.resources
        return when {
            name.isBlank() -> strings.get(R.string.msg_name_empty)
            ArchiveRules.folderNameTaken(name, library.folders, exceptId) { folderName(res, it) } ->
                strings.get(R.string.msg_name_taken)
            else -> null
        }
    }

    fun createFolder(name: String) {
        ctx.launchSafely {
            val folders = repo.folders.add(name) ?: return@launchSafely ctx.toast(strings.get(R.string.msg_name_invalid))
            ctx.updateLibrary { copy(folders = folders) }
            ctx.updateDialogs { copy(creatingFolder = false) }
            ctx.toast(strings.get(R.string.msg_folder_created, name.trim()))
        }
    }

    /** La cartella aperta è una copia presa all'apertura, quindi si aggiorna anche lei. */
    fun renameFolder(folder: Folder, newName: String) {
        ctx.launchSafely {
            val folders = repo.folders.rename(folder.id, newName)
                ?: return@launchSafely ctx.toast(strings.get(R.string.msg_name_invalid))
            val renamed = folders.firstOrNull { it.id == folder.id }
            ctx.updateLibrary {
                copy(folders = folders, openFolder = if (openFolder?.id == folder.id) renamed else openFolder)
            }
            ctx.updateDialogs { copy(renamingFolder = null) }
            ctx.toast(strings.get(R.string.msg_folder_renamed))
        }
    }

    /** "Da ordinare" raccoglie i documenti delle cartelle eliminate, quindi resta. */
    fun canDeleteFolder(folder: Folder): Boolean = folder.id != FolderStore.UNSORTED_ID

    fun askDeleteFolder(folder: Folder) {
        if (!canDeleteFolder(folder)) return
        val count = library.records.count { it.folderId == folder.id }
        ctx.updateDialogs { copy(folderActions = null, confirmingDelete = DeleteRequest.Folder(folder, count)) }
    }

    /**
     * Sposta i documenti in "Da ordinare" ed elimina la cartella. Se si interrompe
     * a metà lo stato si ricarica comunque, così lo schermo mostra l'archivio com'è
     * davvero.
     */
    fun deleteFolder(folder: Folder) {
        ctx.scope.launch {
            val folders = runCatchingCancellable { repo.folders.delete(folder.id) }.getOrElse {
                ctx.toast(strings.get(R.string.msg_change_failed))
                reloadRecords()
                return@launch
            } ?: return@launch
            reloadRecords()
            val wasOpen = library.openFolder?.id == folder.id
            ctx.state.update {
                it.copy(
                    screen = if (wasOpen && it.screen == Screen.FOLDER) Screen.LIBRARY else it.screen,
                    library = it.library.copy(
                        folders = folders,
                        openFolder = if (wasOpen) null else it.library.openFolder,
                    ),
                    toast = strings.get(R.string.msg_folder_deleted),
                )
            }
        }
    }

    fun moveFolder(folder: Folder, delta: Int) {
        ctx.launchSafely {
            val folders = repo.folders.move(folder.id, delta)
            ctx.updateLibrary { copy(folders = folders) }
        }
    }

    fun askPurgeUnreadable() {
        val files = library.unreadable
        if (files.isEmpty()) return
        ctx.updateDialogs { copy(confirmingDelete = DeleteRequest.Unreadable(files)) }
    }

    /**
     * Elimina i file illeggibili confermati nel dialogo, e non quelli trovati
     * nel frattempo. Non succede mai in automatico: il guasto può essere
     * momentaneo (il Keystore non risponde) e il contenuto ancora buono,
     * mentre la cancellazione è definitiva.
     */
    fun purgeUnreadable(files: List<String>) {
        if (files.isEmpty()) return
        ctx.launchSafely {
            val removed = repo.purgeUnreadable(files)
            reloadRecords()
            ctx.toast(strings.plural(R.plurals.msg_purged, removed, removed))
        }
    }
}
