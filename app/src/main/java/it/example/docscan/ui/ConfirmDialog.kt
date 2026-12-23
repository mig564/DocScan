package it.example.docscan.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.example.docscan.R
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.FolderStore
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Chiede conferma. Un tocco fuori o il tasto indietro annullano.
 *
 * @param danger vero se si perde qualcosa: il pulsante diventa rosso
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = true,
) {
    AnimatedDialog(onDismiss = onDismiss) { dialog ->
        Text(title, fontSize = TextSubtitle, fontWeight = FontWeight.Medium, color = OnSurface)
        Spacer(Modifier.height(10.dp))
        Text(message, fontSize = TextBody, lineHeight = 21.sp, color = OnSurfaceVariant)
        Spacer(Modifier.height(20.dp))

        DialogButtons(confirmLabel, onCancel = dialog::dismiss, onConfirm = { dialog.confirm(onConfirm) }, danger = danger)
    }
}

/** Dice in quale cartella torna il documento: la sua, o "Da ordinare" se non c'è più. */
@Composable
fun RestoreConfirmDialog(
    record: DocumentRecord,
    folders: List<Folder>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val folder = folders.firstOrNull { it.id == record.folderId }
        ?: folders.firstOrNull { it.id == FolderStore.UNSORTED_ID }
    ConfirmDialog(
        title = stringResource(R.string.confirm_restore_title),
        message = stringResource(R.string.confirm_restore_body, record.title, folder?.let { folderName(it) }.orEmpty()),
        confirmLabel = stringResource(R.string.restore),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        danger = false,
    )
}

@Composable
fun DeleteConfirmDialog(
    request: DeleteRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, message, confirm) = when (request) {
        is DeleteRequest.Documents -> Triple(
            pluralStringResource(R.plurals.confirm_trash_title, request.records.size, request.records.size),
            pluralStringResource(
                R.plurals.confirm_trash_body,
                request.records.size,
                request.records.first().title,
                ArchiveRules.TRASH_DAYS,
            ),
            stringResource(R.string.delete),
        )
        is DeleteRequest.Forever -> Triple(
            pluralStringResource(R.plurals.confirm_forever_title, request.records.size, request.records.size),
            pluralStringResource(R.plurals.confirm_forever_body, request.records.size, request.records.first().title),
            stringResource(R.string.delete),
        )
        is DeleteRequest.Folder -> Triple(
            stringResource(R.string.confirm_delete_folder_title),
            if (request.documentCount == 0) {
                stringResource(R.string.confirm_delete_folder_body_empty, folderName(request.folder))
            } else {
                pluralStringResource(
                    R.plurals.confirm_delete_folder_body,
                    request.documentCount,
                    folderName(request.folder),
                    request.documentCount,
                )
            },
            stringResource(R.string.delete),
        )
        is DeleteRequest.Unreadable -> Triple(
            stringResource(R.string.confirm_purge_title),
            stringResource(R.string.confirm_purge_body),
            stringResource(R.string.confirm_purge_action),
        )
    }
    ConfirmDialog(title, message, confirm, onConfirm, onDismiss)
}
