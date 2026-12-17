package it.example.docscan.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Misura temporanea dei tempi di salvataggio, per capire quale fase pesa di
 * più. Attiva solo nelle build di debug; nelle build di rilascio non fa nulla.
 *
 * Registra solo durate, dimensioni e conteggi, mai il contenuto dei documenti:
 * titoli, testo e campi non finiscono qui. Ogni riga va nel Logcat con il tag
 * [TAG] e in coda al file [FILE_NAME] nella cartella esterna dell'app
 * (Android/data/it.example.docscan/files/).
 */
object Timing {

    const val TAG = "DocScanTiming"
    const val FILE_NAME = "tempi_salvataggio.txt"

    /** Vero solo in una build di debug, dopo [init]. */
    @Volatile
    var enabled = false
        private set

    @Volatile
    private var file: File? = null

    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

    /** Da chiamare una volta all'avvio: decide se misurare e scrive il modello del telefono. */
    fun init(context: Context) {
        enabled = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!enabled) return
        file = context.getExternalFilesDir(null)?.let { File(it, FILE_NAME) }
        log("=== avvio · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    /** Scrive [message] con l'ora, nel Logcat e nel file. */
    fun log(message: String) {
        if (!enabled) return
        val line = "${clock.format(Date())} $message"
        Log.d(TAG, line)
        synchronized(this) {
            runCatching { file?.appendText(line + "\n") }
        }
    }

    /** Millisecondi trascorsi da [startNanos], preso con System.nanoTime(). */
    fun ms(startNanos: Long): Long = (System.nanoTime() - startNanos) / 1_000_000

    /** Esegue [block] e scrive quanto è durato, con [detail] calcolato sul risultato. */
    inline fun <T> measure(label: String, detail: (T) -> String = { "" }, block: () -> T): T {
        if (!enabled) return block()
        val start = System.nanoTime()
        val result = block()
        val extra = detail(result).let { if (it.isEmpty()) "" else " · $it" }
        log("$label: ${ms(start)} ms$extra")
        return result
    }

    /** Dimensione leggibile: "850 KB", "3,4 MB". */
    fun size(bytes: Long): String = when {
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.ITALY, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
