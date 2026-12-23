package it.example.docscan.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import it.example.docscan.R
import it.example.docscan.ocr.Quad
import it.example.docscan.ocr.SelectableText
import it.example.docscan.ocr.TextSelection
import it.example.docscan.ocr.WordSpot
import it.example.docscan.ui.theme.AccentOnPaper
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody

/** La goccia che si vede e lo spazio, più largo, in cui il dito la prende. */
private val HandleSize = 20.dp
private val HandleTouch = 44.dp

private val StartDrop = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50, bottomEndPercent = 50)
private val EndDrop = RoundedCornerShape(topEndPercent = 50, bottomStartPercent = 50, bottomEndPercent = 50)

private val MenuGap = 10.dp
private val ScreenGap = 8.dp

/**
 * Il testo scelto su una pagina: riquadri blu, due maniglie da trascinare e il menu
 * per copiare. Mentre si trascina il menu sparisce, per non coprire il testo.
 *
 * @param visible la parte dello schermo in cui la pagina si vede: il menu resta lì dentro
 * @param onChange riceve la nuova selezione, o null quando si chiude
 */
@Composable
internal fun SelectionLayer(
    text: SelectableText,
    selection: TextSelection,
    page: ZoomedPage,
    visible: () -> Rect,
    onChange: (TextSelection?) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val quads = remember(text, selection) { text.quads(selection) }
    if (quads.isEmpty()) return
    val imageWidth = text.imageWidth.coerceAtLeast(1).toFloat()
    fun onScreen(x: Float, y: Float) = page.toScreen(Offset(x, y) / imageWidth)

    // Trascinando una maniglia, la parola all'altro capo resta ferma.
    var fixedWord by remember { mutableStateOf<WordSpot?>(null) }
    fun dragTo(point: Offset) {
        val fixed = fixedWord ?: return
        val onImage = page.toPage(point) * imageWidth
        val word = text.nearestWord(onImage.x, onImage.y) ?: return
        onChange(TextSelection.between(fixed, word))
    }

    Box(Modifier.fillMaxSize()) {
        val fill = AccentOnPaper.copy(alpha = 0.28f)
        Canvas(Modifier.fillMaxSize()) {
            quads.forEach { drawPath(it.toPath(::onScreen), fill) }
        }

        val start = quads.first()
        Handle(
            tip = onScreen(start.x0, start.y0),
            middle = onScreen((start.x0 + start.x1) / 2f, (start.y0 + start.y1) / 2f),
            isStart = true,
            onGrab = { fixedWord = selection.last },
            onDrag = ::dragTo,
            onRelease = { fixedWord = null },
        )
        val end = quads.last()
        Handle(
            tip = onScreen(end.x3, end.y3),
            middle = onScreen((end.x2 + end.x3) / 2f, (end.y2 + end.y3) / 2f),
            isStart = false,
            onGrab = { fixedWord = selection.first },
            onDrag = ::dragTo,
            onRelease = { fixedWord = null },
        )

        if (fixedWord == null) {
            val corners = quads.flatMap { q ->
                listOf(onScreen(q.x0, q.y0), onScreen(q.x1, q.y1), onScreen(q.x2, q.y2), onScreen(q.x3, q.y3))
            }
            SelectionMenu(
                around = Rect(
                    left = corners.minOf { it.x },
                    top = corners.minOf { it.y },
                    right = corners.maxOf { it.x },
                    bottom = corners.maxOf { it.y },
                ),
                visible = visible,
                onCopy = {
                    clipboard.setText(AnnotatedString(text.text(selection)))
                    onChange(null)
                },
                onSelectAll = if (selection.everything) null else ({ onChange(text.all()) }),
            )
        }
    }
}

