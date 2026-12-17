package it.example.docscan.data

import kotlinx.serialization.Serializable

/** Categoria visiva del documento: decide quale segnaposto disegnare in anteprima. */
enum class DocKind { FORM, RECEIPT }

/**
 * Un campo letto dal documento scansionato.
 *
 * Serve solo dentro l'app, a proporre nome e tipo di documento: non si
 * mostra e non si salva. [confidence] dice quanto il valore è stato
 * verificato (checksum del codice fiscale, cifra MRZ, IBAN mod-97).
 */
@Serializable
data class ExtractedField(
    /**
     * Chiave stabile del campo (`field_total`). Nei metadati esistenti può
     * esserci anche un'etichetta scritta a mano.
     */
    val label: String,
    val value: String,
    val confidence: Float = 1f,
)

@Serializable
data class Folder(
    val id: String,
    /** Nome scritto dall'utente. Vuoto per le cartelle predefinite, che usano [nameKey]. */
    val name: String,
    val order: Int,
    /**
     * Chiave della cartella predefinita, tradotta al momento di mostrarla.
     *
     * Salvare il testo significherebbe congelare la lingua del primo avvio:
     * chi installa in italiano e poi passa all'inglese si ritroverebbe
     * "Fatture" in mezzo a un'interfaccia inglese. Rinominare una cartella la
     * rende personale e azzera la chiave.
     */
    val nameKey: String? = null,
)

@Serializable
data class DocumentRecord(
    val id: String,
    val title: String,
    val folderId: String,
    val createdAtEpochMs: Long,
    val kind: DocKind = DocKind.FORM,
    val pageFiles: List<String> = emptyList(),
    val pdfFile: String? = null,
    val fields: List<ExtractedField> = emptyList(),
    /**
     * Testo OCR completo, serve alla ricerca dentro le scansioni.
     *
     * È cifrato come il resto, ma resta il dato più sensibile dell'archivio:
     * contiene tutto ciò che era stampato. I numeri di carta sono già mascherati.
     * Se un giorno si toglie la ricerca, va tolto anche questo campo.
     */
    val searchText: String = "",
    /**
     * Modalità e adattamento della scansione: decidono se il documento è un
     * foglio A4 ([isSheet]) e come il dettaglio lo disegna.
     */
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    /**
     * Vero se il testo è stato letto: un [searchText] vuoto può voler dire
     * "letto, ma non c'era testo" oppure "non letto". Se i metadati non lo
     * registrano vale vero: quei documenti sono stati letti al salvataggio.
     */
    val textRead: Boolean = true,
    /** Ultima modifica fatta dall'utente; null se i metadati non la registrano. */
    val modifiedAtEpochMs: Long? = null,
    /**
     * Vero se il PDF ha il testo selezionabile, falso se è solo immagini; null
     * se i metadati non lo registrano.
     */
    val pdfHasText: Boolean? = null,
) {
    val metaFile: String get() = "$id.meta.enc"

    /** Testo letto con le posizioni delle righe, una voce per pagina: vedi PageTextFile. */
    val textFile: String get() = "$id.text.enc"
    val pageCount: Int get() = pageFiles.size.coerceAtLeast(1)

    /**
     * Una tessera composta su A4 è un foglio, non due pagine.
     * L'etichetta leggibile la costruisce la UI: qui non ci sono risorse.
     */
    val isSheet: Boolean get() = scanMode.isTwoSided

    /**
     * Il record com'è da scrivere su disco, senza campi estratti: [fields]
     * serve solo a leggere metadati che li contengono.
     */
    fun forStorage(): DocumentRecord = if (fields.isEmpty()) this else copy(fields = emptyList())
}
