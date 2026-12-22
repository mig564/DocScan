package it.example.docscan.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.Folder
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Comandi di una cartella. Quelli null non si mostrano: la prima non va più a
 * sinistra, l'ultima non va più a destra e "Da ordinare" non si elimina.
 */
@Composable
fun FolderActionsSheet(
    folder: Folder,
    onRename: () -> Unit,
    onMoveLeft: (() -> Unit)?,
    onMoveRight: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    BottomSheet(onDismiss = onDismiss) {
        Text(
            text = folderName(folder),
            fontSize = TextSubtitle,
            fontWeight = FontWeight.Medium,
            color = OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        ActionRow(Icons.Default.Edit, stringResource(R.string.rename_folder_action), Accent, onRename)
        if (onMoveLeft != null) {
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.move_left), Accent, onMoveLeft)
        }
        if (onMoveRight != null) {
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.move_right), Accent, onMoveRight)
        }
        if (onDelete != null) {
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.Default.Delete, stringResource(R.string.delete), DangerText, onDelete)
        }
    }
}
