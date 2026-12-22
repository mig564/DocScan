package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.data.AppSettings
import it.example.docscan.data.DocKind
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.PageEntry
import it.example.docscan.data.ScanMode
import it.example.docscan.ocr.PageText

/** Le schermate dell'app. Dialoghi e pannelli non sono qui: stanno in [Dialogs]. */
enum class Screen { LIBRARY, FOLDER, TRASH, REVIEW, DETAIL, PAGE_EDIT }

/** Criterio di ordinamento nella schermata cartella. */
enum class SortField { NAME, MODIFIED }

/** Fasi del pannello di salvataggio. */
enum class ExportStage { CLOSED, DESTINATIONS, FOLDERS, BUSY }

/** Scansione acquisita e non ancora salvata. */
data class PendingScan(
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    val pageUris: List<Uri> = emptyList(),
    val searchText: String = "",
    val kind: DocKind = DocKind.FORM,
    val fileName: String = "",
    /** Vero quando l'utente ha modificato il nome; da quel momento l'OCR non lo propone più. */
    val fileNameEdited: Boolean = false,
    /** Vero quando la revisione è pronta, cioè dopo la prima lettura, o subito se la lettura è spenta. */
    val analyzed: Boolean = false,
    /** Pagina in anteprima nella schermata di revisione. */
    val selectedPage: Int = 0,
    /**
     * Testo letto pagina per pagina, con le posizioni, per il testo
     * selezionabile del PDF. Vale solo se corrisponde a [pageUris] (vedi [textForPdf]).
     */
    val pageText: List<PageText?> = emptyList(),
    /** Le pagine a cui si riferisce [pageText]. */
    val pageTextFor: List<Uri> = emptyList(),
    /**
     * Vero se per questa scansione si legge il testo. Parte dall'impostazione,
     * e si cambia in revisione per la sola scansione in corso.
     */
    val readText: Boolean = true,
) {

    /**
     * Il testo per il PDF, se è stato letto dalle pagine attuali. Dopo aver
     * tolto o aggiunto una pagina vale null finché la nuova lettura non
     * finisce, perché un PDF senza testo è meglio di un testo sopra la pagina
     * sbagliata.
     */
    val textForPdf: List<PageText?>? get() = pageText.takeIf { pageTextFor == pageUris && it.size == pageUris.size }

    /** Numero di pagine, almeno 1. */
    val pageCount: Int get() = pageUris.size.coerceAtLeast(1)
    /** La pagina in anteprima, o null se non ce ne sono. */
    val selectedUri: Uri? get() = pageUris.getOrNull(selectedPage)
}

/** Scansione: modalità, sessione in revisione e salvataggio. */
data class ScanUi(
    val mode: ScanMode = ScanMode.DOCUMENT,
    /** Pannello di scelta della modalità, aperto da "Scansiona". */
    val showModes: Boolean = false,
    val pending: PendingScan? = null,
    /** OCR in corso sulla scansione in revisione. */
    val reading: Boolean = false,
    /** PDF in preparazione per la condivisione. */
    val sharing: Boolean = false,
    /** File di un'altra app in lettura, prima della revisione. */
    val importing: Boolean = false,
    val exportStage: ExportStage = ExportStage.CLOSED,
    /** Nome da proporre al selettore di esportazione; l'Activity lo consuma. */
    val pendingExportName: String? = null,
) {
    /** Vero mentre la revisione non accetta salvataggi. */
    val busy: Boolean get() = reading || sharing

    /** Vero quando entrambe le facciate di una tessera sono state acquisite. */
    val bothSidesCaptured: Boolean
        get() = mode.isTwoSided && (pending?.pageUris?.size ?: 0) >= 2
}

