package it.example.docscan.data

import java.io.File

/**
 * Le immagini in chiaro nella cache dell'app: quelle che lascia lo scanner di
 * ML Kit e quelle importate da altre app.
 *
 * Lo scanner restituisce le pagine come JPEG in chiaro dentro cacheDir
 * (in pratica in `mlkit_docscan_ui_client/`). L'archivio ne tiene una copia
 * cifrata, quindi gli originali si cancellano appena la scansione è salvata o
 * scartata. Altrimenti un documento d'identità resterebbe leggibile sul
 * telefono finché il sistema non svuota la cache, e lo fa solo quando manca
 * spazio.
 *
 * Lavora su [File] senza dipendenze da Android, così si prova con un test JVM.
 *
 * @param cacheDir la cache dell'app; fuori da qui non si cancella mai nulla
 */
class ScanCache(private val cacheDir: File) {

    companion object {
        /** Cartella in cui ML Kit scrive le pagine. Non è documentata, quindi può cambiare. */
        const val SCANNER_DIR = "mlkit_docscan_ui_client"

        /** Cartella in cui [DocumentImporter] scrive le pagine importate. */
        const val IMPORT_DIR = "importati"
    }

    /**
     * Cancella i file indicati, ma solo se stanno dentro la cache dell'app.
     *
     * I percorsi arrivano da Uri esterne, e un file fuori dalla cache (un'immagine
     * importata, il file di un altro provider) non va mai toccato.
     *
     * @return quanti file sono stati cancellati
     */
    fun delete(files: List<File>): Int = files.count { owns(it) && it.delete() }

    /**
     * Cancella le pagine dello scanner o importate rimaste da sessioni precedenti. Se il
     * processo viene chiuso durante la revisione, la sessione in memoria si
     * perde ma i file restano.
     *
     * Tocca solo i file più vecchi di [maxAgeMs]. Se il processo è stato
     * chiuso con lo scanner aperto, le pagine appena acquisite stanno per
     * arrivare all'app ricreata e non vanno cancellate.
     *
     * @return quanti file sono stati cancellati
     */
    fun sweepStale(maxAgeMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val stale = listOf(SCANNER_DIR, IMPORT_DIR)
            .flatMap { File(cacheDir, it).walkBottomUp() }
            .filter { it.isFile && nowMs - it.lastModified() > maxAgeMs }
        return delete(stale)
    }

    /**
     * Vero se [file] sta dentro la cache dell'app, senza scappatoie con "..".
     *
     * Prima si risolvono i ".." e i collegamenti, poi si confronta il percorso
     * vero.
     */
    fun owns(file: File): Boolean {
        val root = cacheDir.canonicalFile
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return false
        return target.path.startsWith(root.path + File.separator)
    }
}
