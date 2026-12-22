package it.example.docscan

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.logProblem
import it.example.docscan.data.withLanguage
import it.example.docscan.ui.DeleteConfirmDialog
import it.example.docscan.ui.DocScanViewModel
import it.example.docscan.ui.DocumentActionsSheet
import it.example.docscan.ui.LockScreen
import it.example.docscan.ui.FolderPickerSheet
import it.example.docscan.ui.ImportOverlay
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.NameDialog
import it.example.docscan.ui.PageScanRequest
import it.example.docscan.ui.RenameDialog
import it.example.docscan.ui.Screen
import it.example.docscan.ui.WithLanguage
import it.example.docscan.ui.detail.DetailScreen
import it.example.docscan.ui.detail.PageEditorScreen
import it.example.docscan.ui.detail.Toast as BottomMessage
import it.example.docscan.ui.folder.FolderScreen
import it.example.docscan.ui.folderDocuments
import it.example.docscan.ui.folderName
import it.example.docscan.ui.library.LibraryScreen
import it.example.docscan.ui.review.ReviewScreen
import it.example.docscan.ui.scan.ScanModeSheet
import it.example.docscan.ui.settings.SettingsScreen
import it.example.docscan.ui.shelves
import it.example.docscan.ui.theme.DocScanTheme
import it.example.docscan.ui.trash.TrashScreen
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** Pagine che si aggiungono in una volta da "Modifica pagine", come in una scansione. */
private const val PAGE_EDIT_SCAN_LIMIT = 10

/**
 * Estende FragmentActivity perché la richiesta di impronta o PIN di
 * androidx.biometric ne ha bisogno. Per Compose non cambia nulla.
 */
class MainActivity : FragmentActivity() {

    companion object {
        /** File ricevuti da un'altra app, messi da [ImportActivity]. */
        const val EXTRA_IMPORT = "it.example.docscan.IMPORT"

        /** Attesa massima dei dati prima di disegnare la prima schermata. */
        private const val FIRST_FRAME_MAX_WAIT_MS = 800L

        /** Impronta, volto o blocco schermo del telefono, combinazione che funziona su tutte le versioni supportate. */
        private const val AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }

    /** Creata in onCreate, come chiede androidx.biometric, per sopravvivere alle rotazioni. */
    private lateinit var biometricPrompt: BiometricPrompt

    /** Cosa fare quando l'identità è verificata: sbloccare, o accendere il blocco. */
    private var onAuthenticated: (() -> Unit)? = null

