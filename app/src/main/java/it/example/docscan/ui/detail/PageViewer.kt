package it.example.docscan.ui.detail

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.FitMode
import it.example.docscan.data.PageScroll
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.SelectableText
import it.example.docscan.ocr.TextSelection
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

/** Larghezza divisa per altezza di un A4. */
internal const val A4_RATIO = 210f / 297f

/** Margine intorno a ogni pagina. */
internal val PageMargin = 12.dp

/** Quanto si può sbagliare mira tenendo premuta una parola. */
private val PressSlack = 12.dp

/**
 * Le pagine scorrono in orizzontale o in verticale e si ingrandiscono con due dita
 * o un doppio tocco. Mentre una è ingrandita il dito la sposta invece di cambiare
 * pagina.
 *
 * @param targetKey cambia a ogni salto, così si torna su [targetPage] anche se è la
 *   stessa di prima
 * @param preview miniatura della prima pagina, da mostrare finché quella vera si decifra
 * @param texts il testo letto, che si sceglie tenendo premuto su una parola
 * @param onTextMissing si è tenuto premuto ma [texts] non c'è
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
    texts: List<PageText?>?,
    onTextMissing: () -> Unit,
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

    // Una pagina riletta può avere righe diverse, quindi la selezione riparte da zero.
    val readable = remember(texts) { texts.orEmpty().map { page -> page?.let(::SelectableText) } }
    var selected by remember(texts) { mutableStateOf<SelectedText?>(null) }
    BackHandler(enabled = selected != null) { selected = null }

    @Composable
    fun Page(index: Int, inFront: Boolean) = PageContent(
        record = record,
        index = index,
        preview = preview,
        inFront = inFront,
        loadPage = loadPage,
        highlights = highlights[index],
        onZoomChange = { onZoom(index, it) },
        text = readable.getOrNull(index),
        selection = selected?.takeIf { it.page == index }?.words,
        onSelect = { words -> selected = words?.let { SelectedText(index, it) } },
        onLongPressWithoutText = { if (texts == null) onTextMissing() },
    )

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
                Page(index, inFront = pager.currentPage == index)
            }
            current = pager.currentPage
            // Cambiando pagina il testo scelto non si vede più.
            LaunchedEffect(current) { selected = selected?.takeIf { it.page == current } }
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
                    // La pagina ingrandita copre le vicine. Le maniglie passano sopra
                    // la pagina dopo, ma non sopra quella ingrandita.
                    val level = when (index) {
                        zoomedPage -> 2f
                        selected?.page -> 1f
                        else -> 0f
                    }
                    Box(Modifier.zIndex(level)) {
                        Page(index, inFront = first == index)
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

/** Le parole scelte e la pagina in cui stanno: si sceglie su una pagina alla volta. */
private data class SelectedText(val page: Int, val words: TextSelection)

/**
 * @param inFront vero per la pagina che si sta guardando
 * @param text il testo letto su questa pagina, null se manca
 * @param onSelect riceve le parole scelte, o null per chiudere la selezione
 */
@Composable
private fun PageContent(
    record: DocumentRecord,
    index: Int,
    preview: Bitmap?,
    inFront: Boolean,
    loadPage: suspend (Int) -> Bitmap?,
    highlights: PageHighlights?,
    onZoomChange: (Boolean) -> Unit,
    text: SelectableText?,
    selection: TextSelection?,
    onSelect: (TextSelection?) -> Unit,
    onLongPressWithoutText: () -> Unit,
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
        // Sul foglio A4 le posizioni del testo non corrispondono: niente selezione.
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
    val haptics = LocalHapticFeedback.current
    val pressSlack = with(LocalDensity.current) { PressSlack.toPx() }

    Zoomable(
        ratio = ratio,
        onZoomChange = onZoomChange,
        onTap = { onSelect(null) },
        onLongPress = { point, page ->
            if (text == null) {
                onLongPressWithoutText()
            } else {
                val onImage = page.toPage(point) * text.imageWidth.toFloat()
                val word = text.wordAt(onImage.x, onImage.y, page.toPage(pressSlack) * text.imageWidth)
                if (word != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSelect(word?.let { TextSelection(it, it) })
            }
        },
        overlay = { page, visible ->
            if (text != null && selection != null) SelectionLayer(text, selection, page, visible, onSelect)
        },
    ) {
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
            val path = q.toPath { x, y -> Offset(x, y) * k }
            val isCurrent = i == highlights.current
            drawPath(path, if (isCurrent) strong else fill)
            if (isCurrent) drawPath(path, edge, style = Stroke(width = 2.dp.toPx()))
        }
    }
}
