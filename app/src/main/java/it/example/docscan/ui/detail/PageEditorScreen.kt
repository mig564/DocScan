package it.example.docscan.ui.detail

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import it.example.docscan.ui.BarIcon
import it.example.docscan.ui.ConfirmDialog
import it.example.docscan.ui.PageEditUi
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentStrong
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineControl
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.PaperEdge
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.SurfaceDim
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta
import it.example.docscan.ui.theme.TextSubtitle
import kotlin.math.roundToInt

private const val COLUMNS = 3

/**
 * Griglia di miniature da selezionare; tenendone premuta una la si trascina. Non si
 * scrive niente finché non si preme "Fatto".
 */
@Composable
fun PageEditorScreen(
    ui: PageEditUi,
    toast: String?,
    loadThumb: suspend (PageEntry) -> Bitmap?,
    onToggle: (Int) -> Unit,
    onMoveTo: (Int, Int) -> Unit,
    onMove: (Int) -> Unit,
    onRotate: () -> Unit,
    onRetake: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    onCancelDiscard: () -> Unit,
    onDiscard: () -> Unit,
) {
    val edit = ui.edit
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Surface)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BarIcon(Icons.Default.Close, stringResource(R.string.close_editor), onClose, enabled = !ui.saving)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.edit_pages),
                        fontSize = TextSubtitle,
                        fontWeight = FontWeight.Medium,
                        color = OnSurface,
                    )
                    Text(
                        stringResource(R.string.edit_selected, edit.selected.size, edit.entries.size),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                    )
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CornerMedium)
                        .clickable(enabled = !ui.saving, onClick = onDone),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(if (ui.saving) R.string.saving_pages else R.string.edit_done),
                        fontSize = TextBody,
                        fontWeight = FontWeight.Medium,
                        color = OnAccent,
                        modifier = Modifier
                            .clip(CornerMedium)
                            .background(if (ui.saving) OnSurfaceFaint else Accent)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(SurfaceDim)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                if (!edit.isCard) {
                    Text(stringResource(R.string.edit_hint), fontSize = TextLabel, color = OnSurfaceMid)
                    Spacer(Modifier.height(14.dp))
                }
                PageGrid(ui, loadThumb, onToggle, onMoveTo, onAdd)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .background(SurfaceContainer),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val idle = !ui.saving
                if (!edit.isCard) {
                    BottomAction(
                        Icons.AutoMirrored.Filled.RotateRight,
                        stringResource(R.string.rotate),
                        idle && edit.canRotate,
                        OnSurfaceStrong,
                        onRotate,
                        Modifier.weight(1f),
                    )
                }
                BottomAction(
                    Icons.Default.CameraAlt,
                    stringResource(R.string.retake),
                    idle && edit.canRetake,
                    OnSurfaceStrong,
                    onRetake,
                    Modifier.weight(1f),
                )
                if (!edit.isCard) {
                    Box(Modifier.weight(1f)) {
                        var open by remember { mutableStateOf(false) }
                        BottomAction(
                            Icons.Default.SwapHoriz,
                            stringResource(R.string.move_pages),
                            idle && edit.canReorder,
                            OnSurfaceStrong,
                            { open = true },
                            Modifier.fillMaxWidth(),
                        )
                        DropdownMenu(
                            expanded = open,
                            onDismissRequest = { open = false },
                            shape = CornerMedium,
                            containerColor = Surface,
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_left), fontSize = TextBody, color = OnSurface) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = OnSurfaceMid) },
                                onClick = { open = false; onMove(-1) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_right), fontSize = TextBody, color = OnSurface) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = OnSurfaceMid) },
                                onClick = { open = false; onMove(1) },
                            )
                        }
                    }
                    BottomAction(
                        Icons.Default.Delete,
                        stringResource(R.string.delete),
                        idle && edit.selected.isNotEmpty(),
                        DangerText,
                        onDelete,
                        Modifier.weight(1f),
                    )
                }
            }
        }
        if (toast != null) Toast(toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp))
    }

    if (ui.confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.discard_changes),
            message = stringResource(R.string.discard_changes_body),
            confirmLabel = stringResource(R.string.discard),
            onConfirm = onDiscard,
            onDismiss = onCancelDiscard,
        )
    }
}

/**
 * Griglia a tre colonne. Il trascinamento sposta la miniatura sotto il dito
 * e, al rilascio, la porta nella casella più vicina.
 */
@Composable
private fun PageGrid(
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

@Composable
private fun BottomAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .height(76.dp)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val tint = if (enabled) color else OnSurfaceFaint
        Icon(icon, null, Modifier.size(22.dp), tint)
        Text(label, fontSize = TextMeta, color = tint, modifier = Modifier.padding(top = 5.dp))
    }
}
