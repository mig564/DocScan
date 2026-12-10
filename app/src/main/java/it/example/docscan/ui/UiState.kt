package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.data.AppSettings
import it.example.docscan.data.DocKind
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.ExtractedField
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.ScanMode

enum class Screen { LIBRARY, FOLDER, REVIEW, DETAIL }

/** Criterio di ordinamento nella schermata cartella. */
enum class SortField { NAME, MODIFIED }

/** Fasi del pannello di salvataggio. */
enum class ExportStage { CLOSED, DESTINATIONS, FOLDERS, BUSY }

/** Id della mensola virtuale "Scansioni recenti": non esiste su disco. */
const val FOLDER_RECENT = "__recent"

/** Id della mensola virtuale con gli esiti della ricerca: non esiste su disco. */
const val FOLDER_SEARCH = "__results"

/** Scansione acquisita e non ancora salvata. */
data class PendingScan(
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    val pageUris: List<Uri> = emptyList(),
    val fields: List<ExtractedField> = emptyList(),
    val searchText: String = "",
    val kind: DocKind = DocKind.FORM,
    val fileName: String = "",
    /** Vero quando l'utente ha modificato il nome: da lì l'OCR non lo propone più. */
    val fileNameEdited: Boolean = false,
    /** Vero dopo la prima lettura OCR: prima i campi sono ancora vuoti. */
    val analyzed: Boolean = false,
    /** Pagina in anteprima nella schermata di revisione. */
    val selectedPage: Int = 0,
) {
    val pageCount: Int get() = pageUris.size.coerceAtLeast(1)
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
    val loading: Boolean = true,
    val folders: List<Folder> = emptyList(),
    val records: List<DocumentRecord> = emptyList(),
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
    /** Falso: più recenti in cima. */
    val sortAscending: Boolean = false,
    /** Documento aperto nel dettaglio. */
    val openDoc: DocumentRecord? = null,
) {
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
    /** Documento per cui è aperto il selettore di cartella. */
    val movingDoc: DocumentRecord? = null,
    val creatingFolder: Boolean = false,
    val renamingFolder: Folder? = null,
    /** Eliminazione in attesa di conferma: finché è qui non si è cancellato nulla. */
    val confirmingDelete: DeleteRequest? = null,
    val showSettings: Boolean = false,
) {
    /** Vero se almeno un dialogo o pannello è aperto. */
    val anyOpen: Boolean
        get() = actionsFor != null || renaming != null || movingDoc != null || creatingFolder ||
            renamingFolder != null || confirmingDelete != null || showSettings
}

data class UiState(
    val screen: Screen = Screen.LIBRARY,
    val scan: ScanUi = ScanUi(),
    val library: LibraryUi = LibraryUi(),
    val dialogs: Dialogs = Dialogs(),
    val settings: AppSettings = AppSettings(),
    /** Messaggio in fondo allo schermo; si spegne da solo. */
    val toast: String? = null,
    /** Uri da passare all'intent di condivisione; l'Activity la consuma. */
    val pendingShareUri: String? = null,
) {
    /** Vero se il tasto indietro ha qualcosa da chiudere dentro l'app. */
    val canGoBack: Boolean
        get() = screen != Screen.LIBRARY ||
            library.query.isNotBlank() ||
            dialogs.anyOpen ||
            scan.showModes ||
            scan.exportStage != ExportStage.CLOSED
}
