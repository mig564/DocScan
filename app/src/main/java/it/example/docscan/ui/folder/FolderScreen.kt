package it.example.docscan.ui.folder
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.ui.BarIcon
import it.example.docscan.ui.DocumentRow
import it.example.docscan.ui.EmptyMessage
import it.example.docscan.ui.FolderBar
import it.example.docscan.ui.FolderContainer
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.SelectionBar
import it.example.docscan.ui.SortField
import it.example.docscan.ui.folderName
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.pageLabel
import it.example.docscan.ui.rowMotion
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnFolder
import it.example.docscan.ui.theme.OnSurfaceSoft
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.folderColor

@Composable
fun FolderScreen(
    folder: DocFolder,
    documents: List<DocumentRecord>,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    sortField: SortField,
    sortAscending: Boolean,
    onBack: () -> Unit,
    onFolderActions: () -> Unit,
    onSortFieldChange: (SortField) -> Unit,
    onToggleDirection: () -> Unit,
    onOpenDocument: (DocumentRecord) -> Unit,
    onDocumentActions: (DocumentRecord) -> Unit,
    selected: Set<String>,
    onToggleSelected: (DocumentRecord) -> Unit,
    selectionActions: SelectionActions,
) {
    val selecting = selected.isNotEmpty()
    FolderContainer(folder.id) {
        Column(Modifier.fillMaxSize().background(Surface)) {
            FolderBar(folderName(folder), folderColor(folder.id), onBack) {
                BarIcon(Icons.Default.MoreVert, stringResource(R.string.actions), onFolderActions, tint = OnFolder)
            }
            SortBar(sortField, sortAscending, onSortFieldChange, onToggleDirection)

            if (documents.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyMessage(
                        title = stringResource(R.string.folder_screen_empty),
                        hint = stringResource(R.string.folder_screen_empty_hint),
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(documents.size, key = { documents[it].id }) { i ->
                        val doc = documents[i]
                        DocumentRow(
                            modifier = Modifier.rowMotion(this),
                            doc = doc,
                            detail = stringResource(
                                R.string.document_detail,
                                doc.pageLabel(),
                                formatDate(doc.createdAtEpochMs, "ddMMyyjjmm"),
                            ),
                            showFolder = false,
                            selected = if (selecting) doc.id in selected else null,
                            loadThumb = loadThumb,
                            onClick = { if (selecting) onToggleSelected(doc) else onOpenDocument(doc) },
                            onActions = { if (selecting) onToggleSelected(doc) else onDocumentActions(doc) },
                        )
                    }
                }
                AnimatedVisibility(
                    visible = selecting,
                    enter = expandVertically(tween(180)),
                    exit = shrinkVertically(tween(140)),
                ) {
                    SelectionBar(selected.size, selectionActions)
                }
            }
        }
    }
}

@Composable
private fun SortBar(
    field: SortField,
    ascending: Boolean,
    onFieldChange: (SortField) -> Unit,
    onToggleDirection: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SortPill(stringResource(R.string.sort_name), field == SortField.NAME) { onFieldChange(SortField.NAME) }
        SortPill(stringResource(R.string.sort_modified), field == SortField.MODIFIED) { onFieldChange(SortField.MODIFIED) }

        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CornerMedium)
                .background(SurfaceContainer)
                .clickable(onClick = onToggleDirection),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (ascending) Icons.Default.KeyboardArrowUp
                else Icons.Default.KeyboardArrowDown,
                contentDescription = if (ascending) stringResource(R.string.sort_ascending)
                else stringResource(R.string.sort_descending),
                modifier = Modifier.size(20.dp),
                tint = OnSurfaceStrong,
            )
        }
    }
}

@Composable
private fun SortPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(CornerMedium)
            .then(
                if (selected) Modifier.background(AccentContainer)
                else Modifier.border(1.dp, Outline, CornerMedium),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = TextLabel,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) OnAccentContainer else OnSurfaceSoft,
        )
    }
}