/** Archivio: cosa contiene e come lo si sta guardando. */
data class LibraryUi(
    /** Vero dopo il primo caricamento. Prima di allora una libreria vuota non vuol dire archivio vuoto. */
    val loaded: Boolean = false,
    /** Il documento di cui si sta leggendo il testo, se ce n'è uno. */
    val readingTextOf: String? = null,
    val folders: List<Folder> = emptyList(),
    /** Documenti dell'archivio, senza quelli nel cestino. */
    val records: List<DocumentRecord> = emptyList(),
    /** Documenti nel cestino, dall'ultimo eliminato. */
    val trash: List<DocumentRecord> = emptyList(),
    /** Id dei documenti selezionati. Finché non è vuoto, un tocco seleziona invece di aprire. */
    val selected: Set<String> = emptySet(),
    /** File dell'archivio che non si riesce a decifrare o interpretare. */
    val unreadable: List<String> = emptyList(),
    val query: String = "",
    /** Id della cartella filtrata, o [FILTER_ALL]. */
    val filter: String = FILTER_ALL,
    /** Modalità modifica delle cartelle: riordino, rinomina, eliminazione. */
    val editing: Boolean = false,
    /** Cartella aperta a schermo intero. */
    val openFolder: Folder? = null,
    val sortField: SortField = SortField.MODIFIED,
    /** Falso per avere in cima i più recenti. */
    val sortAscending: Boolean = false,
    /** Documento aperto nel dettaglio. */
    val openDoc: DocumentRecord? = null,
) {
    /** I documenti selezionati, nell'ordine dell'archivio. */
    val selectedRecords: List<DocumentRecord> get() = records.filter { it.id in selected }

    companion object {
        /** Filtro "tutte le cartelle". L'etichetta mostrata la traduce la libreria. */
        const val FILTER_ALL = "__all__"
    }
}

/** Dialoghi e pannelli aperti sopra le schermate. */
data class Dialogs(
    /** Documento di cui è aperto il menu delle azioni. */
    val actionsFor: DocumentRecord? = null,
    val renaming: DocumentRecord? = null,
    /** Documenti per cui è aperto il selettore di cartella; nessuno se è chiuso. */
    val moving: List<DocumentRecord> = emptyList(),
    val creatingFolder: Boolean = false,
    val renamingFolder: Folder? = null,
    /** Eliminazione in attesa di conferma. Finché è qui, non si è cancellato nulla. */
    val confirmingDelete: DeleteRequest? = null,
    val showSettings: Boolean = false,
) {
    /** Vero se almeno un dialogo o pannello è aperto. */
    val anyOpen: Boolean
        get() = actionsFor != null || renaming != null || moving.isNotEmpty() || creatingFolder ||
            renamingFolder != null || confirmingDelete != null || showSettings
}

/**
 * Tutto lo stato dell'interfaccia. Le schermate lo leggono, e a cambiarlo sono i
 * controller.
 */
data class UiState(
    val screen: Screen = Screen.LIBRARY,
    val scan: ScanUi = ScanUi(),
    val library: LibraryUi = LibraryUi(),
    val dialogs: Dialogs = Dialogs(),
    val settings: AppSettings = AppSettings(),
    /** Messaggio in fondo allo schermo, che sparisce da solo. */
    val toast: String? = null,
    /** Uri da passare all'intent di condivisione; l'Activity le consuma. */
    val pendingShareUris: List<String> = emptyList(),
    /** File ricevuti da un'altra app, da importare appena l'app è sbloccata. */
    val pendingImport: List<Uri> = emptyList(),
    /** PDF da aprire in un'altra app con "Apri con…"; l'Activity lo consuma. */
    val pendingOpenUri: String? = null,
    /** Modifica delle pagine del documento aperto, se è in corso. */
    val pageEdit: PageEditUi? = null,
    /** Vero mentre l'app è bloccata e si vede solo la schermata di sblocco. */
    val locked: Boolean = false,
) {
    /** Vero se il tasto indietro ha qualcosa da chiudere dentro l'app. */
    val canGoBack: Boolean
        get() = screen != Screen.LIBRARY ||
            library.query.isNotBlank() ||
            library.selected.isNotEmpty() ||
            scan.importing ||
            dialogs.anyOpen ||
            scan.showModes ||
            scan.exportStage != ExportStage.CLOSED
}

/** Richiesta allo scanner partita da "Modifica pagine"; l'Activity la consuma. */
sealed interface PageScanRequest {
    /** Pagine nuove, in fondo. */
    data object Add : PageScanRequest

    /**
     * Una pagina sola, al posto di [target], che era in posizione [index]. Se
     * al ritorno in quella posizione c'è un'altra pagina, la scansione si ignora.
     */
    data class Retake(val index: Int, val target: PageEntry) : PageScanRequest
}

/**
 * Stato della schermata "Modifica pagine".
 *
 * @param record il documento com'era all'apertura della modifica
 * @param saving vero mentre "Fatto" scrive l'archivio
 * @param confirmDiscard vero mentre si chiede se scartare le modifiche
 */
data class PageEditUi(
    val record: DocumentRecord,
    val edit: PageEditState,
    val saving: Boolean = false,
    val confirmDiscard: Boolean = false,
    val scanRequest: PageScanRequest? = null,
)
