package it.example.docscan.ui

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.example.docscan.R
import it.example.docscan.data.AccentColor
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.AppSettings
import it.example.docscan.data.CardStyle
import it.example.docscan.data.DocKind
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.ExtractedField
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder
import it.example.docscan.data.ScanCache
import it.example.docscan.data.ScanMode
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.ThemeMode
import it.example.docscan.data.withLanguage
import it.example.docscan.ocr.FieldExtractor
import it.example.docscan.ocr.Ocr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { LIBRARY, FOLDER, REVIEW, DETAIL }

/** Criterio di ordinamento nella schermata cartella. */
enum class SortField { NAME, MODIFIED }

/** Id della cartella virtuale "Scansioni recenti": non esiste su disco. */
const val FOLDER_RECENT = "__recenti"

/** Mensola virtuale con gli esiti della ricerca. */
const val FOLDER_SEARCH = "__risultati"
private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/**
 * Età oltre la quale una pagina dello scanner rimasta in cache è di una
 * sessione persa. Abbondante: una scansione appena fatta non va mai toccata.
 */
private const val STALE_SCAN_MS = 60L * 60 * 1000

/** I titoli proposti dall'OCR si accorciano di più: sono un'ipotesi, non una scelta. */
private const val SUGGESTED_TITLE_LENGTH = 60

/** Stato del foglio di salvataggio, che nel design ha tre fasi. */
enum class ExportStage { CLOSED, DESTINATIONS, FOLDERS, BUSY }

/** Scansione appena acquisita, non ancora salvata. */
data class PendingScan(
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    val fitMode: FitMode = FitMode.TRUE_SCALE,
    val pageUris: List<Uri> = emptyList(),
    val fields: List<ExtractedField> = emptyList(),
    val searchText: String = "",
    val kind: DocKind = DocKind.FORM,
    val fileName: String = "",
    /**
     * Vero quando l'utente ha toccato il nome: da lì in poi l'OCR non lo
     * propone più. Il nome arriva dopo le pagine, quando finisce la lettura.
     */
    val fileNameEdited: Boolean = false,
    /** Vero dopo la prima lettura OCR: prima i campi sono ancora vuoti. */
    val analyzed: Boolean = false,
    /** Pagina attualmente in anteprima nella schermata di revisione. */
    val selectedPage: Int = 0,
) {
    val pageCount: Int get() = pageUris.size.coerceAtLeast(1)
    val selectedUri: Uri? get() = pageUris.getOrNull(selectedPage)
}

data class UiState(
    val screen: Screen = Screen.LIBRARY,
    val loading: Boolean = true,
    /** OCR in corso sulla scansione in revisione. */
    val busy: Boolean = false,
    /** PDF in preparazione per la condivisione. Separato da [busy]: finiscono in momenti diversi. */
    val sharing: Boolean = false,
    val folders: List<Folder> = emptyList(),
    val records: List<DocumentRecord> = emptyList(),
    val query: String = "",
    val filter: String = FILTER_ALL,
    val editing: Boolean = false,
    val pending: PendingScan? = null,
    val exportStage: ExportStage = ExportStage.CLOSED,
    val openDoc: DocumentRecord? = null,
    val toast: String? = null,
    val settings: AppSettings = AppSettings(),
    val showSettings: Boolean = false,
    /** Foglio di scelta della modalità, aperto da "Scansiona". */
    val showScanModes: Boolean = false,
    val scanMode: ScanMode = ScanMode.DOCUMENT,
    /** Uri pronta da passare all'intent di condivisione; l'Activity la consuma. */
    val pendingShareUri: String? = null,
    /** Nome da proporre al selettore di esportazione; l'Activity lo consuma. */
    val pendingExportName: String? = null,
    /** Cartella aperta a schermo intero, con i documenti in righe. */
    val openFolder: Folder? = null,
    val sortField: SortField = SortField.MODIFIED,
    /** Predefinito: più recenti in cima, come nella libreria. */
    val sortAscending: Boolean = false,
    /** Documento su cui è stata fatta una pressione lunga. */
    val actionsFor: DocumentRecord? = null,
    /** File dell'archivio che non si riesce a decifrare o interpretare. */
    val unreadable: List<String> = emptyList(),
    /** Cartella in fase di rinomina. */
    val renamingFolder: Folder? = null,
    /** Vero mentre è aperto il dialogo di creazione cartella. */
    val creatingFolder: Boolean = false,
    /** Documento per cui è aperto il selettore di cartella. */
    val movingDoc: DocumentRecord? = null,
    /** Documento in fase di rinomina, con la bozza del nuovo titolo. */
    val renaming: DocumentRecord? = null,
    /** Eliminazione in attesa di conferma: finché è qui non si è cancellato nulla. */
    val confirmingDelete: DeleteRequest? = null,
) {
    companion object {
        /**
         * Sentinella del filtro "tutte le cartelle". Resta una costante fissa
         * perché viene confrontata con i nomi delle cartelle; l'etichetta
         * mostrata la traduce la libreria.
         */
        const val FILTER_ALL = "__tutte__"
    }
}

private const val FILTER_ALL = UiState.FILTER_ALL

class DocScanViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = DocumentRepository(app) { localizedContext() }
    private val settingsStore = SettingsStore(app)
    private val ocr = Ocr()
    private val scanCache = ScanCache(app.cacheDir)

    /** Lettura OCR in corso sulla scansione in revisione: una sola alla volta. */
    private var ocrJob: Job? = null

    /**
     * Pagine da cancellare appena finisce la condivisione in corso, che le sta
     * ancora leggendo per costruire il PDF. Toccata solo dal thread principale.
     */
    private val deferredScanDeletes = mutableListOf<File>()

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init {
        // Lettura sincrona: se il tema arrivasse in modo asincrono, l'app
        // lampeggerebbe in chiaro per un frame prima di passare allo scuro.
        _state.update { it.copy(settings = settingsStore.load()) }
        refresh()
        // Pagine in chiaro lasciate da una sessione persa (processo chiuso
        // durante la revisione). Qui nessuna scansione è ancora in corso.
        viewModelScope.launch(Dispatchers.IO) { scanCache.sweepStale(STALE_SCAN_MS) }
    }

    /**
     * Context con la lingua scelta dall'utente.
     *
     * Qui `stringResource` non esiste: non siamo in una composizione. Ogni testo
     * costruito dal ViewModel deve passare da qui, altrimenti seguirebbe la
     * lingua di sistema invece di quella impostata nell'app.
     *
     * Con "Sistema" restituisce il Context di partenza, senza costruirne uno
     * nuovo a vuoto.
     */
    private fun localizedContext(): Context =
        getApplication<Application>().withLanguage(_state.value.settings.language)

    /** Resources con la lingua scelta, per le etichette costruite qui. */
    private fun res(): Resources = localizedContext().resources

    /** Stringa localizzata, con o senza segnaposto. */
    private fun str(@StringRes id: Int, vararg args: Any): String {
        val ctx = localizedContext()
        return if (args.isEmpty()) ctx.getString(id) else ctx.getString(id, *args)
    }

    /**
     * Come [str] ma per i plurali, che vanno risolti con la quantità.
     *
     * Serve una funzione a parte perché il ViewModel non è composable e non può
     * usare `pluralStringResource`.
     */
    private fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        localizedContext().resources.getQuantityString(id, count, *args)

    /**
     * Unico punto di caricamento dei documenti. Registra anche i file
     * illeggibili, così nessun percorso può dimenticarsene.
     */
    private suspend fun loadRecords(): List<DocumentRecord> {
        val archive = runCatching { repo.loadArchive() }
            .getOrDefault(DocumentRepository.ArchiveContents(emptyList(), emptyList()))
        _state.update { it.copy(unreadable = archive.unreadable) }
        return archive.records
    }

    /** Ricarica cartelle e documenti. Chiamata all'avvio e dopo ogni modifica all'archivio. */
    private fun refresh() {
        viewModelScope.launch {
            val folders = repo.folders()
            val records = loadRecords()
            _state.update {
                it.copy(folders = folders, records = records, loading = false)
            }
        }
    }

    // -------------------------------------------------------- Navigazione

    /** Apre un documento nel dettaglio. */
    fun openDocument(record: DocumentRecord) =
        _state.update { it.copy(openDoc = record, screen = Screen.DETAIL) }

    /**
     * Back gerarchico: chiude prima l'overlay più interno, e da un documento
     * aperto dentro una cartella torna alla cartella, non alla libreria.
     */
    fun goBack() {
        val s = _state.value
        when {
            s.confirmingDelete != null -> cancelDelete()
            s.renaming != null -> cancelRename()
            s.renamingFolder != null -> cancelFolderRename()
            s.creatingFolder -> cancelFolderCreate()
            s.movingDoc != null -> cancelMove()
            s.actionsFor != null -> hideActions()
            s.showSettings -> closeSettings()
            // Il pannello di salvataggio si chiude un passo alla volta: dalla
            // scelta della cartella si torna alle destinazioni, e da lì
            // all'anteprima. Durante il salvataggio il back non fa nulla,
            // perché interromperlo lascerebbe l'archivio a metà.
            s.exportStage == ExportStage.BUSY -> Unit
            s.exportStage == ExportStage.FOLDERS -> backToDestinations()
            s.exportStage != ExportStage.CLOSED -> closeExport()
            s.showScanModes -> closeScanModes()
            // Uscire dalla ricerca prima di lasciare la schermata: il back
            // annulla l'ultima cosa fatta, e l'ultima cosa era cercare.
            s.screen == Screen.LIBRARY && s.query.isNotBlank() -> setQuery("")
            s.screen == Screen.DETAIL && s.openFolder != null ->
                _state.update { it.copy(screen = Screen.FOLDER, openDoc = null) }
            s.screen == Screen.FOLDER -> closeFolder()
            else -> backToLibrary()
        }
    }

    /**
     * Torna alla libreria azzerando cartella aperta e scansione in revisione.
     *
     * Per il tasto indietro usare [goBack], che chiude un livello alla volta.
     */
    fun backToLibrary() {
        // Una scansione in revisione si scarta come con "scarta": OCR fermato
        // e pagine in chiaro cancellate, non solo dimenticate.
        if (_state.value.pending != null) discardScan()
        _state.update { it.copy(screen = Screen.LIBRARY, openDoc = null, openFolder = null) }
    }

    // ----------------------------------------------------------- Archivio

    /** Aggiorna il testo di ricerca. */
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    /** Cambia il filtro per cartella. */
    fun setFilter(f: String) = _state.update { it.copy(filter = f) }
    /** Entra o esce dalla modalità modifica delle cartelle. */
    fun toggleEditing() = _state.update { it.copy(editing = !it.editing) }

    /**
     * Le mensole visibili: filtro per cartella, poi ricerca full-text.
     * "Scansioni recenti" è virtuale — mostra gli ultimi documenti a
     * prescindere dalla cartella, come nel prototipo.
     */
    fun shelves(s: UiState): List<Pair<Folder, List<DocumentRecord>>> {
        val matching = repo.search(s.records, s.query)

        // Durante la ricerca si mostra un solo elenco di esiti. Con le mensole
        // normali lo stesso documento comparirebbe due volte, in "Scansioni
        // recenti" e nella sua cartella, e tutte le cartelle senza risultati
        // resterebbero visibili e vuote: sembrava che la ricerca non partisse.
        if (s.query.isNotBlank()) {
            val inScope = if (s.filter == FILTER_ALL) matching else {
                matching.filter { it.folderId == s.filter }
            }
            // Nessun esito: si restituisce una lista vuota, così compare il
            // messaggio "Nessun risultato" invece di una mensola che invita a
            // riempire una cartella che non esiste.
            if (inScope.isEmpty()) return emptyList()
            return listOf(Folder(FOLDER_SEARCH, str(R.string.shelf_results), -1) to inScope)
        }

        val cutoff = System.currentTimeMillis() - RECENT_WINDOW_MS
        val recents = Folder(FOLDER_RECENT, str(R.string.shelf_recent), -1) to
                matching.filter { it.createdAtEpochMs >= cutoff }
        val real = s.folders.map { folder ->
            folder to matching.filter { it.folderId == folder.id }
        }
        val filtered = if (s.filter == FILTER_ALL) listOf(recents) + real
        else real.filter { it.first.id == s.filter }

        // In modalità modifica si vedono anche le cartelle vuote, per poterle
        // riordinare o eliminare.
        return if (s.editing) filtered
        else filtered.filter { it.second.isNotEmpty() || s.filter != FILTER_ALL }
    }

    /** Apre una cartella a schermo intero. */
    fun openFolder(folder: Folder) =
        _state.update { it.copy(openFolder = folder, screen = Screen.FOLDER) }

    /** Chiude la cartella e torna alla libreria. */
    fun closeFolder() =
        _state.update { it.copy(openFolder = null, screen = Screen.LIBRARY) }

    /** Cambia il criterio di ordinamento. */
    fun setSortField(field: SortField) = _state.update { it.copy(sortField = field) }

    /** Inverte crescente e decrescente. */
    fun toggleSortDirection() = _state.update { it.copy(sortAscending = !it.sortAscending) }

    /**
     * Documenti della cartella aperta, filtrati dalla ricerca e ordinati.
     * L'ordinamento per nome usa un confronto case-insensitive: "fattura" e
     * "Fattura" devono stare vicini, non in due blocchi separati.
     */
    fun folderDocuments(s: UiState): List<DocumentRecord> {
        val folder = s.openFolder ?: return emptyList()
        val matching = repo.search(s.records, s.query)
        // "Scansioni recenti" è una vista, non una cartella: nessun documento
        // ha quel folderId, quindi filtrarci sopra darebbe sempre zero risultati.
        val docs = if (folder.id == FOLDER_SEARCH) {
            matching
        } else if (folder.id == FOLDER_RECENT) {
            val cutoff = System.currentTimeMillis() - RECENT_WINDOW_MS
            matching.filter { it.createdAtEpochMs >= cutoff }
        } else {
            matching.filter { it.folderId == folder.id }
        }
        val sorted = when (s.sortField) {
            SortField.NAME -> docs.sortedBy { it.title.lowercase() }
            SortField.MODIFIED -> docs.sortedBy { it.createdAtEpochMs }
        }
        return if (s.sortAscending) sorted else sorted.reversed()
    }

    // ------------------------------------------------- Azioni sul documento

    /** Apre il menu di un documento. */
    fun showActions(record: DocumentRecord) = _state.update { it.copy(actionsFor = record) }
    /** Chiude il menu. */
    fun hideActions() = _state.update { it.copy(actionsFor = null) }

    /** Apre il dialogo di rinomina di un documento. */
    fun startRename(record: DocumentRecord) =
        _state.update { it.copy(actionsFor = null, renaming = record) }

    /** Chiude il dialogo senza salvare. */
    fun cancelRename() = _state.update { it.copy(renaming = null) }

    /** Rinomina un documento, ripulendo i caratteri non ammessi nei nomi file. */
    fun renameDocument(record: DocumentRecord, newTitle: String) {
        val clean = ArchiveRules.cleanTitle(newTitle)
        if (clean.isBlank()) {
            _state.update { it.copy(renaming = null) }
            toast(str(R.string.msg_name_empty))
            return
        }
        viewModelScope.launch {
            // Stessa regola del salvataggio: nella cartella non possono restare
            // due documenti con lo stesso nome. Null: il documento è stato
            // eliminato nel frattempo.
            // Al repository va il testo digitato, non quello già accorciato:
            // maschera le carte prima di accorciare, così un numero tagliato
            // al bordo non sfugge al mascheramento.
            val updated = repo.renameRecord(record.id, newTitle) ?: return@launch cancelRename()
            val unique = updated.title
            val records = loadRecords()
            _state.update {
                it.copy(
                    renaming = null,
                    records = records,
                    openDoc = if (it.openDoc?.id == record.id) updated else it.openDoc,
                    toast = str(R.string.msg_renamed_to, unique),
                )
            }
        }
    }

    /** Apre il dialogo di creazione cartella. */
    fun startFolderCreate() = _state.update { it.copy(creatingFolder = true) }
    /** Chiude il dialogo senza creare nulla. */
    fun cancelFolderCreate() = _state.update { it.copy(creatingFolder = false) }

    /**
     * Errore da mostrare nel dialogo, null se il nome va bene. Sta qui perché è
     * il ViewModel a conoscere le cartelle, e la regola serve identica a
     * creazione e rinomina.
     *
     * Il confronto è sul nome mostrato, non sul campo `name`: le cartelle
     * predefinite hanno `name` vuoto e il nome vero nella chiave tradotta.
     * Confrontando il campo grezzo, "Fatture" passava il controllo del dialogo
     * e poi veniva rifiutato dal repository con un messaggio generico.
     */
    fun folderNameError(name: String, exceptId: String? = null): String? {
        val clean = name.trim()
        val res = res()
        return when {
            clean.isBlank() -> str(R.string.msg_name_empty)
            _state.value.folders.any {
                it.id != exceptId && folderName(res, it).trim().equals(clean, ignoreCase = true)
            } -> str(R.string.msg_name_taken)
            else -> null
        }
    }

    /** Crea una cartella. Non fa nulla se il nome è vuoto o già in uso: vedi [folderNameError]. */
    fun createFolder(name: String) {
        viewModelScope.launch {
            val folders = repo.addFolder(name)
            if (folders == null) {
                toast(str(R.string.msg_name_invalid))
                return@launch
            }
            _state.update {
                it.copy(
                    folders = folders,
                    creatingFolder = false,
                    toast = str(R.string.msg_folder_created, name.trim()),
                )
            }
        }
    }

    /**
     * Elimina una cartella e sposta i suoi documenti in "Da ordinare".
     *
     * I documenti non si cancellano mai insieme alla cartella: chi riordina
     * l'archivio non si aspetta di perdere delle scansioni.
     */
    fun deleteFolder(folder: Folder) {
        viewModelScope.launch {
            // Null: la cartella non si elimina ("Da ordinare"). Niente messaggio
            // di successo per qualcosa che non è successo.
            val folders = repo.deleteFolder(folder.id) ?: return@launch
            val records = loadRecords()
            _state.update {
                it.copy(
                    folders = folders,
                    records = records,
                    // Un filtro o una cartella aperta che puntano alla cartella
                    // appena eliminata lascerebbero la libreria vuota, senza
                    // nessuna pastiglia selezionata per uscirne.
                    filter = if (it.filter == folder.id) FILTER_ALL else it.filter,
                    openFolder = if (it.openFolder?.id == folder.id) null else it.openFolder,
                    screen = if (it.openFolder?.id == folder.id && it.screen == Screen.FOLDER) Screen.LIBRARY else it.screen,
                    toast = str(R.string.msg_folder_deleted),
                )
            }
        }
    }

    /** "Da ordinare" raccoglie i documenti delle cartelle eliminate, quindi resta. */
    fun canDeleteFolder(folder: Folder): Boolean = folder.id != DocumentRepository.FOLDER_UNSORTED

    /** Sposta una cartella di una posizione nell'elenco. */
    fun moveFolder(folder: Folder, delta: Int) {
        viewModelScope.launch {
            val folders = repo.moveFolder(folder.id, delta)
            _state.update { it.copy(folders = folders) }
        }
    }

    // ------------------------------------------------------------ Scansione

    /**
     * Chiamata quando ML Kit restituisce le pagine acquisite.
     *
     * Ogni avvio dello scanner è indipendente: per aggiungere pagine si accoda
     * il nuovo risultato a quello in revisione e si rifà l'OCR sull'insieme. La
     * MRZ o un totale possono stare sulla pagina appena aggiunta.
     *
     * Le pagine entrano subito nello stato, l'OCR arriva dopo con
     * [analyzePending]. Prima la scansione veniva scritta solo a OCR finito,
     * partendo da una copia presa all'inizio: una pagina tolta o un nome
     * digitato nel frattempo venivano sovrascritti.
     */
    fun onScanned(newPages: List<Uri>) {
        if (newPages.isEmpty()) return
        _state.update { s ->
            val existing = s.pending
            val pages = (existing?.pageUris ?: emptyList()) + newPages
            s.copy(
                screen = Screen.REVIEW,
                showScanModes = false,
                pending = (existing ?: PendingScan()).copy(
                    scanMode = s.scanMode,
                    pageUris = pages,
                    selectedPage = if (existing == null) 0 else pages.lastIndex,
                ),
            )
        }
        analyzePending()
    }

    /** Pagina mostrata nell'anteprima grande. */
    fun selectPage(index: Int) = _state.update { s ->
        val pending = s.pending
        if (pending == null || index !in pending.pageUris.indices) s
        else s.copy(pending = pending.copy(selectedPage = index))
    }

    /**
     * Elimina una pagina e riestrae i campi dalle rimanenti: altrimenti
     * resterebbero dati letti da una pagina che non c'è più. Se non resta
     * nulla, la scansione viene scartata.
     *
     * La pagina sparisce subito dallo stato corrente, non da una copia, e il
     * suo file in chiaro viene cancellato.
     */
    fun removePage(index: Int) {
        val pending = _state.value.pending ?: return
        val removed = pending.pageUris.getOrNull(index) ?: return
        if (pending.pageUris.size == 1) {
            discardScan()
            return
        }

        _state.update { s ->
            val current = s.pending ?: return@update s
            val i = current.pageUris.indexOf(removed)
            if (i < 0) return@update s
            val remaining = current.pageUris.toMutableList().apply { removeAt(i) }
            s.copy(
                pending = current.copy(
                    pageUris = remaining,
                    selectedPage = i.coerceAtMost(remaining.lastIndex),
                ),
                toast = str(R.string.msg_page_deleted),
            )
        }
        deleteScanFiles(listOf(removed))
        analyzePending()
    }

    /**
     * Legge le pagine della scansione in revisione e ne estrae i campi.
     *
     * Annulla la lettura precedente, se c'è: conta solo quella delle pagine
     * attuali. Il risultato tocca solo campi, testo e tipo, e solo se le
     * pagine sono ancora quelle lette: nome, adattamento e pagine restano
     * quelli dello stato corrente.
     */
    private fun analyzePending() {
        val pages = _state.value.pending?.pageUris ?: return
        ocrJob?.cancel()
        _state.update { it.copy(busy = true) }
        ocrJob = viewModelScope.launch {
            // Righe, non testo appiattito: l'estrattore si ancora alle etichette
            // e ha bisogno di sapere cosa sta sulla stessa riga di cosa.
            val lines = withContext(Dispatchers.Default) {
                ocr.readAllLines(getApplication(), pages)
            }
            val result = FieldExtractor.extract(lines)
            _state.update { s ->
                val current = s.pending
                when {
                    // Scansione scartata nel frattempo: niente da aggiornare.
                    current == null -> s.copy(busy = false)
                    // Pagine cambiate: c'è già un'altra lettura in corso, e
                    // questo risultato descrive pagine che non ci sono più.
                    current.pageUris != pages -> s
                    else -> s.copy(
                        busy = false,
                        pending = current.copy(
                            fields = result.fields,
                            // Testo con i numeri di carta mascherati: il PAN
                            // completo non deve entrare nell'archivio nemmeno via ricerca.
                            searchText = result.searchableText,
                            kind = result.kind,
                            analyzed = true,
                            // Il nome scelto a mano non va sovrascritto, e nemmeno
                            // quello proposto da una lettura precedente.
                            fileName = if (current.fileNameEdited || current.fileName.isNotBlank()) {
                                current.fileName
                            } else {
                                sanitizeFileName(result.suggestedTitle)
                            },
                        ),
                    )
                }
            }
        }
    }

    /** Cambia il nome della scansione in revisione. */
    fun setFileName(name: String) = _state.update { s ->
        s.copy(pending = s.pending?.copy(fileName = name, fileNameEdited = true))
    }

    /** Butta via la scansione in revisione, con le sue pagine in chiaro. */
    fun discardScan() {
        ocrJob?.cancel()
        val pending = _state.value.pending
        _state.update {
            it.copy(pending = null, busy = false, screen = Screen.LIBRARY, exportStage = ExportStage.CLOSED)
        }
        pending?.let { deleteScanFiles(it.pageUris) }
    }

    /**
     * Cancella le pagine in chiaro lasciate dallo scanner, dopo che sono state
     * salvate cifrate o scartate. Solo i file dentro la cache dell'app.
     */
    private fun deleteScanFiles(uris: List<Uri>) {
        val files = uris.mapNotNull { uri -> uri.takeIf { it.scheme == "file" }?.path?.let(::File) }
        if (files.isEmpty()) return
        // Una condivisione sta ancora leggendo le pagine: si cancellano dopo.
        if (_state.value.sharing) {
            deferredScanDeletes += files
            return
        }
        viewModelScope.launch(Dispatchers.IO) { scanCache.delete(files) }
    }

    // -------------------------------------------------------- Salvataggio

    /** Apre il pannello di salvataggio. */
    fun openExport() = _state.update { it.copy(exportStage = ExportStage.DESTINATIONS) }
    /** Chiude il pannello di salvataggio. */
    fun closeExport() = _state.update { it.copy(exportStage = ExportStage.CLOSED) }
    /** Passa alla scelta della cartella. */
    fun showFolderPicker() = _state.update { it.copy(exportStage = ExportStage.FOLDERS) }
    /** Torna all'elenco delle destinazioni. */
    fun backToDestinations() = _state.update { it.copy(exportStage = ExportStage.DESTINATIONS) }

    /** Salvataggio nell'archivio interno cifrato. */
    fun saveToFolder(folder: Folder) {
        val pending = _state.value.pending ?: return
        viewModelScope.launch {
            _state.update { it.copy(exportStage = ExportStage.BUSY) }
            try {
                val record = repo.save(
                    title = pending.fileName,
                    folderId = folder.id,
                    pageUris = pending.pageUris,
                    fields = pending.fields,
                    searchText = pending.searchText,
                    kind = pending.kind,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                )
                // Salvate cifrate: le copie in chiaro dello scanner non servono più.
                deleteScanFiles(pending.pageUris)
                val records = loadRecords()
                _state.update {
                    it.copy(
                        exportStage = ExportStage.CLOSED,
                        pending = null,
                        openDoc = record,
                        screen = Screen.DETAIL,
                        records = records,
                        toast = str(R.string.msg_saved_in, folderName(res(), folder), record.pageLabel(res())),
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(exportStage = ExportStage.CLOSED) }
                toast(str(R.string.msg_save_failed, e.message ?: ""))
            }
        }
    }

    /**
     * Prepara l'esportazione con il selettore di sistema.
     *
     * Il nome proposto è quello che il documento avrà davvero in archivio, già
     * ripulito e numerato se serve: prima si proponeva il testo digitato, e il
     * file sul telefono poteva chiamarsi "Bolletta" mentre in archivio era
     * "Bolletta (2)", o contenere caratteri non validi. Come per la
     * condivisione, la Uri passa dallo stato e l'Activity apre il selettore.
     */
    fun requestExternalExport() {
        val pending = _state.value.pending ?: return
        viewModelScope.launch {
            val title = repo.uniqueTitle(pending.fileName, unsortedFolderId())
            _state.update { it.copy(pendingExportName = "$title.pdf") }
        }
    }

    /** Azzera il nome dopo che l'Activity ha aperto il selettore. */
    fun consumeExportName() = _state.update { it.copy(pendingExportName = null) }

    /** Cartella in cui finiscono i documenti esportati fuori dall'archivio. */
    private fun unsortedFolderId(): String =
        _state.value.folders.firstOrNull { it.id == DocumentRepository.FOLDER_UNSORTED }?.id
            ?: _state.value.folders.firstOrNull()?.id
            ?: DocumentRepository.FOLDER_UNSORTED

    /**
     * Esportazione verso una destinazione esterna. Salva comunque in archivio:
     * altrimenti dopo "Salva" la libreria resterebbe vuota.
     */
    fun onExternalDestinationChosen(destination: Uri) {
        val pending = _state.value.pending ?: return
        viewModelScope.launch {
            _state.update { it.copy(exportStage = ExportStage.BUSY) }
            try {
                val record = repo.save(
                    title = pending.fileName,
                    folderId = unsortedFolderId(),
                    pageUris = pending.pageUris,
                    fields = pending.fields,
                    searchText = pending.searchText,
                    kind = pending.kind,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                )
                val ok = repo.exportPdfTo(record, destination)
                // Salvate cifrate: le copie in chiaro dello scanner non servono più.
                deleteScanFiles(pending.pageUris)
                val records = loadRecords()
                _state.update {
                    it.copy(
                        exportStage = ExportStage.CLOSED,
                        pending = null,
                        openDoc = record,
                        screen = Screen.DETAIL,
                        records = records,
                        toast = if (ok) str(R.string.msg_exported, record.pageLabel(res()))
                        else str(R.string.msg_export_failed),
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(exportStage = ExportStage.CLOSED) }
                toast(str(R.string.msg_share_failed, e.message ?: ""))
            }
        }
    }

    /**
     * Esportazione nella cartella fissa scelta nelle impostazioni, senza
     * riaprire il selettore. Se il permesso non è più valido lo dice e tiene
     * comunque il documento in archivio, invece di perdere la scansione.
     */
    fun exportToDefaultFolder(treeUri: Uri) {
        val pending = _state.value.pending ?: return
        viewModelScope.launch {
            _state.update { it.copy(exportStage = ExportStage.BUSY) }
            try {
                val record = repo.save(
                    title = pending.fileName,
                    folderId = unsortedFolderId(),
                    pageUris = pending.pageUris,
                    fields = pending.fields,
                    searchText = pending.searchText,
                    kind = pending.kind,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                )
                // Il nome del PDF è quello del record, non quello digitato: se
                // l'archivio ha aggiunto un "(2)" per non avere due omonimi, il
                // file sul telefono deve chiamarsi allo stesso modo.
                val written = repo.exportPdfToTree(record, treeUri, "${record.title}.pdf")
                val label = _state.value.settings.defaultFolderLabel ?: str(R.string.export_folder)
                // Salvate cifrate: le copie in chiaro dello scanner non servono più.
                deleteScanFiles(pending.pageUris)
                val records = loadRecords()
                _state.update {
                    it.copy(
                        exportStage = ExportStage.CLOSED,
                        pending = null,
                        openDoc = record,
                        screen = Screen.DETAIL,
                        records = records,
                        toast = if (written != null) str(R.string.msg_exported_in, label)
                        else str(R.string.msg_permission_lost),
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(exportStage = ExportStage.CLOSED) }
                toast(str(R.string.msg_share_failed, e.message ?: ""))
            }
        }
    }

    // -------------------------------------------------------------- Dettaglio

    /**
     * Sostituisce il valore di un campo.
     *
     * Il campo si riconosce da etichetta e valore com'erano quando l'utente
     * l'ha toccato, non dalla sola posizione: se nel frattempo un altro campo
     * è stato tolto, l'indice punterebbe a quello sbagliato. La confidenza non
     * conta, perché "Conferma tutti" la cambia senza cambiare il campo. Se il
     * campo non c'è più, non si fa nulla.
     */
    fun updateField(record: DocumentRecord, index: Int, newValue: String) {
        val target = record.fields.getOrNull(index) ?: return
        editOpenDocument(record.id) { current ->
            val i = indexOfField(current.fields, target, index)
            if (i < 0) return@editOpenDocument current
            // Correzione manuale: la confidenza torna piena.
            val fields = current.fields.toMutableList()
            fields[i] = fields[i].copy(value = newValue, confidence = 1f)
            current.copy(fields = fields)
        }
    }

    /**
     * Campo aggiunto a mano. Confidenza piena: chi sta guardando il documento è
     * più affidabile dell'OCR con qualunque checksum.
     */
    fun addField(record: DocumentRecord, label: String, value: String) {
        val l = label.trim()
        val v = value.trim()
        if (l.isBlank() || v.isBlank()) {
            toast(str(R.string.msg_name_empty))
            return
        }
        editOpenDocument(record.id, toastOnSuccess = { str(R.string.msg_field_added, l) }) { current ->
            current.copy(fields = current.fields + ExtractedField(l, v, 1f))
        }
    }

    /** Toglie un campo dal documento. */
    fun removeField(record: DocumentRecord, index: Int) {
        val target = record.fields.getOrNull(index) ?: return
        editOpenDocument(record.id, toastOnSuccess = { str(R.string.msg_field_removed, target.label) }) { current ->
            val i = indexOfField(current.fields, target, index)
            if (i < 0) current else current.copy(fields = current.fields.toMutableList().apply { removeAt(i) })
        }
    }

    /**
     * Posizione attuale del campo che a schermo era [target] all'indice
     * [hint]: lo stesso indice se lì c'è ancora lo stesso campo, altrimenti il
     * primo con la stessa etichetta e lo stesso valore. -1 se non c'è più.
     */
    private fun indexOfField(fields: List<ExtractedField>, target: ExtractedField, hint: Int): Int {
        fun same(f: ExtractedField) = f.label == target.label && f.value == target.value
        if (fields.getOrNull(hint)?.let(::same) == true) return hint
        return fields.indexOfFirst(::same)
    }

    /**
     * Marca come verificati tutti i campi rimasti a bassa confidenza.
     *
     * Non ricontrolla nulla: è l'operatore che si assume la responsabilità di
     * quello che ha letto sullo schermo.
     */
    fun confirmAllFields(record: DocumentRecord) {
        editOpenDocument(record.id, toastOnSuccess = { str(R.string.msg_fields_confirmed) }) { current ->
            current.copy(fields = current.fields.map { if (it.needsReview) it.copy(confidence = 1f) else it })
        }
    }

    /**
     * Applica [transform] al documento com'è adesso in archivio e aggiorna lo
     * schermo. La lettura e la scrittura avvengono sotto il lock del
     * repository: due modifiche ravvicinate si applicano una dopo l'altra,
     * invece di partire dalla stessa copia vecchia e cancellarsi a vicenda.
     *
     * Se la modifica non cambia nulla (campo già tolto, documento eliminato)
     * non succede niente, e soprattutto non compare un messaggio di successo.
     */
    private fun editOpenDocument(
        id: String,
        toastOnSuccess: (() -> String)? = null,
        transform: (DocumentRecord) -> DocumentRecord,
    ) {
        viewModelScope.launch {
            val updated = repo.editRecord(id, transform) ?: return@launch
            val records = loadRecords()
            _state.update {
                it.copy(
                    openDoc = if (it.openDoc?.id == id) updated else it.openDoc,
                    records = records,
                    toast = toastOnSuccess?.invoke() ?: it.toast,
                )
            }
        }
    }

    // ------------------------------------------------ Conferma eliminazione

    /**
     * Chiede conferma prima di eliminare un documento. Il menu delle azioni si
     * chiude: il dialogo prende il suo posto, come fanno rinomina e sposta.
     */
    fun askDeleteDocument(record: DocumentRecord) =
        _state.update { it.copy(actionsFor = null, confirmingDelete = DeleteRequest.Document(record)) }

    /** Chiede conferma prima di eliminare una cartella, dicendo quanti documenti sposta. */
    fun askDeleteFolder(folder: Folder) = _state.update { s ->
        if (!canDeleteFolder(folder)) return@update s
        val count = s.records.count { it.folderId == folder.id }
        s.copy(confirmingDelete = DeleteRequest.Folder(folder, count))
    }

    /** Chiede conferma prima di rimuovere i file danneggiati. */
    fun askPurgeUnreadable() {
        if (_state.value.unreadable.isEmpty()) return
        _state.update { it.copy(confirmingDelete = DeleteRequest.Unreadable) }
    }

    /** Chiude il dialogo senza cancellare nulla. */
    fun cancelDelete() = _state.update { it.copy(confirmingDelete = null) }

    /** Esegue l'eliminazione confermata. */
    fun confirmDelete() {
        val request = _state.value.confirmingDelete ?: return
        _state.update { it.copy(confirmingDelete = null) }
        when (request) {
            is DeleteRequest.Document -> deleteDocument(request.record)
            is DeleteRequest.Folder -> deleteFolder(request.folder)
            DeleteRequest.Unreadable -> purgeUnreadable()
        }
    }

    /** Elimina un documento e i suoi file. Da chiamare solo dopo la conferma. */
    fun deleteDocument(record: DocumentRecord) {
        viewModelScope.launch {
            repo.deleteRecord(record)
            val records = loadRecords()
            _state.update {
                it.copy(
                    records = records,
                    openDoc = null,
                    actionsFor = null,
                    screen = if (it.openFolder != null) Screen.FOLDER else Screen.LIBRARY,
                    toast = str(R.string.msg_document_deleted),
                )
            }
        }
    }

    /** Decifra una pagina per mostrarla. Restituisce null se il file manca o è illeggibile. */
    suspend fun pageBitmap(record: DocumentRecord, index: Int = 0): Bitmap? =
        repo.pageBitmap(record, index)

    /**
     * Tutti i campi come testo, una riga per campo nel formato "etichetta: valore".
     *
     * Le etichette passano da [fieldLabel]: nel record sono chiavi, e senza
     * questo passaggio negli appunti finiva `field_total: € 2.480,00`.
     */
    fun copyAllText(record: DocumentRecord): String {
        val res = res()
        return record.fields.joinToString("\n") { "${fieldLabel(res, it.label)}: ${it.value}" }
    }

    // ------------------------------------------------- Archivio danneggiato

    /**
     * Elimina i file illeggibili. Mai in automatico: potrebbero essere
     * recuperabili da un backup del telefono.
     */
    fun purgeUnreadable() {
        val files = _state.value.unreadable
        if (files.isEmpty()) return
        viewModelScope.launch {
            val removed = repo.purgeUnreadable(files)
            val records = loadRecords()
            _state.update {
                it.copy(records = records, toast = plural(R.plurals.msg_purged, removed, removed))
            }
        }
    }

    // ------------------------------------------------------ Rinomina cartella

    /** Apre il dialogo di rinomina di una cartella. */
    fun startFolderRename(folder: Folder) = _state.update { it.copy(renamingFolder = folder) }
    /** Chiude il dialogo senza rinominare. */
    fun cancelFolderRename() = _state.update { it.copy(renamingFolder = null) }

    /**
     * Rinomina una cartella.
     *
     * Aggiorna anche la copia della cartella eventualmente aperta, che porta
     * ancora il nome vecchio: la schermata legge da lì per il titolo. Il filtro
     * non va toccato, perché lavora sugli id e una rinomina non lo invalida.
     *
     * Non fa nulla se il nome è vuoto o già usato.
     */
    fun renameFolder(folder: Folder, newName: String) {
        viewModelScope.launch {
            val folders = repo.renameFolder(folder.id, newName)
            if (folders == null) {
                toast(str(R.string.msg_name_invalid))
                return@launch
            }
            val clean = newName.trim()
            _state.update {
                it.copy(
                    folders = folders,
                    renamingFolder = null,
                    // La cartella aperta è una copia scattata all'apertura:
                    // senza questo aggiornamento l'intestazione continuerebbe a
                    // mostrare il nome vecchio finché non si esce e si rientra.
                    openFolder = if (it.openFolder?.id == folder.id)
                        it.openFolder.copy(name = clean) else it.openFolder,
                    toast = str(R.string.msg_folder_renamed),
                )
            }
        }
    }

    // ------------------------------------------------- Spostamento documento

    /** Apre il selettore per spostare un documento. */
    fun startMove(record: DocumentRecord) =
        _state.update { it.copy(actionsFor = null, movingDoc = record) }

    /** Chiude il selettore. */
    fun cancelMove() = _state.update { it.copy(movingDoc = null) }

    /** Sposta un documento in un'altra cartella. Cambia solo i metadati, i file restano dove sono. */
    fun moveDocument(record: DocumentRecord, folder: Folder) {
        viewModelScope.launch {
            val updated = repo.moveRecord(record.id, folder.id) ?: return@launch cancelMove()
            val records = loadRecords()
            _state.update {
                it.copy(
                    movingDoc = null,
                    records = records,
                    openDoc = if (it.openDoc?.id == record.id) updated else it.openDoc,
                    toast = str(R.string.msg_moved_to, folderName(res(), folder)),
                )
            }
        }
    }

    // -------------------------------------------------- Modalità scansione

    /** Apre il pannello con le modalità di scansione. */
    fun openScanModes() = _state.update { it.copy(showScanModes = true) }
    /** Chiude il pannello. */
    fun closeScanModes() = _state.update { it.copy(showScanModes = false) }
    /** Cambia modalità: documento, tessera o passaporto. */
    fun setScanMode(mode: ScanMode) = _state.update { it.copy(scanMode = mode) }

    /** Testo del pulsante: le modalità a due facciate dichiarano il passo. */
    fun scanButtonLabel(s: UiState): String = when {
        !s.scanMode.isTwoSided -> str(R.string.scan)
        s.pending == null || s.pending.pageUris.isEmpty() -> str(R.string.scan_front)
        else -> str(R.string.scan_back)
    }

    /**
     * Didascalia sempre presente: quando compariva solo nelle modalità a due
     * facciate, il pannello cambiava altezza passando da una all'altra.
     */
    fun scanStepLabel(s: UiState): String = when {
        !s.scanMode.isTwoSided -> str(R.string.step_document)
        s.pending == null || s.pending.pageUris.isEmpty() -> str(R.string.step_one_of_two)
        else -> str(R.string.step_two_of_two)
    }

    /**
     * Limite di pagine per singola sessione dello scanner.
     *
     * Nelle modalità a due facciate è una: fronte e retro si acquisiscono in due
     * sessioni distinte, così ciascuno finisce nel proprio riquadro del foglio.
     * Il totale resta quindi due, e una terza facciata non avrebbe comunque
     * posto sull'A4.
     */
    fun pageLimitForMode(): Int = if (_state.value.scanMode.isTwoSided) 1 else 10

    /**
     * Cambia l'adattamento dell'immagine sul foglio A4.
     *
     * Ha effetto solo sulle modalità a due facciate. Il PDF viene composto al
     * salvataggio, quindi la scelta può cambiare quante volte si vuole prima.
     */
    fun setFitMode(mode: FitMode) = _state.update { s ->
        s.copy(pending = s.pending?.copy(fitMode = mode))
    }

    /** Vero quando entrambe le facciate sono state acquisite. */
    fun bothSidesCaptured(s: UiState): Boolean =
        s.scanMode.isTwoSided && (s.pending?.pageUris?.size ?: 0) >= 2

    // ------------------------------------------------------- Condivisione

    /**
     * Condivide un documento già in archivio (dalla schermata di dettaglio).
     * La Uri finisce nello stato: l'Activity la consuma e lancia l'intent, così
     * il ViewModel non ha bisogno di conoscere il Context dell'Activity.
     */
    fun shareDocument(record: DocumentRecord) {
        viewModelScope.launch {
            val uri = repo.pdfForSharing(record)
            if (uri == null) {
                toast(str(R.string.msg_pdf_unavailable))
                return@launch
            }
            _state.update { it.copy(pendingShareUri = uri.toString(), actionsFor = null) }
        }
    }

    /**
     * Condivide la scansione senza salvarla in archivio.
     *
     * Prima salvava, cifrava e apriva il dettaglio: un'attesa per un lavoro che
     * l'utente non aveva chiesto. Ora genera solo il PDF e resta in revisione,
     * così dopo aver condiviso puoi comunque premere Salva se vuoi tenerlo.
     */
    fun shareScan() {
        val pending = _state.value.pending ?: return
        viewModelScope.launch {
            _state.update { it.copy(sharing = true) }
            val uri = try {
                repo.pdfForSharing(
                    pageUris = pending.pageUris,
                    scanMode = pending.scanMode,
                    fitMode = pending.fitMode,
                    fileName = pending.fileName,
                )
            } finally {
                _state.update { it.copy(sharing = false) }
                val deferred = deferredScanDeletes.toList()
                deferredScanDeletes.clear()
                if (deferred.isNotEmpty()) {
                    viewModelScope.launch(Dispatchers.IO) { scanCache.delete(deferred) }
                }
            }
            _state.update {
                when {
                    // Scansione scartata mentre si preparava il PDF: aprire il
                    // pannello di condivisione dalla libreria sarebbe una sorpresa.
                    it.pending == null -> it
                    else -> it.copy(
                        pendingShareUri = uri?.toString(),
                        toast = if (uri == null) str(R.string.msg_pdf_failed) else null,
                    )
                }
            }
        }
    }

    /** Azzera la Uri di condivisione dopo che l'Activity ha lanciato l'intent. */
    fun consumeShare() = _state.update { it.copy(pendingShareUri = null) }

    /** Svuota la cartella dei PDF decifrati per la condivisione. Da chiamare a ogni rientro nell'app. */
    fun clearShareCache() = repo.clearShareCache()

    // ------------------------------------------------------ Impostazioni

    /** Apre le impostazioni. */
    fun openSettings() = _state.update { it.copy(showSettings = true) }
    /** Chiude le impostazioni. */
    fun closeSettings() = _state.update { it.copy(showSettings = false) }

    /** Cambia lingua e la salva subito. */
    fun setLanguage(language: AppLanguage) {
        val next = _state.value.settings.copy(language = language)
        settingsStore.save(next)
        _state.update { it.copy(settings = next) }
    }

    /** Cambia tema e lo salva subito: deve sopravvivere alla chiusura dell'app. */
    fun setThemeMode(mode: ThemeMode) {
        val next = _state.value.settings.copy(themeMode = mode)
        settingsStore.save(next)
        _state.update { it.copy(settings = next) }
    }

    /** Cambia il colore d'accento. Come il tema, va salvato subito. */
    fun setAccent(accent: AccentColor) {
        val next = _state.value.settings.copy(accent = accent)
        settingsStore.save(next)
        _state.update { it.copy(settings = next) }
    }

    /** Cambia l'aspetto delle carte dei documenti. */
    fun setCardStyle(style: CardStyle) {
        val next = _state.value.settings.copy(cardStyle = style)
        settingsStore.save(next)
        _state.update { it.copy(settings = next) }
    }

    /** [label] arriva già leggibile dall'Activity, che sa interrogare SAF. */
    fun setDefaultFolder(uri: Uri, label: String) {
        val next = _state.value.settings.copy(
            defaultFolderUri = uri.toString(),
            defaultFolderLabel = label,
        )
        settingsStore.save(next)
        _state.update { it.copy(settings = next, toast = str(R.string.msg_default_folder, label)) }
    }

    /**
     * Dimentica la cartella predefinita.
     *
     * Il permesso SAF concesso a suo tempo resta valido a livello di sistema,
     * ma l'app smette di usarlo e torna a chiedere la destinazione ogni volta.
     */
    fun clearDefaultFolder() {
        val next = _state.value.settings.copy(defaultFolderUri = null, defaultFolderLabel = null)
        settingsStore.save(next)
        _state.update { it.copy(settings = next) }
    }

    /** Null se non c'è una cartella fissa: il chiamante apre il selettore. */
    fun defaultFolderUri(): String? = _state.value.settings.defaultFolderUri

    // ------------------------------------------------------------------ Varie

    /** Mostra un messaggio in fondo allo schermo. */
    private fun toast(msg: String) = _state.update { it.copy(toast = msg) }
    /** Nasconde il messaggio. */
    fun consumeToast() = _state.update { it.copy(toast = null) }

    /** Nome proposto da un titolo suggerito dall'OCR: ripulito e accorciato a 60 caratteri. */
    private fun sanitizeFileName(raw: String): String =
        ArchiveRules.cleanTitle(raw, maxLength = SUGGESTED_TITLE_LENGTH).ifBlank { str(R.string.scan_default_name) }

    /** Rilascia il riconoscitore OCR quando il ViewModel viene distrutto. */
    override fun onCleared() {
        // L'app si chiude con una scansione ancora in revisione: le sue pagine
        // in chiaro non servono più a nessuno. Sono pochi file, e qui non c'è
        // più uno scope in cui lanciare la cancellazione.
        val pages = _state.value.pending?.pageUris.orEmpty()
            .mapNotNull { uri -> uri.takeIf { it.scheme == "file" }?.path?.let(::File) }
        scanCache.delete(pages + deferredScanDeletes)
        ocr.close()
        super.onCleared()
    }
}