    /**
     * Conferma del blocco schermo di sistema, per Android 9 e precedenti. Su
     * quelle versioni la finestra dell'impronta di androidx.biometric può
     * richiedere un tema AppCompat, che questa app non usa.
     */
    private val confirmCredential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) onAuthenticated?.invoke()
        onAuthenticated = null
    }

    private val appVersion: String by lazy {
        @Suppress("DEPRECATION")
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
    }

    private val vm: DocScanViewModel by viewModels()

    /**
     * Lo scanner di ML Kit ha una sua interfaccia a schermo intero, non
     * personalizzabile. Il limite di pagine dipende dalla modalità: per le
     * carte è una per sessione, così fronte e retro finiscono nei riquadri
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
            // Scansione annullata. Se c'era già una revisione in corso, l'utente
            // stava aggiungendo pagine: si resta in revisione per non perdere il
            // lavoro fatto.
            if (vm.state.value.scan.pending == null) vm.backToLibrary()
            return@registerForActivityResult
        }
        val pages: List<Uri> = scan.pages.orEmpty().mapNotNull { it.imageUri }
        if (pages.isEmpty()) return@registerForActivityResult
        vm.scan.onScanned(pages)
    }

    /** Richiesta di "Modifica pagine" per cui è aperto lo scanner. */
    private var pageScanFor: PageScanRequest? = null

    /** Scanner aperto da "Modifica pagine": aggiunge pagine o ne rifà una. */
    private val pageScanLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        val request = pageScanFor ?: return@registerForActivityResult
        pageScanFor = null
        val scan = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
            ?: return@registerForActivityResult
        vm.pages.onScanned(request, scan.pages.orEmpty().mapNotNull { it.imageUri })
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
     * Selettore di cartella SAF. Serve takePersistableUriPermission, altrimenti
     * il permesso scade alla chiusura dell'app. Se il sistema non lo concede,
     * la cartella non diventa predefinita, perché al prossimo avvio ogni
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

    /**
     * Tiene la schermata di avvio di sistema finché la libreria non è caricata,
     * al massimo [FIRST_FRAME_MAX_WAIT_MS]. Senza, il primo disegno mostra una
     * libreria vuota e i documenti compaiono un attimo dopo.
     *
     * È lo schema che Android consiglia per la schermata di avvio: finché
     * onPreDraw restituisce false, il disegno si rimanda al fotogramma
     * successivo. Il limite di tempo evita che un archivio lento lasci lo
     * schermo fermo.
     */
    private fun holdFirstFrameUntilLoaded() {
        // Il ViewModel si crea qui, prima della prima composizione, così il
        // caricamento parte mentre si costruisce l'interfaccia.
        val state = vm.state
        val content = findViewById<View>(android.R.id.content)
        val startedAt = SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val waited = SystemClock.uptimeMillis() - startedAt
                    val ready = state.value.library.loaded || waited >= FIRST_FRAME_MAX_WAIT_MS
                    if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return ready
                }
            },
        )
    }

    /** Costruisce l'interfaccia e collega gli overlay alle schermate. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        holdFirstFrameUntilLoaded()
        // Dopo una rotazione, o riaprendo l'app dalle recenti, l'intent è lo
        // stesso di prima e i file sono già stati importati.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) receiveImport(intent)
        // Va impostato prima del primo disegno, perché il sistema cattura presto
        // l'anteprima per le app recenti.
        applyHideScreens(vm.state.value.settings.hideScreens)
        biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onAuthenticated?.invoke()
                    onAuthenticated = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onAuthenticated = null
                }
            },
        )
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()

            WithLanguage(state.settings.language) {
                DocScanTheme(
                    themeMode = state.settings.themeMode,
                    accent = state.settings.accent,
                    cardStyle = state.settings.cardStyle,
                ) {

                    // I messaggi in fondo allo schermo spariscono da soli.
                    LaunchedEffect(state.toast) {
                        if (state.toast != null) {
                            delay(4.seconds)
                            vm.consumeToast()
                        }
                    }

                    // L'Activity consuma la Uri e lancia l'intent, così il ViewModel
                    // non deve conoscere il Context dell'Activity.
                    LaunchedEffect(state.pendingShareUris) {
                        if (state.pendingShareUris.isNotEmpty()) {
                            startShare(state.pendingShareUris.map { it.toUri() })
                            vm.consumeShare()
                        }
                    }

                    // Con l'app bloccata i file ricevuti aspettano lo sblocco.
                    LaunchedEffect(state.pendingImport, state.locked) {
                        if (state.pendingImport.isNotEmpty() && !state.locked) vm.scan.startImport()
                    }

                    LaunchedEffect(state.pageEdit?.scanRequest) {
                        vm.pages.consumeScanRequest()?.let(::startPageScan)
                    }

                    LaunchedEffect(state.pendingOpenUri) {
                        state.pendingOpenUri?.let {
                            startOpenWith(it.toUri())
                            vm.consumeOpen()
                        }
                    }

                    // Le copie in chiaro le cancella DocScanViewModel.clearShareCache.
                    LaunchedEffect(state.screen, state.library.openDoc?.id, state.locked) {
                        vm.clearShareCache()
                    }

                    // Come per la condivisione: lo ScanController prepara il nome
                    // definitivo e l'Activity apre il selettore.
                    LaunchedEffect(state.scan.pendingExportName) {
                        state.scan.pendingExportName?.let {
                            vm.expectExternalReturn()
                            exportLauncher.launch(it)
                            vm.scan.consumeExportName()
                        }
                    }

                    LaunchedEffect(state.settings.hideScreens) { applyHideScreens(state.settings.hideScreens) }

                    BackHandler(enabled = state.canGoBack && !state.locked) { vm.goBack() }

                    // La Surface riempie tutta la finestra, quindi il colore del
                    // tema arriva anche dietro la barra di stato e in alto non
                    // resta una banda bianca. L'inset si applica solo al contenuto.
                    // Ad app bloccata non si compone nulla dell'archivio, né
                    // documenti né miniature, nemmeno dietro la schermata di sblocco.
                    val selectionActions = SelectionActions(
                        onClear = vm.library::clearSelection,
                        onMove = { vm.documents.startMove(state.library.selectedRecords) },
                        onShare = { vm.documents.shareDocuments(state.library.selectedRecords) },
                        onDelete = { vm.documents.askDelete(state.library.selectedRecords) },
                    )
                    if (state.locked) {
                        LockScreen(onUnlock = ::unlock)
                    } else Surface(modifier = Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                // Solo le barre di sistema. La tastiera la gestisce
                                // ogni schermata, perché non tutte devono spostare
                                // tutto il contenuto verso l'alto.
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
                                    onToggleSelected = vm.library::toggleSelected,
                                    selectionActions = selectionActions,
                                    onOpenTrash = vm.library::openTrash,
                                    onScan = vm.scan::openScanModes,
                                )

                                Screen.TRASH -> TrashScreen(
                                    documents = state.library.trash,
                                    onBack = vm::goBack,
                                    onRestore = vm.documents::restoreDocument,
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
                                            sortField = state.library.sortField,
                                            sortAscending = state.library.sortAscending,
                                            onBack = vm.library::closeFolder,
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
                                    onOpenExport = vm.scan::openExport,
                                    onCloseExport = vm.scan::closeExport,
                                    onShowFolders = vm.scan::showFolderPicker,
                                    onBackToDestinations = vm.scan::backToDestinations,
                                    onSaveToFolder = vm.scan::saveToFolder,
                                    onShare = vm.scan::shareScan,
                                    onFitModeChange = vm.scan::setFitMode,
                                    onReadTextChange = vm.scan::setReadText,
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

                            // Dettaglio e modifica pagine mostrano il messaggio da sé,
                            // sopra le loro barre. Altrove sta sopra il pulsante in fondo.
                            val ownsToast = state.screen == Screen.DETAIL || state.screen == Screen.PAGE_EDIT
                            state.toast?.takeIf { !ownsToast }?.let {
                                BottomMessage(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp))
                            }
                        }
                    }

                    // Ad app bloccata non si compongono nemmeno finestre, menu e
                    // impostazioni, che si disegnerebbero sopra la schermata di sblocco.
                    if (!state.locked) {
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

                        if (dialogs.moving.isNotEmpty()) {
                            val docs = dialogs.moving
                            FolderPickerSheet(
                                title = stringResource(R.string.move_to),
                                subtitle = docs.singleOrNull()?.title
                                    ?: pluralStringResource(R.plurals.document_count, docs.size, docs.size),
                                folders = state.library.folders,
                                // Segnata solo se è la stessa per tutti.
                                currentFolderId = docs.map { it.folderId }.distinct().singleOrNull(),
                                onPick = { vm.documents.moveDocuments(docs, it) },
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
                                onSelect = { vm.library.startSelection(doc) },
                                onRename = { vm.documents.startRename(doc) },
                                onMove = { vm.documents.startMove(listOf(doc)) },
                                onShare = { vm.documents.shareDocuments(listOf(doc)) },
                                onDelete = { vm.documents.askDelete(listOf(doc)) },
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
                                onPageScrollChange = vm.settings::setPageScroll,
                                onLanguageChange = vm.settings::setLanguage,
                                onReadTextChange = vm.settings::setReadText,
                                onPdfMethodChange = vm.settings::setPdfMethod,
                                onPickFolder = {
                                    vm.expectExternalReturn()
                                    folderLauncher.launch(null)
                                },
                                onClearFolder = vm.settings::clearDefaultFolder,
                                onAppLockChange = { on ->
                                    if (on) authenticate { vm.settings.setAppLock(true) } else vm.settings.setAppLock(false)
                                },
                                onHideScreensChange = vm.settings::setHideScreens,
                                onResetSettings = vm.settings::resetToDefaults,
                                appVersion = appVersion,
                                onBack = vm.settings::closeSettings,
                            )
                        }

                        if (state.scan.importing) ImportOverlay(onCancel = vm.scan::cancelImport)
                    }
                }
            }
        }
    }

    /** File condivisi da un'altra app mentre DocScan era già aperto. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveImport(intent)
    }

    /** Passa al ViewModel i file messi nell'intent da [ImportActivity], se ce ne sono. */
    private fun receiveImport(intent: Intent) {
        val uris = runCatching {
            IntentCompat.getParcelableArrayListExtra(intent, EXTRA_IMPORT, Uri::class.java)
        }.getOrNull().orEmpty()
        if (uris.isNotEmpty()) vm.scan.requestImport(uris)
    }

    /** Il rientro chiude l'attesa di una schermata di sistema (vedi LockPolicy). */
    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }

    /** Ritorno in primo piano. Se bloccare lo decide il ViewModel (vedi LockPolicy). */
    override fun onStart() {
        super.onStart()
        vm.onAppShown(SystemClock.elapsedRealtime())
    }

    /** Una rotazione non conta come uscita dall'app e non fa partire il conto del blocco. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.onAppHidden(SystemClock.elapsedRealtime())
    }

    /** Niente screenshot e anteprima vuota nelle app recenti, se l'impostazione lo chiede. */
    private fun applyHideScreens(hide: Boolean) {
        if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /**
     * Chiede impronta, volto o PIN e poi esegue [then]. Se il telefono non ha un
     * blocco schermo non c'è modo di verificare l'identità: compare un
     * messaggio e non succede altro.
     *
     * @return false se la verifica non è possibile su questo telefono
     */
    private fun authenticate(then: () -> Unit): Boolean {
        val strings = appLanguageContext()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val keyguard = getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = keyguard?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent(
                strings.getString(R.string.lock_prompt_title),
                strings.getString(R.string.lock_prompt_subtitle),
            )
            if (intent == null) {
                Toast.makeText(this, strings.getString(R.string.msg_lock_unavailable), Toast.LENGTH_LONG).show()
                return false
            }
            onAuthenticated = then
            confirmCredential.launch(intent)
            return true
        }
        if (BiometricManager.from(this).canAuthenticate(AUTHENTICATORS) != BiometricManager.BIOMETRIC_SUCCESS) {
            Toast.makeText(this, strings.getString(R.string.msg_lock_unavailable), Toast.LENGTH_LONG).show()
            return false
        }
        onAuthenticated = then
        biometricPrompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(strings.getString(R.string.lock_prompt_title))
                .setSubtitle(strings.getString(R.string.lock_prompt_subtitle))
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
        return true
    }

    /**
     * Sblocca l'app. Se nel frattempo il telefono non ha più un blocco schermo,
     * l'identità non si può verificare: per non lasciare l'utente chiuso fuori
     * dal suo archivio, il blocco dell'app si spegne e compare un messaggio.
     */
    private fun unlock() {
        // Il blocco si spegne solo se manca il blocco schermo. Un sensore che per
        // un momento non risponde non basta a togliere la protezione.
        if (BiometricManager.from(this).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            vm.settings.setAppLock(false)
            vm.unlock()
            Toast.makeText(this, appLanguageContext().getString(R.string.msg_lock_disabled), Toast.LENGTH_LONG).show()
            return
        }
        authenticate { vm.unlock() }
    }

    /**
     * Context nella lingua dell'app, per i testi costruiti fuori da Compose.
     * `getString` dell'Activity segue la lingua del telefono.
     */
    private fun appLanguageContext() = withLanguage(vm.state.value.settings.language)

    /**
     * "Apri con…": apre il PDF in sola lettura in un'altra app, nel task di
     * quell'app, così il blocco di DocScan non la copre.
     */
    private fun startOpenWith(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val showNoApp = {
            Toast.makeText(this, appLanguageContext().getString(R.string.msg_no_pdf_app), Toast.LENGTH_SHORT).show()
        }
        if (intent.resolveActivity(packageManager) == null) {
            showNoApp()
            return
        }
        try {
            startActivity(Intent.createChooser(intent, appLanguageContext().getString(R.string.open_with)))
            // Si segnala solo a selettore aperto, altrimenti l'uscita successiva avrebbe il margine lungo.
            vm.expectExternalReturn()
        } catch (e: ActivityNotFoundException) {
            showNoApp()
        } catch (e: Exception) {
            logProblem("open with failed", e)
            Toast.makeText(this, appLanguageContext().getString(R.string.msg_open_failed), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Apre il selettore di sistema per mandare uno o più PDF a un'altra app.
     * DocScan non compare fra le scelte, perché i documenti li ha già.
     */
    private fun startShare(uris: List<Uri>) {
        val single = uris.singleOrNull()
        val intent = Intent(if (single != null) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/pdf"
            if (single != null) putExtra(Intent.EXTRA_STREAM, single)
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val ownReceiver = arrayOf(ComponentName(this, ImportActivity::class.java))
        val title = appLanguageContext().getString(R.string.share_document)
        vm.expectExternalReturn()
        runCatching {
            startActivity(
                Intent.createChooser(intent, title).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ownReceiver),
            )
        }
            .onFailure {
                Toast.makeText(this, appLanguageContext().getString(R.string.msg_no_app), Toast.LENGTH_SHORT).show()
            }
    }

    /** Scanner per "Modifica pagine": una pagina sola per rifarne una, altrimenti come per un documento. */
    private fun startPageScan(request: PageScanRequest) {
        val limit = if (request is PageScanRequest.Retake) 1 else PAGE_EDIT_SCAN_LIMIT
        launchScanner(limit, pageScanLauncher) { pageScanFor = request }
    }

    /** Avvia lo scanner di ML Kit con il limite di pagine della modalità attiva. */
    private fun startScan() = launchScanner(vm.scan.pageLimitForMode(), scanLauncher)

    /**
     * Apre lo scanner di ML Kit con al massimo [limit] pagine, e il risultato
     * arriva a [launcher]. [beforeLaunch] gira quando lo scanner è pronto,
     * subito prima dell'apertura.
     */
    private fun launchScanner(
        limit: Int,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        beforeLaunch: () -> Unit = {},
    ) {
        GmsDocumentScanning.getClient(scannerOptions(limit))
            .getStartScanIntent(this)
            .addOnSuccessListener { intentSender ->
                beforeLaunch()
                vm.expectExternalReturn()
                launcher.launch(IntentSenderRequest.Builder(intentSender).build())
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
