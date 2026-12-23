package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.data.AppSettings
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.PageEntry
import it.example.docscan.data.ScanMode
import it.example.docscan.ocr.PageText

/** Dialoghi e pannelli non sono qui: stanno in [Dialogs]. */
enum class Screen { LIBRARY, FOLDER, TRASH, REVIEW, DETAIL, PAGE_EDIT }

enum class SortField { NAME, MODIFIED }

enum class ExportStage { CLOSED, DESTINATIONS, FOLDERS, BUSY }

data class PendingScan(
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    val pageUris: List<Uri> = emptyList(),
    val searchText: String = "",
    val fileName: String = "",
    val fileNameEdited: Boolean = false,
    /** Vero dopo la prima lettura, o subito se la lettura è spenta. */
    val analyzed: Boolean = false,
    val selectedPage: Int = 0,
    /**
     * Testo letto pagina per pagina, con le posizioni, per il testo
     * selezionabile del PDF. Vale solo se corrisponde a [pageUris] (vedi [textForPdf]).
     */
    val pageText: List<PageText?> = emptyList(),
    val pageTextFor: List<Uri> = emptyList(),
    val readText: Boolean = true,
) {

    /**
     * Il testo per il PDF, se è stato letto dalle pagine attuali. Dopo aver
     * tolto o aggiunto una pagina vale null finché la nuova lettura non
     * finisce, perché un PDF senza testo è meglio di un testo sopra la pagina
     * sbagliata.
     */
    val textForPdf: List<PageText?>? get() = pageText.takeIf { pageTextFor == pageUris && it.size == pageUris.size }

    val pageCount: Int get() = pageUris.size.coerceAtLeast(1)
    val selectedUri: Uri? get() = pageUris.getOrNull(selectedPage)
}

data class ScanUi(
    val mode: ScanMode = ScanMode.DOCUMENT,
    val showModes: Boolean = false,
    val pending: PendingScan? = null,
    val reading: Boolean = false,
    val sharing: Boolean = false,
    val importing: Boolean = false,
    val exportStage: ExportStage = ExportStage.CLOSED,
    val pendingExportName: String? = null,
) {
    val busy: Boolean get() = reading || sharing

    val bothSidesCaptured: Boolean
        get() = mode.isTwoSided && (pending?.pageUris?.size ?: 0) >= 2
}

data class LibraryUi(
    /** Vero dopo il primo caricamento. Prima di allora una libreria vuota non vuol dire archivio vuoto. */
    val loaded: Boolean = false,
    val readingTextOf: String? = null,
    val folders: List<Folder> = emptyList(),
    val records: List<DocumentRecord> = emptyList(),
    val trash: List<DocumentRecord> = emptyList(),
    /** Id dei documenti selezionati. Finché non è vuoto, un tocco seleziona invece di aprire. */
    val selected: Set<String> = emptySet(),
    val unreadable: List<String> = emptyList(),
    val query: String = "",
    val openFolder: Folder? = null,
    val sortField: SortField = SortField.MODIFIED,
    /** Falso per avere in cima i più recenti. */
    val sortAscending: Boolean = false,
    val openDoc: DocumentRecord? = null,
) {
    val selectedRecords: List<DocumentRecord> get() = records.filter { it.id in selected }
}

data class Dialogs(
    val actionsFor: DocumentRecord? = null,
    val renaming: DocumentRecord? = null,
    val moving: List<DocumentRecord> = emptyList(),
    val creatingFolder: Boolean = false,
    val folderActions: Folder? = null,
    val renamingFolder: Folder? = null,
    val confirmingDelete: DeleteRequest? = null,
    /** Documento del cestino da ripristinare, in attesa di conferma. */
    val confirmingRestore: DocumentRecord? = null,
    val showSettings: Boolean = false,
) {
    val anyOpen: Boolean
        get() = actionsFor != null || renaming != null || moving.isNotEmpty() || creatingFolder ||
            folderActions != null || renamingFolder != null || confirmingDelete != null ||
            confirmingRestore != null || showSettings
}

data class UiState(
    val screen: Screen = Screen.LIBRARY,
    val scan: ScanUi = ScanUi(),
    val library: LibraryUi = LibraryUi(),
    val dialogs: Dialogs = Dialogs(),
    val settings: AppSettings = AppSettings(),
    val toast: String? = null,
    val pendingShareUris: List<String> = emptyList(),
    /** File ricevuti da un'altra app, da importare appena l'app è sbloccata. */
    val pendingImport: List<Uri> = emptyList(),
    /** Scansione rapida chiesta dal menu dell'icona, da aprire appena l'app è sbloccata. */
    val pendingQuickScan: Boolean = false,
    val pendingOpenUri: String? = null,
    val pageEdit: PageEditUi? = null,
    val locked: Boolean = false,
) {
    val canGoBack: Boolean
        get() = screen != Screen.LIBRARY ||
            library.query.isNotBlank() ||
            library.selected.isNotEmpty() ||
            scan.importing ||
            dialogs.anyOpen ||
            scan.showModes ||
            scan.exportStage != ExportStage.CLOSED
}

sealed interface PageScanRequest {
    data object Add : PageScanRequest

    /**
     * Una pagina sola, al posto di [target], che era in posizione [index]. Se
     * al ritorno in quella posizione c'è un'altra pagina, la scansione si ignora.
     */
    data class Retake(val index: Int, val target: PageEntry) : PageScanRequest
}

data class PageEditUi(
    val record: DocumentRecord,
    val edit: PageEditState,
    val saving: Boolean = false,
    val confirmDiscard: Boolean = false,
    val scanRequest: PageScanRequest? = null,
)
