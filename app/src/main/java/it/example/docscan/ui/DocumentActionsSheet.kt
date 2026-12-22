package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Menu che compare tenendo premuto su un documento. È un pannello dal basso
 * perché sul telefono il pollice sta in basso.
 */
@Composable
fun DocumentActionsSheet(
    record: DocumentRecord,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(
        onDismiss = onDismiss,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 26.dp),
    ) {

            Text(
                text = record.title,
                fontSize = TextSubtitle,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.document_pdf, record.pageLabel()),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(bottom = 14.dp),
            )

            ActionRow(Icons.Default.CheckCircle, stringResource(R.string.select), Accent, onSelect)
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.Default.Edit, stringResource(R.string.rename), Accent, onRename)
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.AutoMirrored.Filled.DriveFileMove, stringResource(R.string.move_to_folder), Accent, onMove)
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.Default.Share, stringResource(R.string.share), Accent, onShare)
            Spacer(Modifier.height(6.dp))
            ActionRow(Icons.Default.Delete, stringResource(R.string.delete), DangerText, onDelete)
    }
}

/** Riga del menu: icona, testo e azione. */
@Composable
private fun ActionRow(icon: ImageVector, label: String, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(CornerMedium)
            .background(SurfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint)
        Text(label, fontSize = TextBody, fontWeight = FontWeight.Medium, color = tint)
    }
}
