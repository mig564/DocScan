package it.example.docscan.ui.detail

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import it.example.docscan.R
import it.example.docscan.data.PageEntry
import it.example.docscan.ui.PageEditUi
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentStrong
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OutlineControl
import it.example.docscan.ui.theme.PaperEdge
import it.example.docscan.ui.theme.TextMeta
import kotlin.math.roundToInt

private const val COLUMNS = 3

/**
 * Griglia a tre colonne. Il trascinamento sposta la miniatura sotto il dito
 * e, al rilascio, la porta nella casella più vicina.
 */
@Composable
internal fun PageGrid(
    ui: PageEditUi,
    loadThumb: suspend (PageEntry) -> Bitmap?,
    onToggle: (Int) -> Unit,
    onMoveTo: (Int, Int) -> Unit,
    onAdd: () -> Unit,
) {
    val edit = ui.edit
    val gap = 16.dp
    var dragging by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val cellWidth = (maxWidth - gap * (COLUMNS - 1)) / COLUMNS
        val cellWidthPx = with(density) { (cellWidth + gap).toPx() }
        val cellHeightPx = with(density) { (cellWidth / A4_RATIO + 26.dp + gap).toPx() }

        val cells = edit.entries.size + if (edit.isCard) 0 else 1
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until (cells + COLUMNS - 1) / COLUMNS) {
                // La riga e la casella trascinate stanno sopra le altre, altrimenti
                // la miniatura passerebbe sotto le caselle che attraversa.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    modifier = Modifier.zIndex(if (dragging >= 0 && dragging / COLUMNS == row) 1f else 0f),
                ) {
                    for (col in 0 until COLUMNS) {
                        val index = row * COLUMNS + col
                        Box(Modifier.width(cellWidth).zIndex(if (dragging == index) 1f else 0f)) {
                            when {
                                index < edit.entries.size -> {
                                    val entry = edit.entries[index]
                                    val label = when {
                                        edit.isCard && index == 0 -> stringResource(R.string.front)
                                        edit.isCard -> stringResource(R.string.back_side)
                                        else -> (index + 1).toString()
                                    }
                                    val isDragged = dragging == index
                                    Thumbnail(
                                        entry = entry,
                                        label = label,
                                        selected = index in edit.selected,
                                        enabled = !ui.saving,
                                        loadThumb = loadThumb,
                                        onToggle = { onToggle(index) },
                                        modifier = Modifier
                                            .graphicsLayer {
                                                if (isDragged) {
                                                    translationX = dragOffset.x
                                                    translationY = dragOffset.y
                                                    scaleX = 1.05f
                                                    scaleY = 1.05f
                                                }
                                            }
                                            .pointerInput(
                                                index,
                                                edit.entries.size,
                                                edit.isCard,
                                                ui.saving,
                                                cellWidthPx,
                                                cellHeightPx,
                                            ) {
                                                if (edit.isCard || ui.saving) return@pointerInput
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        dragging = index
                                                        dragOffset = Offset.Zero
                                                    },
                                                    onDrag = { change, amount ->
                                                        change.consume()
                                                        dragOffset += amount
                                                    },
                                                    onDragEnd = {
                                                        val dx = (dragOffset.x / cellWidthPx).roundToInt()
                                                        val dy = (dragOffset.y / cellHeightPx).roundToInt()
                                                        val target = (index + dx + dy * COLUMNS)
                                                            .coerceIn(0, edit.entries.size - 1)
                                                        dragging = -1
                                                        dragOffset = Offset.Zero
                                                        onMoveTo(index, target)
                                                    },
                                                    onDragCancel = {
                                                        dragging = -1
                                                        dragOffset = Offset.Zero
                                                    },
                                                )
                                            },
                                    )
                                }
                                index == edit.entries.size && !edit.isCard -> AddCell(!ui.saving, onAdd)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(
    entry: PageEntry,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    loadThumb: suspend (PageEntry) -> Bitmap?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // La chiave è la pagina e non la rotazione, così ruotare non rilegge il file.
    val key = entry.source
    var bitmap by remember(key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key) { bitmap = loadThumb(entry) }

    Column(
        modifier = modifier
            .clip(CornerSmall)
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(A4_RATIO)
                .then(
                    if (selected) Modifier.border(3.dp, Accent, CornerSmall)
                    else Modifier.border(1.dp, PaperEdge, CornerSmall),
                )
                .padding(if (selected) 3.dp else 1.dp)
                .clip(CornerSmall)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                val turns = entry.quarterTurns
                // Ruotata di un quarto, la pagina si rimpicciolisce per starci tutta.
                val fit = if (turns % 2 == 1) A4_RATIO else 1f
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = 90f * turns
                            scaleX = fit
                            scaleY = fit
                        },
                )
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CornerRound)
                        .background(Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(15.dp), OnAccent)
                }
            }
        }
        Text(
            label,
            fontSize = TextMeta,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) AccentStrong else OnSurfaceMid,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun AddCell(enabled: Boolean, onAdd: () -> Unit) {
    Column(
        modifier = Modifier.clip(CornerSmall).clickable(enabled = enabled, onClick = onAdd),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(A4_RATIO)
                .border(2.dp, OutlineControl, CornerSmall),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Add, null, Modifier.size(26.dp), OnSurfaceMid)
        }
        Text(
            stringResource(R.string.add),
            fontSize = TextMeta,
            color = OnSurfaceMid,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )
    }
}
