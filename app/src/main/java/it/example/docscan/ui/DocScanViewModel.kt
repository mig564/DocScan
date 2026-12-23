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
import java.util.UUID

/**
 * Stato dell'app. Il lavoro sta nei controller; qui restano la navigazione e ciò
 * che ne coinvolge più d'uno.
 */
class DocScanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    /** Cambia a ogni avvio dell'app. Resta uguale in background e girando il telefono. */
    val session = UUID.randomUUID().toString()

    /** Vero dopo che la schermata iniziale è entrata con la sua animazione, una volta per avvio. */
    var openingPlayed = false
        private set

    fun onOpeningPlayed() {
        openingPlayed = true
    }

    private val strings = AppStrings(app) { _state.value.settings.language }
    private val ocr = Ocr()
    private val scanCache = ScanCache(app.cacheDir)
    private val ctx = ControllerContext(
        state = _state,
        scope = viewModelScope,
        repo = DocumentRepository(app) { strings.context },
        strings = strings,
    )

    val settings = SettingsController(ctx, SettingsStore(app))
    val library = LibraryController(ctx)
    val documents = DocumentController(ctx, library, ocr)
    private val scanPages = ScanPages(ctx, scanCache)
    val scan = ScanController(ctx, app, ocr, scanPages, DocumentImporter(app))
    val export = ScanExportController(
        ctx = ctx,
        library = library,
        appContext = app,
        scanPages = scanPages,
        forgetDefaultFolder = settings::clearDefaultFolder,
        prepareThumbnail = { documents.thumbnail(it) },
    )
    val pages = PageEditController(ctx, library, ocr, scanCache)

    init {
        settings.load()
        // All'avvio, con il blocco attivo, si parte bloccati.
        _state.update { it.copy(locked = it.settings.appLock) }
        library.refresh()
        library.maintainArchive()
        scanPages.sweepStale()
    }

    private val lockPolicy = LockPolicy()

    fun expectExternalReturn() = lockPolicy.expectExternalReturn()

    /** [now] in millisecondi monotoni. */
    fun onAppHidden(now: Long) = lockPolicy.onLeave(now)

    fun onAppResumed() = lockPolicy.onResume()

    fun onAppShown(now: Long) {
        if (lockPolicy.onReturn(now, _state.value.settings.appLock)) {
            _state.update { it.copy(locked = true) }
            documents.clearThumbnails()
        }
    }

    fun unlock() = _state.update { it.copy(locked = false) }

    /**
     * Chiude prima il livello più interno: un passo del salvataggio, la selezione,
     * la ricerca, poi la schermata. Mentre salva non si chiude nulla.
     */
    fun goBack() {
        val s = _state.value
        val d = s.dialogs
        when {
            s.scan.importing -> scan.cancelImport()
            s.pageEdit?.confirmDiscard == true -> pages.cancelDiscard()
            s.screen == Screen.PAGE_EDIT -> pages.close()
            d.confirmingDelete != null -> cancelDelete()
            d.confirmingRestore != null -> documents.cancelRestore()
            d.renaming != null -> documents.cancelRename()
            d.renamingFolder != null -> library.cancelFolderRename()
            d.creatingFolder -> library.cancelFolderCreate()
            d.moving.isNotEmpty() -> documents.cancelMove()
            d.folderActions != null -> library.hideFolderActions()
            d.actionsFor != null -> documents.hideActions()
            d.showSettings -> settings.closeSettings()
            s.scan.exportStage == ExportStage.BUSY -> Unit
            s.scan.exportStage == ExportStage.FOLDERS -> export.backToDestinations()
            s.scan.exportStage != ExportStage.CLOSED -> export.closeExport()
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

    fun cancelDelete() = ctx.updateDialogs { copy(confirmingDelete = null) }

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

    fun consumeToast() = _state.update { it.copy(toast = null) }

    /**
     * Toglie le Uri da condividere, così il selettore non si riapre a ogni
     * ricomposizione.
     */
    fun consumeShare() = _state.update { it.copy(pendingShareUris = emptyList()) }

    fun consumeOpen() = _state.update { it.copy(pendingOpenUri = null) }

    /**
     * Cancella i PDF decifrati per condividere o aprire con un'altra app.
     * L'Activity la chiama all'avvio, quando cambia schermata o documento e
     * quando l'app si blocca. Al rientro in primo piano no: chi condivide o
     * firma passa spesso da un'app all'altra, e l'altra app può leggere il
     * file anche più tardi.
     */
    fun clearShareCache() = ctx.repo.pdf.clearShareCache()

    override fun onCleared() {
        scanPages.deleteAllNow()
        ocr.close()
        super.onCleared()
    }
}
