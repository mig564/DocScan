package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.data.ScanCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Età oltre la quale una pagina dello scanner rimasta in cache appartiene a una sessione persa. */
private const val STALE_SCAN_MS = 60L * 60 * 1000

/** Cancella dalla cache le pagine in chiaro della scansione in revisione. */
class ScanPages(private val ctx: ControllerContext, private val scanCache: ScanCache) {

    /**
     * Pagine da cancellare quando finisce la condivisione in corso, che le sta
     * ancora leggendo. La usa solo il thread principale.
     */
    private val deferred = mutableListOf<File>()

    /** Le pagine rimaste da una sessione persa. */
    fun sweepStale() {
        ctx.scope.launch(Dispatchers.IO) { scanCache.sweepStale(STALE_SCAN_MS) }
    }

    /** Tutte e subito, quando il ViewModel si chiude. */
    fun deleteAllNow() {
        scanCache.delete(localFiles(ctx.state.value.scan.pending?.pageUris.orEmpty()) + deferred)
    }

    /** Se è in corso una condivisione, aspetta che finisca. */
    fun delete(uris: List<Uri>) {
        val files = localFiles(uris)
        if (files.isEmpty()) return
        if (ctx.state.value.scan.sharing) {
            deferred += files
            return
        }
        ctx.scope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    /** Finita la condivisione, cancella le pagine che la aspettavano. */
    fun flushDeferred() {
        if (deferred.isEmpty()) return
        val files = deferred.toList()
        deferred.clear()
        ctx.scope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    /** I file locali delle Uri `file://`. Le altre Uri non sono dell'app e si ignorano. */
    private fun localFiles(uris: List<Uri>): List<File> =
        uris.mapNotNull { uri -> uri.takeIf { it.scheme == "file" }?.path?.let(::File) }
}
