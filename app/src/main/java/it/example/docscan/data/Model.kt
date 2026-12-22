package it.example.docscan.data

import java.text.Normalizer
import kotlinx.serialization.Serializable

/** Decide quale segnaposto disegnare in anteprima. */
enum class DocKind { FORM, RECEIPT }

@Serializable
data class Folder(
    val id: String,
    /** Nome scritto dall'utente. Vuoto per le cartelle predefinite, che usano [nameKey]. */
    val name: String,
    val order: Int,
    /**
     * Chiave della cartella predefinita, tradotta ogni volta che si mostra perché
     * l'utente può cambiare lingua. Si azzera quando l'utente rinomina la cartella.
     */
    val nameKey: String? = null,
)

/**
 * I metadati di un documento, salvati cifrati in [metaFile].
 *
 * @property id prefisso di tutti i file del documento
 * @property pageFiles nell'ordine in cui si sfogliano
 * @property pdfFile cambia nome a ogni modifica delle pagine
 */
@Serializable
data class DocumentRecord(
    val id: String,
    val title: String,
    val folderId: String,
    val createdAtEpochMs: Long,
    val kind: DocKind = DocKind.FORM,
    val pageFiles: List<String> = emptyList(),
    val pdfFile: String? = null,
    /**
     * Testo OCR completo, usato dalla ricerca. È il dato più sensibile
     * dell'archivio: se la ricerca sparisce, va tolto anche questo campo.
     */
    val searchText: String = "",
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    /**
     * Vero se il testo è stato letto. Serve perché un [searchText] vuoto può
     * voler dire "letto, ma senza testo" oppure "non letto".
     */
    val textRead: Boolean = true,
    val modifiedAtEpochMs: Long = createdAtEpochMs,
    val pdfHasText: Boolean = false,
    /** Null se non è nel cestino. */
    val deletedAtEpochMs: Long? = null,
) {
    /**
     * Titolo e testo letto, già preparati per la ricerca da [foldForSearch]. Si
     * calcola alla prima ricerca e resta in memoria: non finisce mai su disco.
     */
    val searchKey: String by lazy { foldForSearch("$title\n$searchText") }

    val metaFile: String get() = "$id.meta.enc"

    val textFile: String get() = textFileOf(id)
    val pageCount: Int get() = pageFiles.size.coerceAtLeast(1)

    /** Una tessera composta su A4 conta come un foglio e non come due pagine. */
    val isSheet: Boolean get() = scanMode.isTwoSided

    companion object {
        /** Si ricava dall'id, quindi funziona anche quando i metadati non si leggono. */
        fun textFileOf(id: String): String = "$id.text.enc"

        fun pdfFileOf(id: String): String = "$id.pdf.enc"
    }
}

private val DIACRITICS = Regex("\\p{Mn}+")

/**
 * [text] in minuscolo e senza accenti, per confrontare parole scritte in modi
 * diversi: "Perché" e "PERCHE" diventano entrambi "perche".
 */
fun foldForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase()
