package it.example.docscan.ui

import android.os.Process
import android.os.SystemClock
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.Folder
import it.example.docscan.data.Timing
import it.example.docscan.data.logProblem
import it.example.docscan.data.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Libreria e cartelle: cosa si vede, come si filtra, e le operazioni sulle
 * cartelle. Tiene anche il caricamento dell'archivio, che gli altri
 * controller usano dopo ogni modifica.
 */
class LibraryController(private val ctx: ControllerContext) {

    private val repo get() = ctx.repo
    private val strings get() = ctx.strings
    private val library get() = ctx.state.value.library

    /** L'ultimo caricamento completo partito: chi deve venire dopo lo aspetta. */
    private var refreshJob: Job? = null

    /**
     * Ricarica cartelle e documenti insieme, con una sola lettura dell'archivio.
     *
     * Tutto in sottofondo, aggiornamento dello stato compreso: lo stato si può
     * aggiornare da qualunque thread, e all'avvio quello principale è occupato
     * a costruire la prima schermata, che intanto aspetta proprio questi dati.
     */
    fun refresh() {
        refreshJob = ctx.scope.launch(Dispatchers.IO) {
            val start = System.nanoTime()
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
                    unreadable = loaded.archive.unreadable,
                )
            }
            if (Timing.enabled) {
                val sinceProcess = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()
                Timing.log("libreria nello stato: ${Timing.ms(start)} ms, $sinceProcess ms dall'avvio del processo")
            }
        }
    }

    /**
     * Chiude le modifiche pagine rimaste a metà e porta al formato di
     * cifratura nuovo i metadati scritti dalle versioni precedenti. In
     * sottofondo e dopo il caricamento della libreria, per non farla
     * aspettare: se non riesce, i file restano come sono e ci si riprova al
     * prossimo avvio.
     */
    fun upgradeArchive() {
        val after = refreshJob
        ctx.scope.launch {
            after?.join()
            runCatchingCancellable { repo.recoverPageEdits() }.onFailure { logProblem("page edit recovery failed", it) }
            runCatchingCancellable { repo.upgradeMetadata() }.onFailure { logProblem("metadata upgrade failed", it) }
        }
    }

    /**
     * Ricarica i documenti, insieme all'elenco dei file illeggibili.
     * Unico punto di caricamento: dopo ogni modifica all'archivio lo stato si
     * ricarica da qui.
     */
    suspend fun reloadRecords() {
        val archive = runCatchingCancellable { repo.loadArchive() }
            .getOrDefault(DocumentRepository.ArchiveContents(emptyList(), emptyList()))
        ctx.updateLibrary { copy(loaded = true, records = archive.records, unreadable = archive.unreadable) }
    }

    // ------------------------------------------------------------ Navigazione

    fun setQuery(query: String) = ctx.updateLibrary { copy(query = query) }

    fun setFilter(folderId: String) = ctx.updateLibrary { copy(filter = folderId) }

    fun toggleEditing() = ctx.updateLibrary { copy(editing = !editing) }

    fun openFolder(folder: Folder) = ctx.state.update {
        it.copy(screen = Screen.FOLDER, library = it.library.copy(openFolder = folder))
    }

    fun closeFolder() = ctx.state.update {
        it.copy(screen = Screen.LIBRARY, library = it.library.copy(openFolder = null))
    }

    fun setSortField(field: SortField) = ctx.updateLibrary { copy(sortField = field) }

    fun toggleSortDirection() = ctx.updateLibrary { copy(sortAscending = !sortAscending) }

    // ---------------------------------------------------------------- Cartelle

    fun startFolderCreate() = ctx.updateDialogs { copy(creatingFolder = true) }

    fun cancelFolderCreate() = ctx.updateDialogs { copy(creatingFolder = false) }

    fun startFolderRename(folder: Folder) = ctx.updateDialogs { copy(renamingFolder = folder) }

    fun cancelFolderRename() = ctx.updateDialogs { copy(renamingFolder = null) }

    /**
     * Errore da mostrare nel dialogo del nome, o null se il nome va bene.
     * Il confronto è sul nome mostrato, come nel repository: le cartelle
     * predefinite hanno il nome nella chiave tradotta, non nel campo `name`.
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
            val folders = repo.addFolder(name) ?: return@launchSafely ctx.toast(strings.get(R.string.msg_name_invalid))
            ctx.updateLibrary { copy(folders = folders) }
            ctx.updateDialogs { copy(creatingFolder = false) }
            ctx.toast(strings.get(R.string.msg_folder_created, name.trim()))
        }
    }

    /**
     * Rinomina una cartella. La cartella aperta è una copia presa all'apertura,
     * quindi si aggiorna anche lei. Il filtro lavora sugli id e resta valido.
     */
    fun renameFolder(folder: Folder, newName: String) {
        ctx.launchSafely {
            val folders = repo.renameFolder(folder.id, newName)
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
    fun canDeleteFolder(folder: Folder): Boolean = folder.id != DocumentRepository.FOLDER_UNSORTED

    /** Chiede conferma, dicendo quanti documenti verranno spostati. */
    fun askDeleteFolder(folder: Folder) {
        if (!canDeleteFolder(folder)) return
        val count = library.records.count { it.folderId == folder.id }
        ctx.updateDialogs { copy(confirmingDelete = DeleteRequest.Folder(folder, count)) }
    }

    /**
     * Elimina una cartella e sposta i suoi documenti in "Da ordinare": chi
     * riordina l'archivio non si aspetta di perdere scansioni. Filtro e
     * cartella aperta che puntavano alla cartella eliminata tornano a "tutte".
     *
     * Se si interrompe a metà, i documenti già spostati restano in "Da
     * ordinare" e la cartella resta: si ricarica comunque, così lo schermo
     * mostra com'è davvero l'archivio.
     */
    fun deleteFolder(folder: Folder) {
        ctx.scope.launch {
            val folders = runCatchingCancellable { repo.deleteFolder(folder.id) }.getOrElse {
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
                        filter = if (it.library.filter == folder.id) LibraryUi.FILTER_ALL else it.library.filter,
                        openFolder = if (wasOpen) null else it.library.openFolder,
                    ),
                    toast = strings.get(R.string.msg_folder_deleted),
                )
            }
        }
    }

    /** Sposta una cartella di una posizione nell'elenco. */
    fun moveFolder(folder: Folder, delta: Int) {
        ctx.launchSafely {
            val folders = repo.moveFolder(folder.id, delta)
            ctx.updateLibrary { copy(folders = folders) }
        }
    }

    // ---------------------------------------------------- File danneggiati

    /** Chiede conferma per i file illeggibili di adesso, quelli che il dialogo conterà. */
    fun askPurgeUnreadable() {
        val files = library.unreadable
        if (files.isEmpty()) return
        ctx.updateDialogs { copy(confirmingDelete = DeleteRequest.Unreadable(files)) }
    }

    /**
     * Elimina i file illeggibili confermati nel dialogo, non quelli trovati
     * nel frattempo. Mai in automatico: il guasto può essere passeggero (il
     * Keystore non risponde) e il contenuto ancora buono, mentre cancellarli è
     * definitivo.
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
