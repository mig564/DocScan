package it.example.docscan.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import it.example.docscan.R
import it.example.docscan.ui.scan.ScanModeSheet
import it.example.docscan.ui.settings.SettingsScreen

/** Finestre, menu e impostazioni aperti sopra la schermata, uno per ogni voce di [Dialogs]. */
@Composable
fun AppDialogs(state: UiState, vm: DocScanViewModel, system: SystemActions, appVersion: String) {
    val dialogs = state.dialogs

    dialogs.renamingFolder?.let { folder ->
        NameDialog(
            title = stringResource(R.string.rename_folder_action),
            initial = folderName(folder),
            validate = { vm.library.folderNameError(it, exceptId = folder.id) },
            onConfirm = { vm.library.renameFolder(folder, it) },
            onDismiss = vm.library::cancelFolderRename,
        )
    }

    if (dialogs.creatingFolder) {
        NameDialog(
            title = stringResource(R.string.new_folder),
            initial = "",
            confirmLabel = stringResource(R.string.add),
            validate = { vm.library.folderNameError(it) },
            onConfirm = vm.library::createFolder,
            onDismiss = vm.library::cancelFolderCreate,
        )
    }

    if (dialogs.moving.isNotEmpty()) {
        val docs = dialogs.moving
        FolderPickerSheet(
            title = stringResource(R.string.move_to),
            subtitle = docs.singleOrNull()?.title
                ?: pluralStringResource(R.plurals.document_count, docs.size, docs.size),
            folders = state.library.folders,
            currentFolderId = docs.map { it.folderId }.distinct().singleOrNull(),
            onPick = { vm.documents.moveDocuments(docs, it) },
            onDismiss = vm.documents::cancelMove,
        )
    }

    if (state.scan.showModes) {
        ScanModeSheet(
            selected = state.scan.mode,
            onSelect = vm.scan::setScanMode,
            onStart = { vm.scan.closeScanModes(); system.startScan() },
            onDismiss = vm.scan::closeScanModes,
            buttonLabel = vm.scan.scanButtonLabel(),
            stepLabel = vm.scan.scanStepLabel(),
        )
    }

    dialogs.folderActions?.let { folder ->
        // L'ordine si vede solo nella schermata iniziale.
        val folders = state.library.folders
        val index = folders.indexOfFirst { it.id == folder.id }
        val inStrip = state.screen == Screen.LIBRARY && index >= 0
        FolderActionsSheet(
            folder = folder,
            onRename = { vm.library.startFolderRename(folder) },
            onMoveLeft = { vm.library.moveFolder(folder, -1) }.takeIf { inStrip && index > 0 },
            onMoveRight = { vm.library.moveFolder(folder, 1) }
                .takeIf { inStrip && index < folders.lastIndex },
            onDelete = { vm.library.askDeleteFolder(folder) }
                .takeIf { vm.library.canDeleteFolder(folder) },
            onDismiss = vm.library::hideFolderActions,
        )
    }

    dialogs.actionsFor?.let { doc ->
        DocumentActionsSheet(
            record = doc,
            onSelect = { vm.library.startSelection(doc) },
            onRename = { vm.documents.startRename(doc) },
            onMove = { vm.documents.startMove(listOf(doc)) },
            onShare = { vm.documents.shareDocuments(listOf(doc)) },
            onDelete = { vm.documents.askDelete(listOf(doc)) },
            onDismiss = vm.documents::hideActions,
        )
    }

    dialogs.renaming?.let { doc ->
        RenameDialog(
            record = doc,
            onConfirm = { vm.documents.renameDocument(doc, it) },
            onDismiss = vm.documents::cancelRename,
        )
    }

    dialogs.confirmingDelete?.let { request ->
        DeleteConfirmDialog(
            request = request,
            onConfirm = vm::confirmDelete,
            onDismiss = vm::cancelDelete,
        )
    }

    dialogs.confirmingRestore?.let { doc ->
        RestoreConfirmDialog(
            record = doc,
            folders = state.library.folders,
            onConfirm = { vm.documents.restoreDocument(doc) },
            onDismiss = vm.documents::cancelRestore,
        )
    }

    if (dialogs.showSettings) {
        SettingsScreen(
            settings = state.settings,
            onThemeChange = vm.settings::setThemeMode,
            onPageScrollChange = vm.settings::setPageScroll,
            onLanguageChange = vm.settings::setLanguage,
            onPickFolder = system::pickExportFolder,
            onClearFolder = vm.settings::clearDefaultFolder,
            onAppLockChange = { on ->
                if (on) system.confirmIdentity { vm.settings.setAppLock(true) } else vm.settings.setAppLock(false)
            },
            onHideScreensChange = vm.settings::setHideScreens,
            appVersion = appVersion,
            onBack = vm.settings::closeSettings,
        )
    }

    if (state.scan.importing) ImportOverlay(onCancel = vm.scan::cancelImport)
}
