package it.example.docscan.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import it.example.docscan.ui.detail.Toast as BottomMessage
import it.example.docscan.ui.theme.BottomBarHeight
import it.example.docscan.ui.theme.DocScanTheme
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** Tutta l'interfaccia: tema, schermata corrente, finestre e richieste verso il sistema. */
@Composable
fun DocScanApp(state: UiState, vm: DocScanViewModel, system: SystemActions, appVersion: String) {
    WithLanguage(state.settings.language) {
        DocScanTheme(themeMode = state.settings.themeMode) {
            SystemRequests(state, vm, system)

            BackHandler(enabled = state.canGoBack && !state.locked) { vm.goBack() }

            // Sta fuori dal blocco: dopo lo sblocco gli elenchi sono dove erano.
            val savedLists = rememberSaveableStateHolder()

            // La Surface riempie tutta la finestra, così il colore del tema
            // arriva dietro la barra di stato. Ad app bloccata non si
            // compone nulla dell'archivio.
            if (state.locked) {
                LockScreen(onUnlock = system::unlock)
            } else Surface(modifier = Modifier.fillMaxSize()) {
                val folder = state.library.openFolder
                ScreenTransition(
                    screen = state.screen,
                    list = if (folder != null) Screen.FOLDER else Screen.LIBRARY,
                    saved = savedLists,
                    // Con la sessione nella chiave, una posizione salvata prima che
                    // Android chiudesse l'app non vale più: si riparte dall'inizio.
                    listKey = vm.session + if (state.screen == Screen.LIBRARY) "library" else "folder-${folder?.id}",
                ) { screen, active ->
                    ScreenContent(screen, rememberLast(state, active), vm, system)
                }

                // Dettaglio e modifica pagine mostrano il messaggio da sé,
                // sopra le loro barre. Altrove sta sopra il pulsante in fondo.
                val ownsToast = state.screen == Screen.DETAIL || state.screen == Screen.PAGE_EDIT
                state.toast?.takeIf { !ownsToast }?.let {
                    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.BottomCenter) {
                        BottomMessage(it, Modifier.padding(bottom = BottomBarHeight))
                    }
                }
            }

            // Ad app bloccata non si compongono nemmeno finestre, menu e
            // impostazioni, che si disegnerebbero sopra la schermata di sblocco.
            if (!state.locked) AppDialogs(state, vm, system, appVersion)
        }
    }
}

/** Esegue ciò che i controller chiedono scrivendolo nello stato, e toglie la richiesta. */
@Composable
private fun SystemRequests(state: UiState, vm: DocScanViewModel, system: SystemActions) {
    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(4.seconds)
            vm.consumeToast()
        }
    }

    // L'Activity consuma la Uri e lancia l'intent, così il ViewModel
    // non deve conoscere il Context dell'Activity.
    LaunchedEffect(state.pendingShareUris) {
        if (state.pendingShareUris.isNotEmpty()) {
            system.sharePdfs(state.pendingShareUris.map { it.toUri() })
            vm.consumeShare()
        }
    }

    // Con l'app bloccata i file ricevuti aspettano lo sblocco.
    LaunchedEffect(state.pendingImport, state.locked) {
        if (state.pendingImport.isNotEmpty() && !state.locked) vm.scan.startImport()
    }

    LaunchedEffect(state.pendingQuickScan, state.locked) {
        if (state.pendingQuickScan && !state.locked && vm.scan.prepareQuickScan()) system.startScan()
    }

    LaunchedEffect(state.pageEdit?.scanRequest) {
        vm.pages.consumeScanRequest()?.let(system::startPageScan)
    }

    LaunchedEffect(state.pendingOpenUri) {
        state.pendingOpenUri?.let {
            system.openPdf(it.toUri())
            vm.consumeOpen()
        }
    }

    // Le copie in chiaro le cancella DocScanViewModel.clearShareCache.
    LaunchedEffect(state.screen, state.library.openDoc?.id, state.locked) {
        vm.clearShareCache()
    }

    // Come per la condivisione: ScanExportController prepara il
    // nome definitivo e l'Activity apre il selettore.
    LaunchedEffect(state.scan.pendingExportName) {
        state.scan.pendingExportName?.let {
            system.pickExportFile(it)
            vm.export.consumeExportName()
        }
    }

    LaunchedEffect(state.settings.hideScreens) { system.setHideScreens(state.settings.hideScreens) }
}
