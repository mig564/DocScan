package it.example.docscan.ui

import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.Folder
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

    /** L'ultimo caricamento completo avviato, che il lavoro successivo aspetta. */
    private var refreshJob: Job? = null

    /**
     * Ricarica cartelle e documenti insieme, con una sola lettura dell'archivio.
     *
     * Anche l'aggiornamento dello stato avviene in sottofondo. Lo stato si può
     * aggiornare da qualunque thread, e all'avvio il thread principale è
     * occupato a costruire la prima schermata, che aspetta proprio questi dati.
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
     * Chiude le modifiche pagine rimaste a metà e svuota il cestino dai
     * documenti scaduti. Parte in sottofondo dopo il
     * caricamento della libreria, per non rallentarlo; quello che non riesce
     * si riprova al prossimo avvio.
     */
    fun maintainArchive() {
        val after = refreshJob
        ctx.scope.launch {
            after?.join()
            runCatchingCancellable { repo.recoverPageEdits() }.onFailure { logProblem("page edit recovery failed", it) }
            val purged = runCatchingCancellable { repo.purgeExpiredTrash() }
                .onFailure { logProblem("trash not purged", it) }.getOrDefault(0)
            if (purged > 0) reloadRecords()
        }
    }

    /**
     * Ricarica i documenti e l'elenco dei file illeggibili. Dopo ogni modifica
     * all'archivio lo stato si ricarica da qui. Dalla selezione escono i
     * documenti che non ci sono più.
     */
    suspend fun reloadRecords() {
        val archive = runCatchingCancellable { repo.loadArchive() }
            .getOrDefault(DocumentRepository.ArchiveContents())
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

    // ------------------------------------------------------------ Navigazione

    /**
     * Cambia il testo cercato. Con un testo vuoto tornano visibili tutti i
     * documenti. La selezione si annulla, perché potrebbe contenere documenti
     * che non si vedono più.
     */
    fun setQuery(query: String) = ctx.updateLibrary { copy(query = query, selected = emptySet()) }

    /** Mostra solo la cartella [folderId], o tutte con [LibraryUi.FILTER_ALL]. Annulla la selezione. */
    fun setFilter(folderId: String) = ctx.updateLibrary { copy(filter = folderId, selected = emptySet()) }

    /** Entra o esce dalla modifica delle cartelle. */
    fun toggleEditing() = ctx.updateLibrary { copy(editing = !editing, selected = emptySet()) }

    /** Apre il cestino. */
    fun openTrash() = ctx.state.update {
        it.copy(screen = Screen.TRASH, library = it.library.copy(selected = emptySet()))
    }

    // -------------------------------------------------------------- Selezione

    /** Inizia una selezione da [record], scelto nel menu delle azioni. */
    fun startSelection(record: DocumentRecord) = ctx.state.update {
        it.copy(
            library = it.library.copy(selected = setOf(record.id), editing = false),
            dialogs = it.dialogs.copy(actionsFor = null),
        )
    }

    /** Aggiunge o toglie [record] dalla selezione. Tolto l'ultimo, la selezione finisce. */
    fun toggleSelected(record: DocumentRecord) = ctx.updateLibrary {
        copy(selected = if (record.id in selected) selected - record.id else selected + record.id)
    }

    /** Annulla la selezione. */
    fun clearSelection() = ctx.updateLibrary { copy(selected = emptySet()) }

    /** Apre [folder] a schermo intero. */
    fun openFolder(folder: Folder) = ctx.state.update {
        it.copy(screen = Screen.FOLDER, library = it.library.copy(openFolder = folder, selected = emptySet()))
    }

    /** Chiude la cartella e torna alla libreria. */
    fun closeFolder() = ctx.state.update {
        it.copy(screen = Screen.LIBRARY, library = it.library.copy(openFolder = null, selected = emptySet()))
    }

    /** Sceglie se ordinare i documenti per nome o per data di modifica. */
    fun setSortField(field: SortField) = ctx.updateLibrary { copy(sortField = field) }

    /** Inverte l'ordine, da crescente a decrescente o viceversa. */
    fun toggleSortDirection() = ctx.updateLibrary { copy(sortAscending = !sortAscending) }

    // ---------------------------------------------------------------- Cartelle

    /** Apre il dialogo per una nuova cartella. */
    fun startFolderCreate() = ctx.updateDialogs { copy(creatingFolder = true) }

    /** Chiude il dialogo della nuova cartella senza crearla. */
    fun cancelFolderCreate() = ctx.updateDialogs { copy(creatingFolder = false) }

    /** Apre il dialogo per rinominare [folder]. */
    fun startFolderRename(folder: Folder) = ctx.updateDialogs { copy(renamingFolder = folder) }

    /** Chiude il dialogo di rinomina della cartella senza cambiarla. */
    fun cancelFolderRename() = ctx.updateDialogs { copy(renamingFolder = null) }

    /**
     * Errore da mostrare nel dialogo del nome, o null se il nome va bene.
     * Come nel repository, il confronto usa il nome mostrato, perché le
     * cartelle predefinite hanno il nome nella chiave tradotta e `name` vuoto.
     *
     * @param exceptId la cartella che si sta rinominando, che può tenere il suo
     *   nome
     * @return il messaggio già tradotto, per un nome vuoto o già usato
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

    /**
     * Crea una cartella, chiude il dialogo e mostra un messaggio. Se il nome è
     * vuoto o già usato, il dialogo resta aperto.
     */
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

    /**
     * Vero se [folder] si può eliminare. Non si può solo per "Da ordinare", che
     * raccoglie i documenti delle cartelle eliminate.
     */
    fun canDeleteFolder(folder: Folder): Boolean = folder.id != DocumentRepository.FOLDER_UNSORTED

    /** Chiede conferma, dicendo quanti documenti verranno spostati. */
    fun askDeleteFolder(folder: Folder) {
        if (!canDeleteFolder(folder)) return
        val count = library.records.count { it.folderId == folder.id }
        ctx.updateDialogs { copy(confirmingDelete = DeleteRequest.Folder(folder, count)) }
    }

    /**
     * Elimina una cartella e sposta i suoi documenti in "Da ordinare", perché
     * chi riordina l'archivio non si aspetta di perdere scansioni. Se il filtro
     * o la cartella aperta erano quella eliminata, si torna a "tutte".
     *
     * Se l'operazione si interrompe a metà, i documenti già spostati restano
     * in "Da ordinare" e la cartella resta. Lo stato si ricarica comunque,
     * così lo schermo mostra l'archivio com'è davvero.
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

    /** Chiede conferma per i file illeggibili presenti adesso, che sono quelli contati nel dialogo. */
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
