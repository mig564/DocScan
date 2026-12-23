package it.example.docscan.ui.library

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.ui.ThumbState
import it.example.docscan.ui.folderName
import it.example.docscan.ui.rememberThumb
import it.example.docscan.ui.sharedFolder
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerFolder
import it.example.docscan.ui.theme.OnFolder
import it.example.docscan.ui.theme.OutlineControl
import it.example.docscan.ui.theme.TextFolderCount
import it.example.docscan.ui.theme.TextFolderName
import it.example.docscan.ui.theme.folderColor

private val FolderWidth = 98.dp
private val PocketHeight = 48.dp
private val FolderHeight = 82.dp

/** Le cartelle in fila, nell'ordine scelto dall'utente. L'ultimo posto ne crea una nuova. */
@Composable
internal fun FolderStrip(
    folders: List<Folder>,
    records: List<DocumentRecord>,
    opening: OpeningMotion?,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    onOpen: (Folder) -> Unit,
    onActions: (Folder) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val byFolder = remember(records) { records.groupBy { it.folderId } }
    // Con i caratteri grandi la cartella cresce insieme al testo che contiene.
    val extra = PocketHeight * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)

    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(folders, key = { _, folder -> folder.id }) { index, folder ->
            val docs = byFolder[folder.id].orEmpty()
            FolderCard(
                folder = folder,
                count = docs.size,
                cover = docs.maxByOrNull { it.createdAtEpochMs },
                extraHeight = extra,
                loadThumb = loadThumb,
                onOpen = { onOpen(folder) },
                onActions = { onActions(folder) },
                modifier = Modifier.folderOpening(opening, index),
            )
        }
        item { NewFolderCard(extra, onCreate, Modifier.folderOpening(opening, folders.size)) }
    }
}

/** Una cartella di carta: dalla tasca spunta la prima pagina del documento più recente. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(
    folder: Folder,
    count: Int,
    cover: DocumentRecord?,
    extraHeight: Dp,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    onOpen: () -> Unit,
    onActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = folderColor(folder.id)
    val name = folderName(folder)
    val countLabel = pluralStringResource(R.plurals.document_count, count, count)

    Box(
        modifier
            .sharedFolder(folder.id)
            .size(width = FolderWidth, height = FolderHeight + extraHeight)
            .clip(CornerFolder)
            .combinedClickable(
                onClickLabel = stringResource(R.string.open_folder, name),
                onLongClickLabel = stringResource(R.string.actions),
                onLongClick = onActions,
                onClick = onOpen,
            ),
    ) {
        Box(Modifier.fillMaxSize().background(lerp(color, Color.Black, 0.28f)))
        if (cover != null) {
            Box(
                Modifier
                    .offset(x = 10.dp, y = 7.dp)
                    .size(width = FolderWidth - 20.dp, height = 42.dp)
                    .background(Color.White),
            ) {
                val thumb = rememberThumb(cover, loadThumb)
                if (thumb is ThumbState.Ready) {
                    Image(
                        bitmap = thumb.bitmap.asImageBitmap(),
                        contentDescription = null,
                        alignment = Alignment.TopCenter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Box(
                Modifier
                    .size(width = 38.dp, height = 8.dp)
                    .background(color, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PocketHeight + extraHeight)
                    .background(color, RoundedCornerShape(topEnd = 8.dp))
                    .padding(horizontal = 9.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = name,
                    fontSize = TextFolderName,
                    fontWeight = FontWeight.Medium,
                    color = OnFolder,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = count.toString(),
                    fontSize = TextFolderCount,
                    color = OnFolder,
                    modifier = Modifier.semantics { contentDescription = countLabel },
                )
            }
        }
    }
}

@Composable
private fun NewFolderCard(extraHeight: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .size(width = FolderWidth, height = FolderHeight + extraHeight)
            .clip(CornerFolder)
            .border(1.dp, OutlineControl, CornerFolder)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.CreateNewFolder, null, Modifier.size(22.dp), Accent)
        Text(
            text = stringResource(R.string.new_folder),
            fontSize = TextFolderCount,
            fontWeight = FontWeight.Medium,
            color = Accent,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
