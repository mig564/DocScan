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
 * Una pagina senza testo letto è null. Il file porta un numero di formato:
 * se l'app non lo conosce, lo tratta come un file assente.
 */
object PageTextFile {

    private const val VERSION = 1

    /**
     * Contenuto del file: [v] è il numero di formato, [pages] il testo di ogni
     * pagina.
     */
    @Serializable
    private data class Contents(val v: Int, val pages: List<PageText?>)

    private val json = Json { ignoreUnknownKeys = true }

    /** Il testo delle pagine in JSON, da cifrare e salvare. */
    fun encode(pages: List<PageText?>): ByteArray =
        json.encodeToString(Contents(VERSION, pages)).toByteArray()

    /** Le pagine lette, o null se il formato è sconosciuto o il file non si legge. */
    fun decode(bytes: ByteArray): List<PageText?>? =
        runCatching { json.decodeFromString<Contents>(bytes.decodeToString()) }
            .getOrNull()
            ?.takeIf { it.v == VERSION }
            ?.pages
}
