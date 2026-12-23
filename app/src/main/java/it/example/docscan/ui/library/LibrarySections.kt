package it.example.docscan.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.example.docscan.R
import it.example.docscan.data.Folder
import it.example.docscan.ui.DocumentGroup
import it.example.docscan.ui.EmptyMessage
import it.example.docscan.ui.GroupKind
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.WarnContainer
import it.example.docscan.ui.theme.WarnText

@Composable
internal fun GroupLabel(group: DocumentGroup, modifier: Modifier = Modifier) {
    Text(
        text = when (group.kind) {
            GroupKind.TODAY -> stringResource(R.string.group_today)
            GroupKind.THIS_WEEK -> stringResource(R.string.group_this_week)
            GroupKind.RESULTS -> stringResource(R.string.group_results)
            GroupKind.MONTH -> formatDate(group.monthStartMs, "MMMMyyyy").replaceFirstChar { it.titlecase() }
        },
        fontSize = TextLabel,
        fontWeight = FontWeight.Medium,
        color = OnSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

/**
 * Avviso sui file dell'archivio che non si riescono a leggere. Senza avviso,
 * quei documenti sparirebbero in silenzio.
 */
@Composable
internal fun UnreadableBanner(count: Int, onPurge: () -> Unit) {
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(CornerMedium)
            .background(WarnContainer)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, null, Modifier.size(19.dp), WarnText)
            Spacer(Modifier.width(9.dp))
            Text(
                text = pluralStringResource(R.plurals.unreadable_count, count, count),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = WarnText,
            )
        }
        Text(
            text = stringResource(R.string.unreadable_body),
            fontSize = TextLabel,
            lineHeight = 17.sp,
            color = WarnText,
            modifier = Modifier.padding(top = 6.dp),
        )
        Box(
            modifier = Modifier
                .padding(top = 10.dp)
                .height(34.dp)
                .clip(CornerMedium)
                .border(1.dp, WarnText, CornerMedium)
                .clickable(onClick = onPurge)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.unreadable_action), fontSize = TextLabel, color = WarnText)
        }
    }
}

@Composable
internal fun EmptyState(searching: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Folder, null, Modifier.size(40.dp), Outline)
        EmptyMessage(
            title = stringResource(if (searching) R.string.empty_no_results else R.string.empty_category),
            hint = stringResource(if (searching) R.string.empty_no_results_hint else R.string.empty_category_hint),
        )
    }
}

@Composable
internal fun TrashRow(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CornerMedium)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Delete, null, Modifier.size(22.dp), OnSurfaceVariant)
        Text(stringResource(R.string.trash), fontSize = TextBody, color = OnSurfaceStrong)
        Text(count.toString(), fontSize = TextLabel, color = OnSurfaceFaint)
    }
}
