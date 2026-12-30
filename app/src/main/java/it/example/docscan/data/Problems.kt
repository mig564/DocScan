package it.example.docscan.data

import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import java.io.IOException

private const val TAG = "DocScan"

/**
 * Annota in Logcat un errore che l'app gestisce da sola (riprova, ripiega,
 * mostra un messaggio generico), così la causa vera resta rintracciabile.
 * Non deve contenere testo dei documenti né nomi scelti dall'utente.
 */
fun logProblem(what: String, error: Throwable? = null) {
    Log.w(TAG, what, error)
}

/** Una pagina non si legge, o con quelle pagine non si riesce a creare il PDF. */
class UnreadablePageException : IOException("page unreadable or PDF not generated")

/** Vero se una scrittura è fallita perché sul telefono non c'è più spazio. */
fun Throwable.isStorageFull(): Boolean =
    generateSequence(this) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }
