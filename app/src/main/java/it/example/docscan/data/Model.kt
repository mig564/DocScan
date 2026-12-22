package it.example.docscan.data

import java.text.Normalizer
import kotlinx.serialization.Serializable

/** Categoria visiva del documento: decide quale segnaposto disegnare in anteprima. */
enum class DocKind { FORM, RECEIPT }

/**
 * Una cartella dell'archivio.
 *
 * @property id identificativo fisso, che non cambia rinominandola
 * @property order posizione nell'elenco, da 0
 */
@Serializable
data class Folder(
    val id: String,
    /** Nome scritto dall'utente. Vuoto per le cartelle predefinite, che usano [nameKey]. */
    val name: String,
    val order: Int,
    /**
     * Chiave della cartella predefinita, tradotta ogni volta che si mostra.
     *
     * Il nome tradotto non si salva perché resterebbe nella lingua del primo
     * avvio: chi installa in italiano e poi passa all'inglese vedrebbe
     * "Fatture" in un'interfaccia inglese. Quando l'utente rinomina la
     * cartella, la chiave si azzera e il nome diventa suo.
     */
    val nameKey: String? = null,
)

/**
 * I metadati di un documento, salvati cifrati in [metaFile]. Le pagine e il PDF
 * stanno in file separati, elencati qui.
 *
 * @property id UUID del documento, prefisso di tutti i suoi file
 * @property folderId la cartella che lo contiene
 * @property createdAtEpochMs quando è stato salvato, in millisecondi
 * @property pageFiles i file delle pagine, nell'ordine in cui si sfogliano
 * @property pdfFile il file del PDF; cambia nome a ogni modifica delle pagine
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
     * Testo OCR completo, usato dalla ricerca dentro le scansioni.
     *
     * È cifrato come il resto, ma è il dato più sensibile dell'archivio perché
     * contiene tutto ciò che era stampato. Se un giorno la ricerca sparisce, va
     * tolto anche questo campo.
     */
    val searchText: String = "",
    /**
     * Modalità e adattamento della scansione: dicono se il documento è un
     * foglio A4 ([isSheet]) e come il dettaglio lo disegna.
     */
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    /**
     * Vero se il testo è stato letto. Serve perché un [searchText] vuoto può
     * voler dire "letto, ma senza testo" oppure "non letto".
     */
    val textRead: Boolean = true,
    /** Ultima modifica fatta dall'utente; al salvataggio coincide con la creazione. */
    val modifiedAtEpochMs: Long = createdAtEpochMs,
    /** Vero se il PDF ha il testo selezionabile, falso se contiene solo immagini. */
    val pdfHasText: Boolean = false,
    /** Quando è finito nel cestino, in millisecondi; null se non è nel cestino. */
    val deletedAtEpochMs: Long? = null,
) {
    /**
     * Titolo e testo letto, già preparati per la ricerca da [foldForSearch]. Si
     * calcola alla prima ricerca e resta in memoria: non finisce mai su disco.
     */
    val searchKey: String by lazy { foldForSearch("$title\n$searchText") }

    /** Nome del file dei metadati. */
    val metaFile: String get() = "$id.meta.enc"

    /** Testo letto con le posizioni delle righe, una voce per pagina: vedi PageTextFile. */
    val textFile: String get() = textFileOf(id)
    /** Numero di pagine, almeno 1. */
    val pageCount: Int get() = pageFiles.size.coerceAtLeast(1)

    /**
     * Vero per una tessera composta su A4, che conta come un foglio e non come
     * due pagine. L'etichetta da mostrare la costruisce la UI, che ha le risorse.
     */
    val isSheet: Boolean get() = scanMode.isTwoSided

    companion object {
        /** Nome del file del testo letto. Si ricava dall'id, quindi funziona anche quando i metadati non si leggono. */
        fun textFileOf(id: String): String = "$id.text.enc"

        /** Nome del primo PDF di un documento. */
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
