package it.example.docscan.ui

import it.example.docscan.data.DocumentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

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
    fun updateScan(transform: ScanUi.() -> ScanUi) = state.update { it.copy(scan = it.scan.transform()) }

    fun updateLibrary(transform: LibraryUi.() -> LibraryUi) =
        state.update { it.copy(library = it.library.transform()) }

    fun updateDialogs(transform: Dialogs.() -> Dialogs) =
        state.update { it.copy(dialogs = it.dialogs.transform()) }

    /** Mostra un messaggio in fondo allo schermo. */
    fun toast(message: String) = state.update { it.copy(toast = message) }
}
