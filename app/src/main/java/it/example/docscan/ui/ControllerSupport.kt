package it.example.docscan.ui

import androidx.annotation.StringRes
import it.example.docscan.R
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Ciò che i controller del ViewModel condividono: lo stato, lo scope delle
 * coroutine (quello del ViewModel), l'archivio e i testi localizzati.
 */
class ControllerContext(
    val state: MutableStateFlow<UiState>,
    val scope: CoroutineScope,
    val repo: DocumentRepository,
    val strings: AppStrings,
) {
    /**
     * Modifica solo la parte di stato della scansione: [transform] riceve quella
     * attuale e restituisce la nuova.
     */
    fun updateScan(transform: ScanUi.() -> ScanUi) = state.update { it.copy(scan = it.scan.transform()) }

    /** Come [updateScan], per la libreria. */
    fun updateLibrary(transform: LibraryUi.() -> LibraryUi) =
        state.update { it.copy(library = it.library.transform()) }

    /** Come [updateScan], per i dialoghi aperti. */
    fun updateDialogs(transform: Dialogs.() -> Dialogs) =
        state.update { it.copy(dialogs = it.dialogs.transform()) }

    /** Mostra un messaggio in fondo allo schermo. */
    fun toast(message: String) = state.update { it.copy(toast = message) }

    /**
     * Avvia [block] nello scope del ViewModel. Se fallisce mostra [failure] e
     * l'app resta aperta: un disco pieno o un file che non si decifra non
     * devono far perdere il resto della sessione.
     *
     * @param failure il messaggio da mostrare in caso di errore
     * @return il lavoro avviato, per aspettarlo o annullarlo
     */
    fun launchSafely(@StringRes failure: Int = R.string.msg_change_failed, block: suspend () -> Unit): Job =
        scope.launch {
            runCatchingCancellable { block() }.onFailure { toast(strings.get(failure)) }
        }
}
