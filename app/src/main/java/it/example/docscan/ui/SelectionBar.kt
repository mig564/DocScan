package it.example.docscan.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.BottomBar
import it.example.docscan.ui.theme.BottomBarHeight
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody

class SelectionActions(
    val onClear: () -> Unit,
    val onMove: () -> Unit,
    val onShare: () -> Unit,
    val onDelete: () -> Unit,
)

/** Barra in fondo con i comandi per i documenti selezionati. */
@Composable
fun SelectionBar(count: Int, actions: SelectionActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
        SelectionCommands(count, actions, Modifier.background(BottomBar))
    }
}

/** Il contenuto della barra, senza lo sfondo. */
@Composable
fun SelectionCommands(count: Int, actions: SelectionActions, modifier: Modifier = Modifier) {
    // Mentre la barra esce la selezione è già vuota, e si leggerebbe "0 selezionati".
    val shown = rememberLast(count, count > 0)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(BottomBarHeight)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.Default.Close, stringResource(R.string.clear_selection), actions.onClear)
        Spacer(Modifier.width(6.dp))
        Text(
            text = pluralStringResource(R.plurals.selected_count, shown, shown),
            fontSize = TextBody,
            fontWeight = FontWeight.Medium,
            color = OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        BarIcon(Icons.AutoMirrored.Filled.DriveFileMove, stringResource(R.string.move_to_folder), actions.onMove, tint = Accent)
        BarIcon(Icons.Default.Share, stringResource(R.string.share), actions.onShare, tint = Accent)
        BarIcon(Icons.Default.Delete, stringResource(R.string.delete), actions.onDelete, tint = DangerText)
    }
}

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
