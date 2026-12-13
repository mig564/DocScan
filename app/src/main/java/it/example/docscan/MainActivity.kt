package it.example.docscan

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.withLanguage
import it.example.docscan.ui.DeleteConfirmDialog
import it.example.docscan.ui.DocScanViewModel
import it.example.docscan.ui.DocumentActionsSheet
import it.example.docscan.ui.FolderPickerSheet
import it.example.docscan.ui.NameDialog
import it.example.docscan.ui.RenameDialog
import it.example.docscan.ui.Screen
import it.example.docscan.ui.WithLanguage
import it.example.docscan.ui.detail.DetailScreen
import it.example.docscan.ui.folder.FolderScreen
import it.example.docscan.ui.folderDocuments
import it.example.docscan.ui.folderName
import it.example.docscan.ui.library.LibraryScreen
import it.example.docscan.ui.review.ReviewScreen
import it.example.docscan.ui.scan.ScanModeSheet
import it.example.docscan.ui.settings.SettingsScreen
import it.example.docscan.ui.shelves
import it.example.docscan.ui.theme.DocScanTheme
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val vm: DocScanViewModel by viewModels()

    /**
     * Lo scanner di ML Kit ha una sua interfaccia a schermo intero, non
     * personalizzabile. Il limite di pagine dipende dalla modalità: le carte ne
     * acquisiscono una per sessione, così fronte e retro finiscono negli slot
     * giusti.
     */
    private fun scannerOptions(pageLimit: Int) = GmsDocumentScannerOptions.Builder()
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
        .setGalleryImportAllowed(true)
        .setPageLimit(pageLimit)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
        .build()

    private val scanLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        val scan = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
        if (scan == null) {
            // Annullato. Se c'era già una revisione in corso l'utente stava
            // aggiungendo pagine: restiamo lì, altrimenti perderebbe il lavoro fatto.
            if (vm.state.value.scan.pending == null) vm.backToLibrary()
            return@registerForActivityResult
        }
        val pages: List<Uri> = scan.pages.orEmpty().mapNotNull { it.imageUri }
        if (pages.isEmpty()) return@registerForActivityResult
        vm.scan.onScanned(pages)
    }

    /**
     * Esportazione fuori dalla sandbox tramite SAF.
     * Il selettore di sistema copre Download, scheda SD e qualsiasi provider
     * installato, senza richiedere alcun permesso runtime.
     */
    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) vm.scan.onExternalDestinationChosen(uri)
        else vm.scan.closeExport()
    }

    /**
     * Selettore di cartella SAF. takePersistableUriPermission è obbligatorio:
     * senza, il permesso scade alla chiusura dell'app. Se il sistema non lo
     * concede, la cartella non diventa predefinita: al prossimo avvio ogni
     * esportazione fallirebbe.
     */
    private val folderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null) return@registerForActivityResult
        val granted = runCatching {
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (!granted) {
            Toast.makeText(
                this,
                appLanguageContext().getString(R.string.msg_folder_permission_failed),
                Toast.LENGTH_LONG,
            ).show()
            return@registerForActivityResult
        }
        val label = SettingsStore(appLanguageContext())
            .prettyLabel(DocumentsContract.getTreeDocumentId(treeUri))
        vm.settings.setDefaultFolder(treeUri, label)
    }

    /** Costruisce l'interfaccia e collega gli overlay alle schermate. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()

            WithLanguage(state.settings.language) {
                DocScanTheme(
                    themeMode = state.settings.themeMode,
                    accent = state.settings.accent,
                    cardStyle = state.settings.cardStyle,
                ) {

                    // I toast del design sono transitori: si spengono da soli.
                    LaunchedEffect(state.toast) {
                        if (state.toast != null) {
                            delay(4.seconds)
                            vm.consumeToast()
                        }
                    }

                    // L'Activity consuma la Uri e lancia l'intent: il ViewModel non
                    // ha bisogno di conoscere il Context dell'Activity.
                    LaunchedEffect(state.pendingShareUri) {
                        state.pendingShareUri?.let {
                            startShare(it.toUri())
                            vm.consumeShare()
                        }
                    }

                    // Stesso schema della condivisione: lo ScanController prepara il
                    // nome definitivo, l'Activity apre il selettore.
                    LaunchedEffect(state.scan.pendingExportName) {
                        state.scan.pendingExportName?.let {
                            exportLauncher.launch(it)
                            vm.scan.consumeExportName()
                        }
                    }

                    BackHandler(enabled = state.canGoBack) { vm.goBack() }

                    // La Surface riempie tutta la finestra, quindi il colore del
                    // tema arriva anche dietro la barra di stato: niente banda
                    // bianca in alto. L'inset lo prende solo il contenuto.
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                // Solo le barre di sistema: la tastiera la gestisce
                                // ogni schermata per conto suo, perché non tutte
                                // devono spostare tutto il contenuto verso l'alto.
                                .windowInsetsPadding(WindowInsets.systemBars)
                                .consumeWindowInsets(WindowInsets.systemBars),
                        ) {
                            when (state.screen) {
                                Screen.LIBRARY -> LibraryScreen(
                                    library = state.library,
                                    shelves = remember(state.library) { state.library.shelves() },
                                    onQueryChange = vm.library::setQuery,
                                    onFilterChange = vm.library::setFilter,
                                    onToggleEditing = vm.library::toggleEditing,
                                    onOpenDocument = vm.documents::openDocument,
                                    onDeleteFolder = vm.library::askDeleteFolder,
                                    onMoveFolder = vm.library::moveFolder,
                                    onRenameFolder = vm.library::startFolderRename,
                                    onPurgeUnreadable = vm.library::askPurgeUnreadable,
                                    onCreateFolder = vm.library::startFolderCreate,
                                    onOpenSettings = vm.settings::openSettings,
                                    onOpenFolder = vm.library::openFolder,
                                    onDocumentActions = vm.documents::showActions,
                                    onScan = vm.scan::openScanModes,
                                )

                                Screen.FOLDER -> {
                                    val folder = state.library.openFolder
                                    if (folder == null) {
                                        LaunchedEffect(Unit) { vm.backToLibrary() }
                                    } else {
                                        FolderScreen(
                                            folder = folder,
                                            documents = remember(state.library) { state.library.folderDocuments() },
                                            sortField = state.library.sortField,
                                            sortAscending = state.library.sortAscending,
                                            onBack = vm.library::closeFolder,
                                            onSortFieldChange = vm.library::setSortField,
                                            onToggleDirection = vm.library::toggleSortDirection,
                                            onOpenDocument = vm.documents::openDocument,
                                            onDocumentActions = vm.documents::showActions,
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
                                    onOpenExport = vm.scan::openExport,
                                    onCloseExport = vm.scan::closeExport,
                                    onShowFolders = vm.scan::showFolderPicker,
                                    onBackToDestinations = vm.scan::backToDestinations,
                                    onSaveToFolder = vm.scan::saveToFolder,
                                    onShare = vm.scan::shareScan,
                                    onFitModeChange = vm.scan::setFitMode,
                                    captureLabel = if (state.scan.mode.isTwoSided && !state.scan.bothSidesCaptured) {
                                        stringResource(R.string.scan_back)
                                    } else {
                                        null
                                    },
                                    onExportExternal = {
                                        val saved = vm.settings.defaultFolderUri()
                                        if (saved != null) vm.scan.exportToDefaultFolder(saved.toUri())
                                        else vm.scan.requestExternalExport()
                                    },
                                    onSelectPage = vm.scan::selectPage,
                                    onRemovePage = vm.scan::removePage,
                                    onAddPages = ::startScan,
                                )

                                Screen.DETAIL -> {
                                    val doc = state.library.openDoc
                                    if (doc == null) {
                                        LaunchedEffect(Unit) { vm.backToLibrary() }
                                    } else {
                                        DetailScreen(
                                            record = doc,
                                            toast = state.toast,
                                            loadPage = { index -> vm.documents.pageBitmap(doc, index) },
                                            onBack = vm::goBack,
                                            onFieldChange = { i, value -> vm.documents.updateField(doc, i, value) },
                                            onFieldAdd = { l, v -> vm.documents.addField(doc, l, v) },
                                            onFieldRemove = { i -> vm.documents.removeField(doc, i) },
                                            onDelete = { vm.documents.askDeleteDocument(doc) },
                                            onShare = { vm.documents.shareDocument(doc) },
                                            onCopyAll = { vm.documents.copyAllText(doc) },
                                            onConfirmAll = { vm.documents.confirmAllFields(doc) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val dialogs = state.dialogs

                    dialogs.renamingFolder?.let { folder ->
                        NameDialog(
                            title = stringResource(R.string.rename_folder_action),
                            initial = folderName(folder),
                            validate = { vm.library.folderNameError(it, exceptId = folder.id) },
                            onConfirm = { vm.library.renameFolder(folder, it) },
                            onDismiss = vm.library::cancelFolderRename,
                        )
                    }

                    if (dialogs.creatingFolder) {
                        NameDialog(
                            title = stringResource(R.string.new_folder),
                            initial = "",
                            confirmLabel = stringResource(R.string.add),
                            validate = { vm.library.folderNameError(it) },
                            onConfirm = vm.library::createFolder,
                            onDismiss = vm.library::cancelFolderCreate,
                        )
                    }

                    dialogs.movingDoc?.let { doc ->
                        FolderPickerSheet(
                            title = stringResource(R.string.move_to),
                            subtitle = doc.title,
                            folders = state.library.folders,
                            currentFolderId = doc.folderId,
                            onPick = { vm.documents.moveDocument(doc, it) },
                            onDismiss = vm.documents::cancelMove,
                        )
                    }

                    if (state.scan.showModes) {
                        ScanModeSheet(
                            selected = state.scan.mode,
                            onSelect = vm.scan::setScanMode,
                            onStart = { vm.scan.closeScanModes(); startScan() },
                            onDismiss = vm.scan::closeScanModes,
                            buttonLabel = vm.scan.scanButtonLabel(),
                            stepLabel = vm.scan.scanStepLabel(),
                        )
                    }

                    dialogs.actionsFor?.let { doc ->
                        DocumentActionsSheet(
                            record = doc,
                            onRename = { vm.documents.startRename(doc) },
                            onMove = { vm.documents.startMove(doc) },
                            onShare = { vm.documents.shareDocument(doc) },
                            onDelete = { vm.documents.askDeleteDocument(doc) },
                            onDismiss = vm.documents::hideActions,
                        )
                    }

                    dialogs.renaming?.let { doc ->
                        RenameDialog(
                            record = doc,
                            onConfirm = { vm.documents.renameDocument(doc, it) },
                            onDismiss = vm.documents::cancelRename,
                        )
                    }

                    dialogs.confirmingDelete?.let { request ->
                        DeleteConfirmDialog(
                            request = request,
                            onConfirm = vm::confirmDelete,
                            onDismiss = vm::cancelDelete,
                        )
                    }

                    if (dialogs.showSettings) {
                        SettingsScreen(
                            settings = state.settings,
                            onThemeChange = vm.settings::setThemeMode,
                            onAccentChange = vm.settings::setAccent,
                            onCardStyleChange = vm.settings::setCardStyle,
                            onLanguageChange = vm.settings::setLanguage,
                            onPickFolder = { folderLauncher.launch(null) },
                            onClearFolder = vm.settings::clearDefaultFolder,
                            onBack = vm.settings::closeSettings,
                        )
                    }
                }
            }
        }
    }

    /**
     * I PDF decifrati per la condivisione non sopravvivono al rientro nell'app.
     * Se l'utente ha già condiviso, la copia è partita; se ha annullato, sparisce.
     */
    override fun onResume() {
        super.onResume()
        vm.clearShareCache()
    }

    /**
     * Context nella lingua dell'app, per i testi costruiti fuori da Compose.
     * `getString` dell'Activity segue la lingua del telefono.
     */
    private fun appLanguageContext() = withLanguage(vm.state.value.settings.language)

    /** Apre il selettore di sistema per mandare il PDF a un'altra app. */
    private fun startShare(uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val title = appLanguageContext().getString(R.string.share_document)
        runCatching { startActivity(Intent.createChooser(intent, title)) }
            .onFailure {
                Toast.makeText(this, appLanguageContext().getString(R.string.msg_no_app), Toast.LENGTH_SHORT).show()
            }
    }

    /** Avvia lo scanner di ML Kit con il limite di pagine della modalità attiva. */
    private fun startScan() {
        GmsDocumentScanning.getClient(scannerOptions(vm.scan.pageLimitForMode()))
            .getStartScanIntent(this)
            .addOnSuccessListener { intentSender ->
                scanLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                Toast.makeText(
                    this,
                    appLanguageContext().getString(R.string.msg_scanner_unavailable, it.message ?: ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
    }
}
