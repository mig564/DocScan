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
 * Se l'app si ferma a metà, al riavvio il diario dice quali file ha creato la
 * modifica e quali doveva sostituire. Quale dei due gruppi tenere lo
 * decidono i metadati del documento.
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
     * Quale gruppo di file tenere, dati i file che i metadati citano adesso
     * (pagine e PDF). Se ne citano anche uno solo nuovo, i metadati nuovi sono
     * già stati scritti.
     *
     * @return quale gruppo tenere e quale cancellare
     */
    fun recovery(currentFiles: List<String>): Recovery =
        if (newFiles.any { it in currentFiles }) Recovery.KEEP_NEW_DELETE_OLD
        else Recovery.KEEP_OLD_DELETE_NEW

    /** Il diario in JSON, da cifrare e salvare. */
    fun encode(): ByteArray = json.encodeToString(this).toByteArray()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Il diario, o null se non si legge. */
        fun decode(bytes: ByteArray): EditJournal? =
            runCatching { json.decodeFromString<EditJournal>(bytes.decodeToString()) }.getOrNull()
    }
}