/** Il contorno del riquadro, con [onScreen] che porta i suoi punti sullo schermo. */
internal fun Quad.toPath(onScreen: (Float, Float) -> Offset): Path = Path().apply {
    onScreen(x0, y0).let { moveTo(it.x, it.y) }
    onScreen(x1, y1).let { lineTo(it.x, it.y) }
    onScreen(x2, y2).let { lineTo(it.x, it.y) }
    onScreen(x3, y3).let { lineTo(it.x, it.y) }
    close()
}

/**
 * Una maniglia, a goccia come quelle di Android: sta sotto la riga con la punta su
 * [tip], a sinistra per l'inizio e a destra per la fine.
 *
 * @param middle punto a metà altezza del testo. Il dito sta più in basso, sulla
 *   goccia, e senza correzione prenderebbe la riga sotto
 * @param onDrag riceve il punto del testo a cui si è arrivati
 */
@Composable
private fun Handle(
    tip: Offset,
    middle: Offset,
    isStart: Boolean,
    onGrab: () -> Unit,
    onDrag: (Offset) -> Unit,
    onRelease: () -> Unit,
) {
    val currentMiddle by rememberUpdatedState(middle)
    val grab by rememberUpdatedState(onGrab)
    val dragTo by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    // La maniglia si sposta sotto il dito, quindi il punto toccato va misurato
    // rispetto alla pagina e non alla maniglia.
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }

    Box(
        Modifier
            .offset {
                val left = if (isStart) tip.x - HandleTouch.toPx() else tip.x
                Offset(left, tip.y).round()
            }
            .size(HandleTouch)
            .onGloballyPositioned { place[0] = it }
            .pointerInput(Unit) {
                fun onLayer(point: Offset) = (place[0]?.positionInParent() ?: Offset.Zero) + point
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Consumato, così non conta anche come tocco sulla pagina.
                    down.consume()
                    val correction = currentMiddle - onLayer(down.position)
                    grab()
                    drag(down.id) {
                        dragTo(onLayer(it.position) + correction)
                        it.consume()
                    }
                    release()
                }
            },
    ) {
        Box(
            Modifier
                .align(if (isStart) Alignment.TopEnd else Alignment.TopStart)
                .size(HandleSize)
                .background(AccentOnPaper, if (isStart) StartDrop else EndDrop),
        )
    }
}

@Composable
private fun SelectionMenu(around: Rect, visible: () -> Rect, onCopy: () -> Unit, onSelectAll: (() -> Unit)?) {
    Row(
        Modifier
            .layout { measurable, constraints ->
                val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val position = menuPosition(
                    around = around,
                    visible = visible().deflate(ScreenGap.toPx()),
                    menu = Size(menu.width.toFloat(), menu.height.toFloat()),
                    gap = MenuGap.toPx(),
                    handle = HandleSize.toPx(),
                )
                layout(menu.width, menu.height) { menu.place(position.round()) }
            }
            .shadow(6.dp, CornerMedium)
            .background(Surface, CornerMedium),
    ) {
        MenuButton(stringResource(R.string.copy), onCopy)
        if (onSelectAll != null) MenuButton(stringResource(R.string.select_all), onSelectAll)
    }
}

@Composable
private fun MenuButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnSurface)
    }
}

/**
 * L'angolo in alto a sinistra del menu: sopra il testo scelto, o sotto le maniglie
 * se sopra non c'è posto. Non esce mai dalla parte visibile della pagina.
 */
internal fun menuPosition(around: Rect, visible: Rect, menu: Size, gap: Float, handle: Float): Offset {
    val above = around.top - gap - menu.height
    val below = around.bottom + handle + gap
    return Offset(
        x = (around.center.x - menu.width / 2f).within(visible.left, visible.right - menu.width),
        y = (if (above >= visible.top) above else below).within(visible.top, visible.bottom - menu.height),
    )
}

/** Come coerceIn, ma se lo spazio non basta vince [from] invece di dare errore. */
private fun Float.within(from: Float, to: Float): Float = coerceAtMost(to).coerceAtLeast(from)
