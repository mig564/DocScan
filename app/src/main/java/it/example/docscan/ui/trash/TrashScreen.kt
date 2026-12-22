package it.example.docscan.ui.trash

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RestoreFromTrash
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
import it.example.docscan.data.ArchiveRules
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.PaperThumb
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.DangerContainer
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineFaint
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Il cestino: i documenti eliminati negli ultimi [ArchiveRules.TRASH_DAYS]
 * giorni, con il tempo che resta. Da qui si ripristinano o si cancellano per
 * sempre, ma non si aprono.
 */
@Composable
fun TrashScreen(
    documents: List<DocumentRecord>,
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
                Text(
                    stringResource(R.string.trash_empty),
                    fontSize = TextBody,
                    fontWeight = FontWeight.Medium,
                    color = OnSurfaceStrong,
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
                    TrashRow(doc, onRestore = { onRestore(doc) }, onDelete = { onDeleteForever(listOf(doc)) })
                }
            }
        }
    }
}

/** Una riga: miniatura, titolo, giorni che restano e i due pulsanti. */
@Composable
private fun TrashRow(doc: DocumentRecord, onRestore: () -> Unit, onDelete: () -> Unit) {
    val days = ArchiveRules.trashDaysLeft(doc.deletedAtEpochMs ?: 0L, System.currentTimeMillis())
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaperThumb(doc.kind, Modifier.size(width = 40.dp, height = 52.dp))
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
        RowButton(Icons.Default.RestoreFromTrash, stringResource(R.string.restore), Accent, onRestore)
        RowButton(Icons.Default.DeleteForever, stringResource(R.string.delete_forever), DangerText, onDelete)
    }
    Box(Modifier.padding(start = 70.dp).fillMaxWidth().height(1.dp).background(OutlineFaint))
}

/** Pulsante tondo di una riga, solo icona. */
@Composable
private fun RowButton(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(46.dp).clip(CornerRound).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(22.dp), tint)
    }
}
