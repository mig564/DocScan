package it.example.docscan.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.folderMarkColor

/**
 * Riga di un documento, nella schermata iniziale e dentro una cartella.
 *
 * @param showFolder mostra il quadratino con il colore della cartella
 * @param selected null fuori dalla selezione
 * @param onActions apre il menu del documento, dai tre puntini o tenendo premuto
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentRow(
    doc: DocumentRecord,
    detail: String,
    showFolder: Boolean,
    selected: Boolean?,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    onClick: () -> Unit,
    onActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onActions)
            .semantics { if (selected != null) this.selected = selected }
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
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
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showFolder) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(folderMarkColor(doc.folderId)))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = detail,
                    fontSize = TextLabel,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected != null) {
            SelectionMark(selected, Modifier.padding(10.dp))
        } else {
            BarIcon(Icons.Default.MoreVert, stringResource(R.string.actions), onActions, tint = OnSurfaceVariant)
        }
    }
}
