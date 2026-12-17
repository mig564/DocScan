package it.example.docscan.data

import android.util.Log

private const val TAG = "DocScan"

/**
 * Annota in Logcat un errore che l'app gestisce da sola (riprova, ripiega,
 * mostra un messaggio generico), così la causa vera resta rintracciabile.
 * Non deve contenere testo dei documenti né nomi scelti dall'utente.
 */
fun logProblem(what: String, error: Throwable? = null) {
    Log.w(TAG, what, error)
}
