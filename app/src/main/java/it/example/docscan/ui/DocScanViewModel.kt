package it.example.docscan.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.example.docscan.data.DocumentImporter
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.ScanCache
import it.example.docscan.data.SettingsStore
import it.example.docscan.ocr.Ocr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Stato dell'app e punto d'accesso dell'interfaccia.
 *
 * Il lavoro sta nei controller: [scan] per la sessione di scansione,
 * [library] per libreria e cartelle, [documents] per i documenti in archivio,
 * [settings] per le impostazioni. Qui restano la navigazione con il tasto
 * indietro e ciò che coinvolge più controller insieme.
 */
class DocScanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private val strings = AppStrings(app) { _state.value.settings.language }
    private val ocr = Ocr()
    private val ctx = ControllerContext(
        state = _state,
        scope = viewModelScope,
        repo = DocumentRepository(app) { strings.context },
        strings = strings,
    )

    val settings = SettingsController(ctx, SettingsStore(app))
    val library = LibraryController(ctx)
    val documents = DocumentController(ctx, library, ocr)
    val scan = ScanController(ctx, library, app, ocr, ScanCache(app.cacheDir), DocumentImporter(app), settings::clearDefaultFolder)
    val pages = PageEditController(ctx, library, ocr, ScanCache(app.cacheDir))

    init {
        settings.load()
        // All'avvio, con il blocco attivo, si parte bloccati.
        _state.update { it.copy(locked = it.settings.appLock) }
        library.refresh()
        library.maintainArchive()
        scan.sweepStalePages()
    }

    // ------------------------------------------------------------------ Blocco

    private val lockPolicy = LockPolicy()

    /** Sta per aprirsi una schermata di sistema chiesta dall'app (vedi [LockPolicy]). */
    fun expectExternalReturn() = lockPolicy.expectExternalReturn()

    /** L'app è passata in background. [now] in millisecondi monotoni. */
    fun onAppHidden(now: Long) = lockPolicy.onLeave(now)

    /** L'app è di nuovo attiva (vedi [LockPolicy.onResume]). */
    fun onAppResumed() = lockPolicy.onResume()

    /** L'app è tornata in primo piano: si blocca se la regola lo chiede. */
    fun onAppShown(now: Long) {
        if (lockPolicy.onReturn(now, _state.value.settings.appLock)) _state.update { it.copy(locked = true) }
    }

    /** Identità verificata dall'Activity. */
    fun unlock() = _state.update { it.copy(locked = false) }

    /**
     * Tasto indietro: chiude prima il livello più interno. Il pannello di
     * salvataggio torna indietro di un passo alla volta e non si chiude mentre
     * salva. La selezione si annulla prima di lasciare la schermata. La ricerca si azzera prima di uscire dalla libreria. Da un
     * documento aperto in una cartella si torna alla cartella.
     */
    fun goBack() {
        val s = _state.value
        val d = s.dialogs
        when {
            s.scan.importing -> scan.cancelImport()
            s.pageEdit?.confirmDiscard == true -> pages.cancelDiscard()
            s.screen == Screen.PAGE_EDIT -> pages.close()
            d.confirmingDelete != null -> cancelDelete()
            d.renaming != null -> documents.cancelRename()
            d.renamingFolder != null -> library.cancelFolderRename()
            d.creatingFolder -> library.cancelFolderCreate()
            d.moving.isNotEmpty() -> documents.cancelMove()
            d.actionsFor != null -> documents.hideActions()
            d.showSettings -> settings.closeSettings()
            s.scan.exportStage == ExportStage.BUSY -> Unit
            s.scan.exportStage == ExportStage.FOLDERS -> scan.backToDestinations()
            s.scan.exportStage != ExportStage.CLOSED -> scan.closeExport()
            s.scan.showModes -> scan.closeScanModes()
            s.library.selected.isNotEmpty() -> library.clearSelection()
            s.screen == Screen.LIBRARY && s.library.query.isNotBlank() -> library.setQuery("")
            s.screen == Screen.DETAIL && s.library.openFolder != null -> _state.update {
                it.copy(screen = Screen.FOLDER, library = it.library.copy(openDoc = null))
            }
            s.screen == Screen.FOLDER -> library.closeFolder()
            else -> backToLibrary()
        }
    }

    /**
     * Torna alla libreria chiudendo cartella e documento. Una scansione in
     * revisione si scarta con le sue pagine. Durante il salvataggio non
     * succede nulla, perché il salvataggio sta ancora leggendo quelle pagine.
     */
    fun backToLibrary() {
        if (_state.value.scan.exportStage == ExportStage.BUSY) return
        if (_state.value.scan.pending != null) scan.discardScan()
        _state.update {
            it.copy(screen = Screen.LIBRARY, library = it.library.copy(openDoc = null, openFolder = null))
        }
    }

    /** Chiude il dialogo di conferma senza eliminare nulla. */
    fun cancelDelete() = ctx.updateDialogs { copy(confirmingDelete = null) }

    /** Esegue l'eliminazione confermata nel dialogo. */
    fun confirmDelete() {
        val request = _state.value.dialogs.confirmingDelete ?: return
        cancelDelete()
        when (request) {
            is DeleteRequest.Documents -> documents.trashDocuments(request.records)
            is DeleteRequest.Forever -> documents.deleteForever(request.records)
            is DeleteRequest.Folder -> library.deleteFolder(request.folder)
            is DeleteRequest.Unreadable -> library.purgeUnreadable(request.files)
        }
    }

    /** Toglie il messaggio dallo stato, dopo che è stato mostrato. */
    fun consumeToast() = _state.update { it.copy(toast = null) }

    /**
     * Toglie le Uri da condividere, così il selettore non si riapre a ogni
     * ricomposizione.
     */
    fun consumeShare() = _state.update { it.copy(pendingShareUris = emptyList()) }

    /** Come [consumeShare], per "Apri con…". */
    fun consumeOpen() = _state.update { it.copy(pendingOpenUri = null) }

    /**
     * Cancella i PDF decifrati per condividere o aprire con un'altra app.
     * L'Activity la chiama all'avvio, quando cambia schermata o documento e
     * quando l'app si blocca. Al rientro in primo piano no: chi condivide o
     * firma passa spesso da un'app all'altra, e l'altra app può leggere il
     * file anche più tardi.
     */
    fun clearShareCache() = ctx.repo.clearShareCache()

    override fun onCleared() {
        scan.deletePagesNow()
        ocr.close()
        super.onCleared()
    }
}
