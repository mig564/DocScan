package it.example.docscan.ui.detail

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.PageScroll
import it.example.docscan.ocr.DocumentSearch
import it.example.docscan.ocr.PageText
import it.example.docscan.ocr.SearchResult
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.pageLabel
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle
import it.example.docscan.ui.theme.ToastAccent
import it.example.docscan.ui.theme.ToastBg
import it.example.docscan.ui.theme.ToastText

/**
 * Documento aperto, con la pagina a tutto schermo. In alto ci sono il nome,
 * la lente per cercare nel testo e il menu ⋮ con gli altri comandi. Testo e
 * informazioni si aprono in pannelli dal basso.
 *
 * @param loadTexts testo per pagina con le posizioni, o null se non c'è
 * @param folderName nome della cartella del documento, già tradotto
 */
@Composable
fun DetailScreen(
    record: DocumentRecord,
    toast: String?,
    scroll: PageScroll,
    loadPage: suspend (Int) -> Bitmap?,
    loadTexts: suspend () -> List<PageText?>?,
    loadPdfSize: suspend () -> Long?,
    folderName: String,
    readingText: Boolean,
    onBack: () -> Unit,
    onReadText: () -> Unit,
    onOpenWith: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditPages: () -> Unit,
    onDelete: () -> Unit,
) {
    var texts by remember(record.id) { mutableStateOf<List<PageText?>?>(null) }
    // Distingue "non ancora caricato" da "il documento non ha le posizioni".
    var textsLoaded by remember(record.id) { mutableStateOf(false) }
    LaunchedEffect(record.id, record.textRead, record.modifiedAtEpochMs) {
        texts = loadTexts()
        textsLoaded = true
    }

    var menuOpen by remember { mutableStateOf(false) }
    var textOpen by remember(record.id) { mutableStateOf(false) }
    var infoOpen by remember(record.id) { mutableStateOf(false) }
    // "Leggi testo" su un documento non letto avvia la lettura e poi apre il pannello.
    var openTextWhenRead by remember(record.id) { mutableStateOf(false) }
    LaunchedEffect(readingText, record) {
        if (openTextWhenRead && !readingText) {
            // A lettura finita il pannello si apre solo se è riuscita.
            openTextWhenRead = false
            if (record.textRead) textOpen = true
        }
    }
    val showText: () -> Unit = {
        if (record.textRead) {
            textOpen = true
        } else {
            openTextWhenRead = true
            onReadText()
        }
    }

    var searching by remember(record.id) { mutableStateOf(false) }
    var query by remember(record.id) { mutableStateOf("") }
    var hitIndex by remember(record.id) { mutableIntStateOf(0) }
    val result = remember(texts, query) { DocumentSearch.find(texts, query) }
    val hits = (result as? SearchResult.Hits)?.hits.orEmpty()
    LaunchedEffect(query) { hitIndex = 0 }
    val currentHit = if (searching) hits.getOrNull(hitIndex) else null
    // Sul foglio A4 delle carte le posizioni non corrispondono, quindi niente riquadri.
    val highlights = remember(searching, hits, hitIndex, texts, record.isSheet) {
        if (!searching || record.isSheet) emptyMap() else searchHighlights(texts, hits, hitIndex)
    }
    val closeSearch: () -> Unit = {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching) { closeSearch() }

    Box(Modifier.fillMaxSize().background(Surface)) {
        Column(Modifier.fillMaxSize()) {
            if (searching) {
                SearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    position = if (result is SearchResult.Hits && query.isNotBlank()) hitIndex to hits.size else null,
                    onPrevious = { if (hits.isNotEmpty()) hitIndex = (hitIndex - 1 + hits.size) % hits.size },
                    onNext = { if (hits.isNotEmpty()) hitIndex = (hitIndex + 1) % hits.size },
                    onClose = closeSearch,
                )
            } else {
                DetailTopBar(
                    record = record,
                    menuOpen = menuOpen,
                    onBack = onBack,
                    onSearch = { searching = true },
                    onMenu = { menuOpen = it },
                ) {
                    DocumentMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        textAvailable = record.textRead,
                        onOpenWith = onOpenWith,
                        onShare = onShare,
                        onRename = onRename,
                        onMove = onMove,
                        onEditPages = onEditPages,
                        onText = showText,
                        onInfo = { infoOpen = true },
                        onDelete = onDelete,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))

            PageViewer(
                record = record,
                scroll = scroll,
                loadPage = loadPage,
                highlights = highlights,
                targetPage = currentHit?.page,
                targetKey = if (searching) hitIndex to query else null,
                modifier = Modifier.weight(1f),
            )

            if (searching) {
                when {
                    !record.textRead -> SearchNote(
                        stringResource(R.string.text_not_read_short),
                        stringResource(R.string.menu_read_text),
                        readingText,
                        onRead = onReadText,
                    )
                    textsLoaded && result is SearchResult.NotAvailable -> SearchNote(
                        stringResource(R.string.search_needs_reading),
                        stringResource(R.string.reread),
                        readingText,
                        onRead = onReadText,
                    )
                }
            }
        }

        val message = when {
            readingText -> stringResource(R.string.reading_text)
            else -> toast
        }
        if (message != null) {
            Toast(message, Modifier.align(Alignment.BottomCenter))
        }
    }

    if (textOpen) {
        TextSheet(
            record = record,
            pages = texts,
            loaded = textsLoaded,
            readingText = readingText,
            onReread = onReadText,
            onDismiss = { textOpen = false },
        )
    }
    if (infoOpen) {
        InfoSheet(record, folderName, loadPdfSize, onDismiss = { infoOpen = false })
    }
}

/** Barra con indietro, nome del documento, lente e menu ⋮. */
@Composable
private fun DetailTopBar(
    record: DocumentRecord,
    menuOpen: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onMenu: (Boolean) -> Unit,
    menu: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BackButton(onClick = onBack)
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(
                text = record.title,
                fontSize = TextSubtitle,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.detail_subtitle, record.pageLabel(), formatDate(record.createdAtEpochMs, "dMMMyyyy")),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
        }
        BarIcon(Icons.Default.Search, stringResource(R.string.search_in_document), true, onSearch)
        // Il menu si ancora a questo riquadro, così si apre sotto il pulsante ⋮.
        Box {
            BarIcon(Icons.Default.MoreVert, stringResource(R.string.more_actions), true) { onMenu(!menuOpen) }
            menu()
        }
    }
}

/** Riga in fondo durante la ricerca, quando nel documento non si può cercare. */
@Composable
private fun SearchNote(text: String, action: String, reading: Boolean, onRead: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(SurfaceContainer)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(text, fontSize = TextLabel, color = OnSurfaceStrong)
        OutlinedAction(
            label = if (reading) stringResource(R.string.reading_text) else action,
            enabled = !reading,
            onClick = onRead,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** Messaggio temporaneo in fondo allo schermo. */
@Composable
internal fun Toast(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 22.dp)
            .height(52.dp)
            .clip(CornerMedium)
            .background(ToastBg)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Default.Save, null, Modifier.size(20.dp), ToastAccent)
        Text(
            text = message,
            fontSize = TextLabel,
            color = ToastText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
