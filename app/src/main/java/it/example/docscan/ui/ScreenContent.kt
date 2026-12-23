package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import it.example.docscan.R
import it.example.docscan.ui.detail.DetailScreen
import it.example.docscan.ui.detail.PageEditorScreen
import it.example.docscan.ui.folder.FolderScreen
import it.example.docscan.ui.library.LibraryScreen
import it.example.docscan.ui.review.ReviewScreen
import it.example.docscan.ui.trash.TrashScreen
import it.example.docscan.ui.trash.openFromTrashIcon

/** Il contenuto di [screen]. Mentre la schermata esce, [state] è l'ultimo che la riguardava. */
@Composable
fun ScreenContent(screen: Screen, state: UiState, vm: DocScanViewModel, system: SystemActions) {
    val selectionActions = SelectionActions(
        onClear = vm.library::clearSelection,
        onMove = { vm.documents.startMove(state.library.selectedRecords) },
        onShare = { vm.documents.shareDocuments(state.library.selectedRecords) },
        onDelete = { vm.documents.askDelete(state.library.selectedRecords) },
    )
    // Con la barra colorata lo spazio sotto l'orologio lo riempie la schermata,
    // che così arriva fino in cima.
    val bars = if (screen == Screen.DETAIL || screen == Screen.FOLDER) {
        WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    } else {
        WindowInsets.systemBars
    }
    Box(
        Modifier
            .fillMaxSize()
            // Cartella e cestino si aprono sopra la schermata iniziale, che dietro deve
            // restare visibile: lo sfondo lo mettono da sé.
            .then(
                when (screen) {
                    Screen.FOLDER -> Modifier
                    Screen.TRASH -> Modifier.openFromTrashIcon()
                    else -> Modifier.background(MaterialTheme.colorScheme.surface)
                },
            )
            // Solo le barre di sistema. La tastiera la gestisce ogni schermata,
            // perché non tutte devono spostare tutto il contenuto verso l'alto.
            .windowInsetsPadding(bars)
            .consumeWindowInsets(bars),
    ) {
        when (screen) {
            Screen.LIBRARY -> LibraryScreen(
                library = state.library,
                playOpening = !vm.openingPlayed,
                onOpeningPlayed = vm::onOpeningPlayed,
                loadThumb = vm.documents::thumbnail,
                onQueryChange = vm.library::setQuery,
                onOpenDocument = vm.documents::openDocument,
                onDocumentActions = vm.documents::showActions,
                onOpenFolder = vm.library::openFolder,
                onFolderActions = vm.library::showFolderActions,
                onCreateFolder = vm.library::startFolderCreate,
                onPurgeUnreadable = vm.library::askPurgeUnreadable,
                onOpenSettings = vm.settings::openSettings,
                onToggleSelected = vm.library::toggleSelected,
                selectionActions = selectionActions,
                onOpenTrash = vm.library::openTrash,
                onScan = vm.scan::openScanModes,
            )

            Screen.TRASH -> TrashScreen(
                documents = state.library.trash,
                loadThumb = vm.documents::thumbnail,
                onBack = vm::goBack,
                onRestore = vm.documents::askRestore,
                onDeleteForever = vm.documents::askDeleteForever,
            )

            Screen.FOLDER -> {
                val folder = state.library.openFolder
                if (folder == null) {
                    LaunchedEffect(Unit) { vm.backToLibrary() }
                } else {
                    FolderScreen(
                        folder = folder,
                        documents = remember(state.library) { state.library.folderDocuments() },
                        loadThumb = vm.documents::thumbnail,
                        sortField = state.library.sortField,
                        sortAscending = state.library.sortAscending,
                        onBack = vm.library::closeFolder,
                        onFolderActions = { vm.library.showFolderActions(folder) },
                        onSortFieldChange = vm.library::setSortField,
                        onToggleDirection = vm.library::toggleSortDirection,
                        onOpenDocument = vm.documents::openDocument,
                        onDocumentActions = vm.documents::showActions,
                        selected = state.library.selected,
                        onToggleSelected = vm.library::toggleSelected,
                        selectionActions = selectionActions,
                    )
                }
            }

            Screen.REVIEW -> ReviewScreen(
                pending = state.scan.pending,
                busy = state.scan.busy,
                exportStage = state.scan.exportStage,
                folders = state.library.folders,
                onBack = vm.scan::discardScan,
                onFileNameChange = vm.scan::setFileName,
                onOpenExport = vm.export::openExport,
                onCloseExport = vm.export::closeExport,
                onShowFolders = vm.export::showFolderPicker,
                onBackToDestinations = vm.export::backToDestinations,
                onSaveToFolder = vm.export::saveToFolder,
                onShare = vm.export::shareScan,
                onFitModeChange = vm.scan::setFitMode,
                onReadTextChange = vm.scan::setReadText,
                captureLabel = if (state.scan.mode.isTwoSided && !state.scan.bothSidesCaptured) {
                    stringResource(R.string.scan_back)
                } else {
                    null
                },
                onExportExternal = {
                    val saved = vm.settings.defaultFolderUri()
                    if (saved != null) vm.export.exportToDefaultFolder(saved.toUri())
                    else vm.export.requestExternalExport()
                },
                onSelectPage = vm.scan::selectPage,
                onRemovePage = vm.scan::removePage,
                onAddPages = system::startScan,
            )

            Screen.PAGE_EDIT -> {
                val edit = state.pageEdit
                if (edit == null) {
                    LaunchedEffect(Unit) { vm.backToLibrary() }
                } else {
                    PageEditorScreen(
                        ui = edit,
                        toast = state.toast,
                        loadThumb = vm.pages::thumbnail,
                        onToggle = vm.pages::toggle,
                        onMoveTo = vm.pages::moveTo,
                        onMove = vm.pages::move,
                        onRotate = vm.pages::rotate,
                        onRetake = vm.pages::requestRetake,
                        onDelete = vm.pages::delete,
                        onAdd = vm.pages::requestAdd,
                        onDone = vm.pages::done,
                        onClose = vm.pages::close,
                        onCancelDiscard = vm.pages::cancelDiscard,
                        onDiscard = vm.pages::discard,
                    )
                }
            }

            Screen.DETAIL -> {
                val doc = state.library.openDoc
                if (doc == null) {
                    LaunchedEffect(Unit) { vm.backToLibrary() }
                } else {
                    DetailScreen(
                        record = doc,
                        toast = state.toast,
                        scroll = state.settings.pageScroll,
                        preview = vm.documents.readyThumbnail(doc),
                        loadPage = { index -> vm.documents.pageBitmap(doc, index) },
                        loadTexts = { vm.documents.pageTexts(doc) },
                        loadPdfSize = { vm.documents.pdfSize(doc) },
                        folderName = state.library.folders
                            .firstOrNull { it.id == doc.folderId }
                            ?.let { folderName(it) }
                            .orEmpty(),
                        readingText = state.library.readingTextOf == doc.id,
                        onBack = vm::goBack,
                        onReadText = { vm.documents.readText(doc) },
                        onOpenWith = { vm.documents.openWith(doc) },
                        onShare = { vm.documents.shareDocuments(listOf(doc)) },
                        onRename = { vm.documents.startRename(doc) },
                        onMove = { vm.documents.startMove(listOf(doc)) },
                        onEditPages = { vm.pages.start(doc) },
                        onDelete = { vm.documents.askDelete(listOf(doc)) },
                    )
                }
            }
        }
    }
}
