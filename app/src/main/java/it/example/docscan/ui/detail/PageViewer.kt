package it.example.docscan.ui.detail

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.FitMode
import it.example.docscan.data.PageScroll
import it.example.docscan.ui.review.A4Sheet
import it.example.docscan.ui.sharedPage
import it.example.docscan.ui.sharedScan
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.OnPaper
import it.example.docscan.ui.theme.PaperEdge
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.ToastBg
import it.example.docscan.ui.theme.ToastText
import kotlin.math.roundToInt

/** Larghezza divisa per altezza di un A4. */
internal const val A4_RATIO = 210f / 297f
private const val MAX_ZOOM = 4f
private val PageMargin = 12.dp
private const val DOUBLE_TAP_ZOOM = 2.5f

/**
 * Le pagine scorrono in orizzontale o in verticale e si ingrandiscono con due dita
 * o un doppio tocco. Mentre una è ingrandita il dito la sposta invece di cambiare
 * pagina.
 *
 * @param targetKey cambia a ogni salto, così si torna su [targetPage] anche se è la
 *   stessa di prima
 * @param preview miniatura della prima pagina, da mostrare finché quella vera si decifra
 */
@Composable
fun PageViewer(
    record: DocumentRecord,
    scroll: PageScroll,
    loadPage: suspend (Int) -> Bitmap?,
    highlights: Map<Int, PageHighlights>,
    targetPage: Int?,
    targetKey: Any?,
    preview: Bitmap?,
    modifier: Modifier = Modifier,
) {
    val count = if (record.isSheet) 1 else record.pageCount
    // La pagina ingrandita, se c'è. Solo lei blocca lo scorrimento, e smette
    // quando esce dalla vista o si salta a un altro risultato.
    var zoomedPage by remember { mutableStateOf<Int?>(null) }
    val zoomed = zoomedPage != null
    fun onZoom(index: Int, on: Boolean) {
        zoomedPage = if (on) index else zoomedPage.takeIf { it != index }
    }

    Box(modifier.fillMaxSize().clipToBounds()) {
        val current: Int
        if (scroll == PageScroll.HORIZONTAL || record.isSheet) {
            val pager = rememberPagerState { count }
            LaunchedEffect(targetPage, targetKey) {
                if (targetPage != null && targetPage in 0 until count) {
                    zoomedPage = null
                    pager.animateScrollToPage(targetPage)
                }
            }
            HorizontalPager(
                state = pager,
                beyondViewportPageCount = 1,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize(),
            ) { index ->
                PageContent(
                    record = record,
                    index = index,
                    preview = preview,
                    inFront = pager.currentPage == index,
                    loadPage = loadPage,
                    highlights = highlights[index],
                    onZoomChange = { onZoom(index, it) },
                )
            }
            current = pager.currentPage
        } else {
            val list = rememberLazyListState()
            LaunchedEffect(targetPage, targetKey) {
                if (targetPage != null && targetPage in 0 until count) {
                    zoomedPage = null
                    list.animateScrollToItem(targetPage)
                }
            }
            val first by remember { derivedStateOf { list.firstVisibleItemIndex } }
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(vertical = PageMargin),
                verticalArrangement = Arrangement.spacedBy(PageMargin),
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize(),
            ) {
                items(count, key = { "page-$it" }) { index ->
                    // La pagina ingrandita passa sopra le vicine.
                    Box(Modifier.zIndex(if (zoomedPage == index) 1f else 0f)) {
                        PageContent(
                            record = record,
                            index = index,
                            preview = preview,
                            inFront = first == index,
                            loadPage = loadPage,
                            highlights = highlights[index],
                            onZoomChange = { onZoom(index, it) },
                        )
                    }
                }
            }
            current = first
        }

        if (count > 1) {
            Text(
                text = "${current + 1} / $count",
                fontSize = TextLabel,
                color = ToastText,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .clip(CornerRound)
                    .background(ToastBg.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** @param inFront vero per la pagina che si sta guardando */
@Composable
private fun PageContent(
    record: DocumentRecord,
    index: Int,
    preview: Bitmap?,
    inFront: Boolean,
    loadPage: suspend (Int) -> Bitmap?,
    highlights: PageHighlights?,
    onZoomChange: (Boolean) -> Unit,
) {
    // Solo la prima pagina ha una miniatura da cui crescere e a cui tornare.
    val shared = if (index == 0 && inFront) Modifier.sharedPage(record.id).sharedScan() else Modifier
    val format = record.scanMode.format
    if (record.isSheet && format != null) {
        val files = record.pageFiles
        var front by remember(files) { mutableStateOf<Bitmap?>(null) }
        var back by remember(files) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(files) {
            front = loadPage(0)
            back = loadPage(1)
        }
        Zoomable(A4_RATIO, onZoomChange) {
            A4Sheet(format, shared.fillMaxSize()) { slot ->
                val bmp = if (slot == 0) front ?: preview else back
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(if (slot == 0) R.string.front else R.string.back_side),
                        contentScale = if (record.fitMode == FitMode.TRUE_SCALE) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        return
    }

    // La chiave è il file e non il record: rinominare o leggere il testo non
    // cambia l'immagine, mentre una modifica pagine scrive file nuovi.
    val file = record.pageFiles.getOrNull(index)
    var bitmap by remember(file) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file) { bitmap = loadPage(index) }
    val bmp = bitmap ?: preview.takeIf { index == 0 }
    val ratio = if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height else A4_RATIO
    val description = stringResource(R.string.page_number, index + 1)

    Zoomable(ratio, onZoomChange) {
        Box(
            shared
                .fillMaxSize()
                .background(Color.White)
                .border(1.dp, PaperEdge),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = description,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
                if (highlights != null && highlights.quads.isNotEmpty()) HighlightLayer(highlights)
            } else {
                Text(stringResource(R.string.decrypting), fontSize = TextLabel, color = OnPaper)
            }
        }
    }
}

/**
 * Riquadri evidenziati sopra la pagina. L'immagine riempie esattamente il
 * contenitore, quindi basta scalare dalla larghezza dell'immagine letta.
 */
@Composable
private fun HighlightLayer(highlights: PageHighlights) {
    val fill = Accent.copy(alpha = 0.28f)
    val strong = Accent.copy(alpha = 0.45f)
    val edge = Accent
    Canvas(Modifier.fillMaxSize()) {
        val k = size.width / highlights.imageWidth.coerceAtLeast(1)
        highlights.quads.forEachIndexed { i, q ->
            val path = Path().apply {
                moveTo(q.x0 * k, q.y0 * k)
                lineTo(q.x1 * k, q.y1 * k)
                lineTo(q.x2 * k, q.y2 * k)
                lineTo(q.x3 * k, q.y3 * k)
                close()
            }
            val isCurrent = i == highlights.current
            drawPath(path, if (isCurrent) strong else fill)
            if (isCurrent) drawPath(path, edge, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

/**
 * Contenitore con le proporzioni della pagina, il più grande che ci sta,
 * ingrandibile da 1× a 4×. A 1× il gesto con un dito passa allo scorrimento
 * delle pagine. Il doppio tocco ingrandisce sul punto toccato o torna a 1×.
 */
@Composable
private fun Zoomable(ratio: Float, onZoomChange: (Boolean) -> Unit, content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Se la pagina esce dalla vista ancora ingrandita, smette di bloccare lo scorrimento.
    DisposableEffect(Unit) { onDispose { if (scale > 1f) onZoomChange(false) } }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val place = PagePlacement.fit(
            viewWidth = constraints.maxWidth.toFloat(),
            viewHeight = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else null,
            ratio = ratio,
            margin = with(density) { PageMargin.toPx() },
        )
        fun Float.dp() = with(density) { this@dp.toDp() }

        Box(
            Modifier
                .size(place.viewWidth.dp(), place.viewHeight.dp())
                .pointerInput(place) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size > 1 || scale > 1f) {
                                val newScale = (scale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                                offset = if (newScale == 1f) Offset.Zero else place.clamp(offset + event.calculatePan(), newScale)
                                if (newScale != scale) {
                                    scale = newScale
                                    onZoomChange(scale > 1f)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(place) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (scale > 1f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = DOUBLE_TAP_ZOOM
                                offset = place.clamp((place.center - tap) * (DOUBLE_TAP_ZOOM - 1f), DOUBLE_TAP_ZOOM)
                            }
                            onZoomChange(scale > 1f)
                        },
                    )
                },
        ) {
            Box(
                Modifier
                    .offset { IntOffset(place.left.roundToInt(), place.top.roundToInt()) }
                    .size(place.width.dp(), place.height.dp())
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            ) {
                content()
            }
        }
    }
}
