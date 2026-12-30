package it.example.docscan

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import it.example.docscan.data.logProblem
import it.example.docscan.ui.DocScanViewModel
import it.example.docscan.ui.PageScanRequest

/** Pagine che si aggiungono in una volta da "Modifica pagine", come in una scansione. */
private const val PAGE_EDIT_SCAN_LIMIT = 10

/**
 * Apre lo scanner di ML Kit e consegna le pagine al ViewModel. Va creato insieme
 * all'Activity, perché registra i suoi risultati.
 *
 * @param strings Context nella lingua dell'app
 */
class DocumentScanner(
    private val activity: ComponentActivity,
    private val viewModel: () -> DocScanViewModel,
    private val strings: () -> Context,
) {

    private val vm get() = viewModel()

    private val scanLauncher = activity.registerForActivityResult(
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

    private var pageScanFor: PageScanRequest? = null

    private val pageScanLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        val request = pageScanFor ?: return@registerForActivityResult
        pageScanFor = null
        val scan = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
            ?: return@registerForActivityResult
        vm.pages.onScanned(request, scan.pages.orEmpty().mapNotNull { it.imageUri })
    }

    fun startScan() = launchScanner(vm.scan.pageLimitForMode(), scanLauncher)

    fun startPageScan(request: PageScanRequest) {
        val limit = if (request is PageScanRequest.Retake) 1 else PAGE_EDIT_SCAN_LIMIT
        launchScanner(limit, pageScanLauncher) { pageScanFor = request }
    }

    /** [beforeLaunch] gira quando lo scanner è pronto, subito prima dell'apertura. */
    private fun launchScanner(
        limit: Int,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        beforeLaunch: () -> Unit = {},
    ) {
        GmsDocumentScanning.getClient(scannerOptions(limit))
            .getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                beforeLaunch()
                vm.expectExternalReturn()
                launcher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                logProblem("scanner not opened", it)
                Toast.makeText(
                    activity,
                    strings().getString(R.string.msg_scanner_unavailable),
                    Toast.LENGTH_LONG,
                ).show()
            }
    }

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
}
