package it.example.docscan.ui

import androidx.annotation.StringRes
import it.example.docscan.R
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.logProblem
import it.example.docscan.data.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Ciò che i controller condividono: stato, coroutine, archivio e testi. */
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

    fun toast(message: String) = state.update { it.copy(toast = message) }

    /**
     * Avvia [block] nello scope del ViewModel. Se fallisce mostra [failure] e l'app
     * resta aperta.
     */
    fun launchSafely(@StringRes failure: Int = R.string.msg_change_failed, block: suspend () -> Unit): Job =
        scope.launch {
            runCatchingCancellable { block() }.onFailure {
                logProblem("action failed", it)
                toast(strings.get(failure))
            }
        }
}
