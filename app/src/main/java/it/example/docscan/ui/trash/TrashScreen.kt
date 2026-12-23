package it.example.docscan.ui.trash

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RestoreFromTrash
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
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.BarIcon
import it.example.docscan.ui.DocumentThumb
import it.example.docscan.ui.EmptyMessage
import it.example.docscan.ui.rowMotion
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerContainer
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * I documenti eliminati negli ultimi [ArchiveRules.TRASH_DAYS] giorni. Si
 * ripristinano o si cancellano, ma non si aprono.
 */
@Composable
fun TrashScreen(
    documents: List<DocumentRecord>,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    onBack: () -> Unit,
    onRestore: (DocumentRecord) -> Unit,
    onDeleteForever: (List<DocumentRecord>) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Surface)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BackButton(onClick = onBack)
            Text(
                text = stringResource(R.string.trash),
                fontSize = TextSubtitle,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                modifier = Modifier.weight(1f),
            )
            if (documents.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(CornerMedium)
                        .background(DangerContainer)
                        .clickable { onDeleteForever(documents) }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.empty_trash),
                        fontSize = TextLabel,
                        fontWeight = FontWeight.Medium,
                        color = DangerText,
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))

        if (documents.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyMessage(
                    title = stringResource(R.string.trash_empty),
                    hint = stringResource(R.string.trash_empty_hint, ArchiveRules.TRASH_DAYS),
                )
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                item {
                    Text(
                        text = stringResource(R.string.trash_hint, ArchiveRules.TRASH_DAYS),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                items(documents, key = { it.id }) { doc ->
                    TrashRow(
                        doc = doc,
                        loadThumb = loadThumb,
                        onRestore = { onRestore(doc) },
                        onDelete = { onDeleteForever(listOf(doc)) },
                        modifier = Modifier.rowMotion(this),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrashRow(
    doc: DocumentRecord,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = ArchiveRules.trashDaysLeft(doc.deletedAtEpochMs ?: 0L, System.currentTimeMillis())
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocumentThumb(doc, loadThumb)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = doc.title,
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.trash_days_left, days, days),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
            )
        }
        BarIcon(Icons.Default.RestoreFromTrash, stringResource(R.string.restore), onRestore, tint = Accent)
        BarIcon(Icons.Default.DeleteForever, stringResource(R.string.delete_forever), onDelete, tint = DangerText)
    }
}
