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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

/** Spazio fra le miniature. */
private val GridGap = 16.dp

/** Spazio sotto ogni miniatura per il numero della pagina. */
private val LabelHeight = 26.dp

/** La miniatura che si sta trascinando, se c'è, e di quanto si è spostata. */
private class PageDrag {
    var index by mutableStateOf<Int?>(null)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    fun start(page: Int) {
        index = page
        offset = Offset.Zero
    }

    fun moveBy(amount: Offset) {
        offset += amount
    }

    fun stop() {
        index = null
        offset = Offset.Zero
    }
}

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
    val drag = remember { PageDrag() }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cellWidth = (maxWidth - GridGap * (COLUMNS - 1)) / COLUMNS
        // Da una casella alla successiva, spazio compreso.
        val step = with(LocalDensity.current) {
            Size((cellWidth + GridGap).toPx(), (cellWidth / A4_RATIO + LabelHeight + GridGap).toPx())
        }

        // Dopo l'ultima pagina c'è la casella per aggiungerne, tranne nelle tessere.
        val cells = edit.entries.size + if (edit.isCard) 0 else 1
        Column(verticalArrangement = Arrangement.spacedBy(GridGap)) {
            (0 until cells).chunked(COLUMNS).forEach { row ->
                // La riga e la casella trascinate stanno sopra le altre, altrimenti
                // la miniatura passerebbe sotto le caselle che attraversa.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(GridGap),
                    modifier = Modifier.zIndex(if (drag.index in row) 1f else 0f),
                ) {
                    row.forEach { index ->
                        Box(Modifier.width(cellWidth).zIndex(if (drag.index == index) 1f else 0f)) {
                            if (index == edit.entries.size) {
                                AddCell(!ui.saving, onAdd)
                            } else {
                                Thumbnail(
                                    entry = edit.entries[index],
                                    label = pageLabel(index, edit.isCard),
                                    selected = index in edit.selected,
                                    enabled = !ui.saving,
                                    loadThumb = loadThumb,
                                    onToggle = { onToggle(index) },
                                    modifier = Modifier.draggablePage(
                                        drag = drag,
                                        index = index,
                                        count = edit.entries.size,
                                        enabled = !edit.isCard && !ui.saving,
                                        step = step,
                                        onMoveTo = onMoveTo,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Il numero della pagina o, per una tessera, "Fronte" e "Retro". */
@Composable
private fun pageLabel(index: Int, isCard: Boolean): String = when {
    !isCard -> (index + 1).toString()
    index == 0 -> stringResource(R.string.front)
    else -> stringResource(R.string.back_side)
}

/**
 * Tenendo premuta la miniatura [index] la si trascina. Al rilascio [onMoveTo] riceve
 * da dove è partita e la casella in cui è arrivata.
 *
 * @param count quante pagine ci sono
 * @param step distanza fra una casella e la successiva, in orizzontale e in verticale
 */
private fun Modifier.draggablePage(
    drag: PageDrag,
    index: Int,
    count: Int,
    enabled: Boolean,
    step: Size,
    onMoveTo: (Int, Int) -> Unit,
): Modifier = this
    .graphicsLayer {
        if (drag.index == index) {
            translationX = drag.offset.x
            translationY = drag.offset.y
            scaleX = 1.05f
            scaleY = 1.05f
        }
    }
    .pointerInput(index, count, enabled, step) {
        if (!enabled) return@pointerInput
        detectDragGesturesAfterLongPress(
            onDragStart = { drag.start(index) },
            onDrag = { change, amount ->
                change.consume()
                drag.moveBy(amount)
            },
            onDragEnd = {
                val target = dropTarget(index, count, drag.offset, step)
                drag.stop()
                onMoveTo(index, target)
            },
            onDragCancel = drag::stop,
        )
    }

/** La casella in cui finisce la pagina [index] spostata di [offset], fra le [count] che ci sono. */
internal fun dropTarget(index: Int, count: Int, offset: Offset, step: Size): Int {
    val columns = (offset.x / step.width).roundToInt()
    val rows = (offset.y / step.height).roundToInt()
    return (index + columns + rows * COLUMNS).coerceIn(0, count - 1)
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
