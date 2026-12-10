package it.example.docscan.data

import java.io.File

/**
 * Le immagini che lo scanner di ML Kit lascia nella cache dell'app.
 *
 * Lo scanner restituisce le pagine come JPEG in chiaro dentro cacheDir
 * (in pratica in `mlkit_docscan_ui_client/`). L'archivio ne salva una copia
 * cifrata, ma gli originali restavano lì: dopo il salvataggio, dopo "scarta" e
 * dopo la rimozione di una pagina, una carta d'identità scansionata restava
 * leggibile sul telefono. Il sistema svuota la cache solo quando manca spazio,
 * e nessuno garantisce quando.
 *
 * Nessuna dipendenza da Android: lavora su [File], così si può provare in un
 * test JVM.
 *
 * @param cacheDir la cache dell'app; fuori da qui non si cancella mai nulla
 */
class ScanCache(private val cacheDir: File) {

    companion object {
        /** Cartella in cui ML Kit scrive le pagine. Non documentata: vale come ipotesi. */
        const val SCANNER_DIR = "mlkit_docscan_ui_client"
    }

    /**
     * Cancella i file indicati, ma solo se stanno dentro la cache dell'app.
     *
     * Il controllo serve perché i percorsi arrivano da Uri esterne: un percorso
     * fuori dalla cache (un'immagine importata, un provider che restituisce un
     * file altrui) non va mai toccato.
     *
     * @return quanti file sono stati cancellati
     */
    fun delete(files: List<File>): Int = files.count { owns(it) && it.delete() }

    /**
     * Cancella le pagine dello scanner rimaste da sessioni precedenti: per
     * esempio se il processo è stato chiuso durante la revisione, la sessione
     * in memoria è persa ma i file no.
     *
     * Solo i file più vecchi di [maxAgeMs]: se il processo è stato chiuso
     * mentre lo scanner era aperto, le pagine appena acquisite stanno per
     * arrivare all'app ricreata, e non vanno cancellate sotto i suoi piedi.
     *
     * @return quanti file sono stati cancellati
     */
    fun sweepStale(maxAgeMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val dir = File(cacheDir, SCANNER_DIR)
        val stale = dir.walkBottomUp()
            .filter { it.isFile && nowMs - it.lastModified() > maxAgeMs }
            .toList()
        return delete(stale)
    }

    /** Vero se [file] sta dentro la cache dell'app, senza scappatoie con "..". */
    fun owns(file: File): Boolean {
        val root = cacheDir.canonicalFile
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return false
        return target.path.startsWith(root.path + File.separator)
    }
}
