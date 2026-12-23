package it.example.docscan

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.withLanguage
import it.example.docscan.ui.DocScanApp
import it.example.docscan.ui.DocScanViewModel
import it.example.docscan.ui.PageScanRequest
import it.example.docscan.ui.SystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Estende FragmentActivity perché la richiesta di impronta o PIN di
 * androidx.biometric ne ha bisogno. Per Compose non cambia nulla.
 */
class MainActivity : FragmentActivity(), SystemActions {

    companion object {
        /** File ricevuti da un'altra app, messi da [ImportActivity]. */
        const val EXTRA_IMPORT = "it.example.docscan.IMPORT"

        /** Richiesta di aprire subito lo scanner, dal menu dell'icona (vedi [publishQuickScan]). */
        const val EXTRA_QUICK_SCAN = "it.example.docscan.QUICK_SCAN"

        /** Attesa massima dei dati prima di disegnare la prima schermata. */
        private const val FIRST_FRAME_MAX_WAIT_MS = 2_000L
    }

    private val appVersion: String by lazy {
        @Suppress("DEPRECATION")
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
    }

    private val vm: DocScanViewModel by viewModels()

    private val identity = IdentityCheck(this, strings = ::appLanguageContext)
    private val scanner = DocumentScanner(this, viewModel = { vm }, strings = ::appLanguageContext)
    private val pdfSender = PdfSender(this, strings = ::appLanguageContext, onLeaving = { vm.expectExternalReturn() })

    /** Esportazione con il selettore di sistema (SAF), che non richiede permessi. */
    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) vm.export.onExternalDestinationChosen(uri)
        else vm.export.closeExport()
    }

    /**
     * Il permesso sulla cartella va reso permanente, altrimenti scade alla chiusura
     * dell'app. Se il sistema non lo concede, la cartella non diventa predefinita.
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

    /** Vero quando l'interfaccia contiene l'archivio, o la schermata di blocco. */
    private var contentReady = false

    /**
     * Tiene la schermata di avvio finché [contentReady] è falso, al massimo
     * [FIRST_FRAME_MAX_WAIT_MS], altrimenti si vedrebbe per un attimo una libreria
     * vuota. Non basta che i dati siano letti: devono essere già nell'interfaccia.
     * Finché onPreDraw restituisce false, il disegno si rimanda.
     */
    private fun holdFirstFrameUntilReady() {
        val content = findViewById<View>(android.R.id.content)
        val startedAt = SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val waited = SystemClock.uptimeMillis() - startedAt
                    val ready = contentReady || waited >= FIRST_FRAME_MAX_WAIT_MS
                    if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return ready
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        holdFirstFrameUntilReady()
        // Dopo una rotazione, o riaprendo l'app dalle recenti, l'intent è lo
        // stesso di prima e la richiesta è già stata eseguita.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) receiveRequest(intent)
        // Va impostato prima del primo disegno, perché il sistema cattura presto
        // l'anteprima per le app recenti.
        setHideScreens(vm.state.value.settings.hideScreens)
        identity.attach()
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            SideEffect { if (state.locked || state.library.loaded) contentReady = true }
            LaunchedEffect(state.settings.language) {
                withContext(Dispatchers.Default) { publishQuickScan(applicationContext, state.settings.language) }
            }

            DocScanApp(state, vm, system = this, appVersion = appVersion)
        }
    }

    /** File condivisi o scansione rapida mentre DocScan era già aperta. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveRequest(intent)
    }

    /** Passa al ViewModel ciò che chiede l'intent: importare dei file o scansionare subito. */
    private fun receiveRequest(intent: Intent) {
        val uris = runCatching {
            IntentCompat.getParcelableArrayListExtra(intent, EXTRA_IMPORT, Uri::class.java)
        }.getOrNull().orEmpty()
        if (uris.isNotEmpty()) vm.scan.requestImport(uris)
        if (intent.getBooleanExtra(EXTRA_QUICK_SCAN, false)) vm.scan.requestQuickScan()
    }

    /** Il rientro chiude l'attesa di una schermata di sistema (vedi LockPolicy). */
    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }

    override fun onStart() {
        super.onStart()
        vm.onAppShown(SystemClock.elapsedRealtime())
    }

    /** Una rotazione non conta come uscita dall'app e non fa partire il conto del blocco. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.onAppHidden(SystemClock.elapsedRealtime())
    }

    override fun startScan() = scanner.startScan()

    override fun startPageScan(request: PageScanRequest) = scanner.startPageScan(request)

    override fun sharePdfs(uris: List<Uri>) = pdfSender.share(uris)

    override fun openPdf(uri: Uri) = pdfSender.open(uri)

    override fun pickExportFile(name: String) {
        vm.expectExternalReturn()
        exportLauncher.launch(name)
    }

    override fun pickExportFolder() {
        vm.expectExternalReturn()
        folderLauncher.launch(null)
    }

    override fun confirmIdentity(then: () -> Unit) = identity.confirm(then)

    /**
     * Sblocca l'app. Se nel frattempo il telefono non ha più un blocco schermo,
     * l'identità non si può verificare: per non lasciare l'utente chiuso fuori
     * dal suo archivio, il blocco dell'app si spegne e compare un messaggio.
     */
    override fun unlock() {
        // Il blocco si spegne solo se manca il blocco schermo. Un sensore che per
        // un momento non risponde non basta a togliere la protezione.
        if (identity.noneEnrolled()) {
            vm.settings.setAppLock(false)
            vm.unlock()
            Toast.makeText(this, appLanguageContext().getString(R.string.msg_lock_disabled), Toast.LENGTH_LONG).show()
            return
        }
        identity.confirm { vm.unlock() }
    }

    override fun setHideScreens(hide: Boolean) {
        if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /**
     * Context nella lingua dell'app, per i testi costruiti fuori da Compose.
     * `getString` dell'Activity segue la lingua del telefono.
     */
    private fun appLanguageContext() = withLanguage(vm.state.value.settings.language)
}
