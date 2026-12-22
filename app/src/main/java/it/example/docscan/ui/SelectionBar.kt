package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.BottomBar
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody

/** Cosa si può fare con i documenti selezionati. */
class SelectionActions(
    val onClear: () -> Unit,
    val onMove: () -> Unit,
    val onShare: () -> Unit,
    val onDelete: () -> Unit,
)

/** Barra in fondo con il numero di documenti selezionati e le azioni su tutti. */
@Composable
fun SelectionBar(count: Int, actions: SelectionActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .background(BottomBar)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarButton(Icons.Default.Close, stringResource(R.string.clear_selection), OnSurfaceStrong, actions.onClear)
            Spacer(Modifier.width(6.dp))
            Text(
                text = pluralStringResource(R.plurals.selected_count, count, count),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            BarButton(Icons.AutoMirrored.Filled.DriveFileMove, stringResource(R.string.move_to_folder), Accent, actions.onMove)
            BarButton(Icons.Default.Share, stringResource(R.string.share), Accent, actions.onShare)
            BarButton(Icons.Default.Delete, stringResource(R.string.delete), DangerText, actions.onDelete)
        }
    }
}

/** Pulsante tondo della barra, solo icona. */
@Composable
private fun BarButton(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(48.dp).clip(CornerRound).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(23.dp), tint)
    }
}

/**
 * Segno di spunta di un documento durante la selezione: pieno se è selezionato,
 * un cerchio vuoto se non lo è.
 */
@Composable
fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.size(26.dp).clip(CornerRound).background(Surface), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (selected) Accent else OnSurfaceVariant,
        )
    }
}
