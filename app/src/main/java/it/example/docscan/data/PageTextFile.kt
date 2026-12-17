package it.example.docscan.data

import it.example.docscan.ocr.PageText
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Contenuto di `<id>.text.enc`: il testo letto di ogni pagina, con la
 * posizione delle righe. Serve alla ricerca evidenziata, al testo diviso per
 * pagina e a rifare il PDF selezionabile dopo una modifica delle pagine.
 *
 * Una pagina senza testo letto è null. La versione nel file permette di
 * cambiare formato: una versione sconosciuta si tratta come file assente.
 */
object PageTextFile {

    private const val VERSION = 1

    @Serializable
    private data class Contents(val v: Int, val pages: List<PageText?>)

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(pages: List<PageText?>): ByteArray =
        json.encodeToString(Contents(VERSION, pages)).toByteArray()

    /** Le pagine lette, o null se il file è di un'altra versione o non si legge. */
    fun decode(bytes: ByteArray): List<PageText?>? =
        runCatching { json.decodeFromString<Contents>(bytes.decodeToString()) }
            .getOrNull()
            ?.takeIf { it.v == VERSION }
            ?.pages
}
