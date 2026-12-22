package it.example.docscan.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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

    /** Se i metadati citano anche un solo file nuovo, sono già quelli nuovi. */
    fun recovery(currentFiles: List<String>): Recovery =
        if (newFiles.any { it in currentFiles }) Recovery.KEEP_NEW_DELETE_OLD
        else Recovery.KEEP_OLD_DELETE_NEW

    fun encode(): ByteArray = json.encodeToString(this).toByteArray()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(bytes: ByteArray): EditJournal? =
            runCatching { json.decodeFromString<EditJournal>(bytes.decodeToString()) }.getOrNull()
    }
}
