package it.example.docscan.data

import java.io.File

/**
 * Le immagini in chiaro nella cache: quelle dello scanner di ML Kit e quelle
 * importate da altre app. Si cancellano appena la scansione è salvata o scartata,
 * altrimenti un documento d'identità resterebbe leggibile sul telefono.
 *
 * @param cacheDir fuori da qui non si cancella mai nulla
 */
class ScanCache(private val cacheDir: File) {

    companion object {
        /** Cartella in cui ML Kit scrive le pagine. Non è documentata, quindi può cambiare. */
        const val SCANNER_DIR = "mlkit_docscan_ui_client"

        const val IMPORT_DIR = "importati"
    }

    /**
     * Cancella i file che stanno dentro la cache dell'app. I percorsi arrivano da
     * Uri esterne, e un file fuori da lì non va mai toccato. Restituisce quanti ne
     * ha cancellati.
     */
    fun delete(files: List<File>): Int = files.count { owns(it) && it.delete() }

    /**
     * Cancella le pagine rimaste da sessioni precedenti, se più vecchie di
     * [maxAgeMs]: quelle recenti possono essere di una scansione ancora in arrivo.
     */
    fun sweepStale(maxAgeMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val stale = listOf(SCANNER_DIR, IMPORT_DIR)
            .flatMap { File(cacheDir, it).walkBottomUp() }
            .filter { it.isFile && nowMs - it.lastModified() > maxAgeMs }
        return delete(stale)
    }

    /** Vero se [file] sta dentro la cache, dopo aver risolto ".." e collegamenti. */
    fun owns(file: File): Boolean {
        val root = cacheDir.canonicalFile
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return false
        return target.path.startsWith(root.path + File.separator)
    }
}
