package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerContainer
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Richiesta di eliminazione in attesa di conferma.
 *
 * Tutte e tre cancellano qualcosa che non torna indietro: l'archivio è cifrato
 * con una chiave che non esce dal telefono, quindi non c'è un cestino né un
 * backup da cui recuperare. Un tocco sbagliato su "Elimina" non deve bastare.
 */
sealed interface DeleteRequest {
    data class Document(val record: DocumentRecord) : DeleteRequest
    data class Folder(val folder: DocFolder, val documentCount: Int) : DeleteRequest
    data object Unreadable : DeleteRequest
}

/**
 * Dialogo di conferma per un'azione distruttiva.
 *
 * Il pulsante di conferma usa il rosso dell'eliminazione, l'unico rosso
 * dell'interfaccia, e sta a destra come la conferma negli altri dialoghi. Toccare
 * fuori o premere indietro annulla: nel dubbio non si cancella nulla.
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedDialog(onDismiss = onDismiss) { dialog ->
        Text(title, fontSize = TextSubtitle, fontWeight = FontWeight.Medium, color = OnSurface)
        Spacer(Modifier.height(10.dp))
        Text(message, fontSize = TextBody, lineHeight = 21.sp, color = OnSurfaceVariant)
        Spacer(Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CornerMedium)
                    .border(1.dp, Outline, CornerMedium)
                    .clickable { dialog.dismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.cancel), fontSize = TextBody, color = OnSurfaceStrong)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CornerMedium)
                    .background(DangerContainer)
                    .clickable { dialog.confirm(onConfirm) },
                contentAlignment = Alignment.Center,
            ) {
                Text(confirmLabel, fontSize = TextBody, fontWeight = FontWeight.Medium, color = DangerText)
            }
        }
    }
}

/** Il dialogo giusto per ciascuna [DeleteRequest], con i testi già risolti. */
@Composable
fun DeleteConfirmDialog(
    request: DeleteRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, message, confirm) = when (request) {
        is DeleteRequest.Document -> Triple(
            stringResource(R.string.confirm_delete_document_title),
            stringResource(R.string.confirm_delete_document_body, request.record.title),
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
        DeleteRequest.Unreadable -> Triple(
            stringResource(R.string.confirm_purge_title),
            stringResource(R.string.confirm_purge_body),
            stringResource(R.string.confirm_purge_action),
        )
    }
    ConfirmDialog(title, message, confirm, onConfirm, onDismiss)
}
