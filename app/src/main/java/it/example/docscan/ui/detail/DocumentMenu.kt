package it.example.docscan.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import it.example.docscan.R
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel

/**
 * Il menu ⋮ del documento aperto: tutti i comandi, nell'ordine in cui si
 * usano. "Leggi testo" diventa "Testo" quando il documento è già stato
 * letto, anche se non c'era nulla da leggere.
 *
 * @param textAvailable vero se il testo del documento è già stato letto
 */
@Composable
fun DocumentMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    textAvailable: Boolean,
    onOpenWith: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditPages: () -> Unit,
    onText: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = CornerMedium,
        containerColor = Surface,
    ) {
        /** Azione di una voce: prima chiude il menu, poi esegue [action]. */
        fun pick(action: () -> Unit): () -> Unit = {
            onDismiss()
            action()
        }
        Item(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open_with), onClick = pick(onOpenWith))
        Item(Icons.Default.Share, stringResource(R.string.share), onClick = pick(onShare))
        Item(Icons.Default.Edit, stringResource(R.string.rename), onClick = pick(onRename))
        Item(Icons.AutoMirrored.Filled.DriveFileMove, stringResource(R.string.move_to_folder), onClick = pick(onMove))
        Item(Icons.Default.GridView, stringResource(R.string.edit_pages), onClick = pick(onEditPages))
        HorizontalDivider(color = OutlineSoft)
        Item(
            Icons.Default.TextFields,
            stringResource(if (textAvailable) R.string.menu_text else R.string.menu_read_text),
            hint = if (textAvailable) null else stringResource(R.string.menu_read_text_hint),
            onClick = pick(onText),
        )
        Item(Icons.Default.Info, stringResource(R.string.info), onClick = pick(onInfo))
        HorizontalDivider(color = OutlineSoft)
        Item(Icons.Default.Delete, stringResource(R.string.delete), color = DangerText, onClick = pick(onDelete))
    }
}

/** Una voce del menu, con icona, testo e una riga di spiegazione facoltativa. */
@Composable
private fun Item(
    icon: ImageVector,
    label: String,
    hint: String? = null,
    color: Color = OnSurface,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Column {
                Text(label, fontSize = TextBody, color = color)
                if (hint != null) Text(hint, fontSize = TextLabel, color = OnSurfaceVariant)
            }
        },
        leadingIcon = { Icon(icon, null, tint = if (color == OnSurface) OnSurfaceMid else color) },
        onClick = onClick,
    )
}
