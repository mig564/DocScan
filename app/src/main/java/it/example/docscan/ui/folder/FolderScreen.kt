package it.example.docscan.ui.folder

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.PaperThumb
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.SelectionBar
import it.example.docscan.ui.SelectionMark
import it.example.docscan.ui.SortField
import it.example.docscan.ui.folderName
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.pageLabel
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceSoft
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineFaint
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Contenuto di una cartella, una riga per documento. Nella libreria le carte
 * scorrono in orizzontale per una vista d'insieme; qui l'elenco serve a
 * scorrere e confrontare.
 */
@Composable
fun FolderScreen(
    folder: DocFolder,
    documents: List<DocumentRecord>,
    sortField: SortField,
    sortAscending: Boolean,
    onBack: () -> Unit,
    onSortFieldChange: (SortField) -> Unit,
    onToggleDirection: () -> Unit,
    onOpenDocument: (DocumentRecord) -> Unit,
    onDocumentActions: (DocumentRecord) -> Unit,
    /** Id dei documenti selezionati; nessuno fuori dalla selezione. */
    selected: Set<String>,
    onToggleSelected: (DocumentRecord) -> Unit,
    selectionActions: SelectionActions,
) {
    val selecting = selected.isNotEmpty()
    Column(Modifier.fillMaxSize().background(Surface)) {
        TopBar(folder, documents.size, onBack)
        SortBar(sortField, sortAscending, onSortFieldChange, onToggleDirection)

        if (documents.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.folder_screen_empty),
                        fontSize = TextBody,
                        fontWeight = FontWeight.Medium,
                        color = OnSurfaceStrong,
                    )
                    Text(
                        stringResource(R.string.folder_screen_empty_hint),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(documents.size, key = { documents[it].id }) { i ->
                    DocumentRow(
                        doc = documents[i],
                        selected = if (selecting) documents[i].id in selected else null,
                        onClick = { if (selecting) onToggleSelected(documents[i]) else onOpenDocument(documents[i]) },
                        onLongClick = {
                            if (selecting) onToggleSelected(documents[i]) else onDocumentActions(documents[i])
                        },
                    )
                }
            }
            if (selecting) SelectionBar(selected.size, selectionActions)
        }
    }
}

// ------------------------------------------------------------------- Parti

/** Barra con nome della cartella e numero di documenti. */
@Composable
private fun TopBar(folder: DocFolder, count: Int, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BackButton(onClick = onBack)
        Column(Modifier.weight(1f)) {
            Text(
                text = folderName(folder),
                fontSize = TextSubtitle,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.document_count, count, count),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
            )
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
}

/** Criterio di ordinamento e verso. */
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

        // Una sola freccia che si inverte mostra insieme il verso attuale e
        // l'azione successiva, nella metà dello spazio di due pulsanti.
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

/** Pillola selezionabile del criterio. */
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

/**
 * Una riga: miniatura, titolo, data e menu. Durante la selezione al posto del
 * menu c'è il segno di spunta.
 *
 * @param selected se è selezionato, o null fuori dalla selezione
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(doc: DocumentRecord, selected: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { if (selected != null) this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(doc.pageLabel(), fontSize = TextLabel, color = OnSurfaceVariant)
                Text(
                    text = "  ·  ${formatDate(doc.createdAtEpochMs, "ddMMyyjjmm")}",
                    fontSize = TextLabel,
                    color = OnSurfaceFaint,
                )
            }
        }
        if (selected != null) {
            SelectionMark(selected, Modifier.padding(5.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CornerMedium)
                    .clickable(onClick = onLongClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.actions), Modifier.size(19.dp), OnSurfaceVariant)
            }
        }
    }
    Box(
        Modifier
            .padding(start = 70.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(OutlineFaint),
    )
}
