package it.example.docscan.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Cosa fare di una modifica pagine interrotta. */
enum class Recovery { KEEP_NEW_DELETE_OLD, KEEP_OLD_DELETE_NEW }

/**
 * Diario di una modifica pagine in corso, scritto cifrato in
 * `<id>.modifica.enc` prima di toccare l'archivio e cancellato alla fine.
 *
 * Se l'app si ferma a metà, all'avvio successivo dice quali file sono nati
 * con la modifica e quali andavano sostituiti: i metadati del documento
 * decidono quale delle due versioni è quella vera.
 *
 * @param newFiles pagine e PDF scritti dalla modifica: mai vuoto, perché il
 *   PDF è sempre nuovo, e senza file in comune con [oldFiles]
 * @param oldFiles pagine e PDF che la modifica sostituisce
 */
@Serializable
data class EditJournal(
    val id: String,
    val newFiles: List<String>,
    val oldFiles: List<String>,
) {
    init {
        // Senza queste due condizioni [recovery] non saprebbe distinguere le versioni.
        require(newFiles.isNotEmpty()) { "no new files" }
        require(newFiles.none { it in oldFiles }) { "file both new and old" }
    }

    /**
     * Versione da tenere, dati i file citati ora dai metadati (pagine e PDF).
     * Basta un file nuovo citato: i metadati nuovi sono stati scritti.
     */
    fun recovery(currentFiles: List<String>): Recovery =
        if (newFiles.any { it in currentFiles }) Recovery.KEEP_NEW_DELETE_OLD
        else Recovery.KEEP_OLD_DELETE_NEW

    fun encode(): ByteArray = json.encodeToString(this).toByteArray()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Il diario, o null se non si legge. */
        fun decode(bytes: ByteArray): EditJournal? =
            runCatching { json.decodeFromString<EditJournal>(bytes.decodeToString()) }.getOrNull()
    }
}
