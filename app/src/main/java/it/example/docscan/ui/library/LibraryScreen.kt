package it.example.docscan.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.SelectionBar
import it.example.docscan.ui.SelectionMark
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.data.FolderKey
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.LibraryFilter
import it.example.docscan.ui.LibraryUi
import it.example.docscan.ui.PaperThumb
import it.example.docscan.ui.Shelf
import it.example.docscan.ui.folderName
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.pageLabel
import it.example.docscan.ui.theme.BottomBar
import it.example.docscan.ui.theme.BottomFade
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.DangerContainer
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceGhost
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineDashed
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.data.CardStyle
import it.example.docscan.ui.theme.LocalCardStyle
import it.example.docscan.ui.theme.PaperStack1
import it.example.docscan.ui.theme.PaperStack2
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.SurfaceHigh
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextDisplay
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta
import it.example.docscan.ui.theme.WarnContainer
import it.example.docscan.ui.theme.WarnText

/** Schermata principale: ricerca, filtri, mensole e pulsante Scansiona. */
@Composable
fun LibraryScreen(
    library: LibraryUi,
    shelves: List<Shelf>,
    onQueryChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onToggleEditing: () -> Unit,
    onOpenDocument: (DocumentRecord) -> Unit,
    onDeleteFolder: (DocFolder) -> Unit,
    onMoveFolder: (DocFolder, Int) -> Unit,
    onRenameFolder: (DocFolder) -> Unit,
    onPurgeUnreadable: () -> Unit,
    onCreateFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFolder: (DocFolder) -> Unit,
    onDocumentActions: (DocumentRecord) -> Unit,
    onToggleSelected: (DocumentRecord) -> Unit,
    selectionActions: SelectionActions,
    onOpenTrash: () -> Unit,
    onScan: () -> Unit,
) {
    val selecting = library.selected.isNotEmpty()
    val totalPages = library.records.sumOf { it.pageCount }
    // Vero quando la tastiera occupa spazio, e l'inset è l'unico dato affidabile.
    // Si legge dentro un derivedStateOf perché durante l'animazione cambia a
    // ogni fotogramma: letto direttamente, ricomporrebbe tutta la schermata
    // sessanta volte al secondo per un risultato che non cambia.
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) {
        derivedStateOf { ime.getBottom(density) > 0 }
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Quando la tastiera si chiude, in qualunque modo, il campo perde il fuoco.
    // Altrimenti il cursore continuerebbe a lampeggiare in una barra in cui
    // nessuno sta più scrivendo.
    LaunchedEffect(imeVisible) {
        if (!imeVisible) focus.clearFocus()
    }

    // La barra della selezione sta in fondo, dove la tastiera la coprirebbe.
    LaunchedEffect(selecting) {
        if (selecting) keyboard?.hide()
    }

    // In modalità ricerca la barra prende il posto del titolo, anche a campo
    // vuoto: chi lo tocca vuole cercare.
    val searching = imeVisible || library.query.isNotBlank()

    /** Esce dalla ricerca: svuota il testo, toglie il fuoco e chiude la tastiera. */
    fun exitSearch() {
        onQueryChange("")
        focus.clearFocus()      // toglie il cursore lampeggiante
        keyboard?.hide()
    }

    Box(Modifier.fillMaxSize().background(Surface)) {
        Column(Modifier.fillMaxSize()) {
        // L'intestazione si ritira con un'animazione: 180 ms bastano a vedere
        // il movimento senza far aspettare. L'uscita è più rapida dell'entrata,
        // così toccando la barra la risposta sembra immediata.
        AnimatedVisibility(
            visible = !searching,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(90)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.library_title), fontSize = TextDisplay, color = OnSurface)
                    Text(
                        text = stringResource(
                            R.string.library_subtitle,
                            pluralStringResource(R.plurals.scan_count, library.records.size, library.records.size),
                            pluralStringResource(R.plurals.page_count, totalPages, totalPages),
                        ),
                        fontSize = TextLabel,
                        color = OnSurfaceFaint,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                EditToggle(editing = library.editing, onClick = onToggleEditing)
                Spacer(Modifier.width(6.dp))
                // Ancorato al bordo, così la pillola "Fine" si allarga verso
                // sinistra e l'ingranaggio resta fermo.
                SettingsButton(enabled = !library.editing, onClick = onOpenSettings)
            }
        }

        if (library.unreadable.isNotEmpty()) {
            UnreadableBanner(library.unreadable.size, onPurgeUnreadable)
        }

        SearchField(library.query, searching, onQueryChange, ::exitSearch)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                bottom = if (selecting || (!imeVisible && library.query.isBlank())) 108.dp else 24.dp,
            ),
        ) {

            item {
                val chips = listOf(LibraryUi.FILTER_ALL to stringResource(R.string.filter_all)) +
                    library.folders.map { it.id to folderName(it) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                    // Le pastiglie sono già separate dal loro riquadro e possono
                    // stare strette. Le etichette senza riquadro hanno bisogno
                    // di più spazio, altrimenti si leggono come una frase sola.
                    horizontalArrangement = Arrangement.spacedBy(
                        if (LocalCardStyle.current == CardStyle.ROUNDED) 8.dp else 16.dp,
                    ),
                ) {
                    chips.forEach { (id, label) ->
                        LibraryFilter(
                            label = label,
                            selected = library.filter == id,
                            onClick = { onFilterChange(id) },
                        )
                    }
                }
            }

            // Il messaggio generale compare solo quando non c'è nulla da
            // mostrare. Se c'è una mensola vuota, lo dice lei, con il nome della
            // cartella. Prima del caricamento non compare, perché l'archivio
            // non è ancora stato letto.
            if (library.loaded && shelves.isEmpty() && !library.editing) {
                item { EmptyState(library.query.isNotBlank()) }
            }

            shelves.forEach { (folder, docs) ->
                item(key = folder.id) {
                    ShelfRow(
                        folder = folder,
                        docs = docs,
                        editing = library.editing &&
                            folder.id != FolderKey.RECENT &&
                            folder.id != FolderKey.SEARCH_RESULTS,
                        selected = library.selected,
                        onOpenDocument = if (selecting) onToggleSelected else onOpenDocument,
                        onDocumentActions = if (selecting) onToggleSelected else onDocumentActions,
                        onOpenFolder = { onOpenFolder(folder) },
                        onRename = { onRenameFolder(folder) },
                        // "Da ordinare" non si elimina perché raccoglie i
                        // documenti delle cartelle eliminate.
                        onDelete = if (folder.id != DocumentRepository.FOLDER_UNSORTED) {
                            { onDeleteFolder(folder) }
                        } else null,
                        onMoveUp = { onMoveFolder(folder, -1) },
                        onMoveDown = { onMoveFolder(folder, 1) },
                    )
                }
            }

            if (library.editing) {
                item { NewFolderButton(onCreateFolder) }
            }

            if (library.trash.isNotEmpty() && !searching && !library.editing && !selecting) {
                item { TrashRow(library.trash.size, onOpenTrash) }
            }
        }

        }

        // La barra in fondo scende quando la tastiera è aperta o c'è una
        // ricerca in corso. La condizione guarda la tastiera e non il testo,
        // così la barra scende appena si tocca il campo di ricerca.
        //
        // Scorre con gli stessi tempi dell'intestazione sopra: 180 ms per
        // entrare, 140 per uscire. Le due si muovono insieme, una verso l'alto
        // e una verso il basso, e la schermata sembra aprirsi per far posto ai
        // risultati.
        //
        // Non c'è dissolvenza: è una fascia piena appoggiata al bordo, e un
        // pieno che sbiadisce mentre si muove sembra un errore.
        AnimatedVisibility(
            visible = !searching && !selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(180)) { it },
            exit = slideOutVertically(tween(140)) { it },
        ) {
            ScanBar(onScan)
        }

        // Durante la selezione la barra delle azioni prende il posto di Scansiona,
        // anche in una ricerca.
        AnimatedVisibility(
            visible = selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(180)) { it },
            exit = slideOutVertically(tween(140)) { it },
        ) {
            SelectionBar(library.selected.size, selectionActions)
        }
    }
}

// ------------------------------------------------------------------ Sezioni

/** Passa fra modalità normale e modifica delle cartelle. */
@Composable
private fun EditToggle(editing: Boolean, onClick: () -> Unit) {
    if (editing) {
        Box(
            modifier = Modifier
                .height(38.dp)
                .clip(CornerRound)
                .background(Accent)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.done), fontSize = TextLabel, fontWeight = FontWeight.Medium, color = OnAccent)
        }
    } else {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CornerRound)
                .background(AccentContainer)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Edit, stringResource(R.string.manage_folders), Modifier.size(20.dp), OnAccentContainer)
        }
    }
}

/** Ingranaggio, spento durante la modifica. */
@Composable
private fun SettingsButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CornerRound)
            .border(1.dp, Outline, CornerRound)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = stringResource(R.string.settings),
            modifier = Modifier.size(20.dp),
            tint = if (enabled) OnSurfaceStrong else OnSurfaceGhost,
        )
    }
}

/**
 * Avviso sui file dell'archivio che non si riescono a leggere. Senza avviso,
 * quei documenti sparirebbero in silenzio.
 */
@Composable
private fun UnreadableBanner(count: Int, onPurge: () -> Unit) {
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(CornerMedium)
            .background(WarnContainer)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, null, Modifier.size(19.dp), WarnText)
            Spacer(Modifier.width(9.dp))
            Text(
                text = stringResource(
                    R.string.unreadable_title,
                    pluralStringResource(R.plurals.unreadable_count, count, count),
                ),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = WarnText,
            )
        }
        Text(
            text = stringResource(R.string.unreadable_body),
            fontSize = TextLabel,
            lineHeight = 17.sp,
            color = WarnText,
            modifier = Modifier.padding(top = 6.dp),
        )
        Box(
            modifier = Modifier
                .padding(top = 10.dp)
                .height(34.dp)
                .clip(CornerMedium)
                .border(1.dp, WarnText, CornerMedium)
                .clickable(onClick = onPurge)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.unreadable_action), fontSize = TextLabel, color = WarnText)
        }
    }
}

/** Campo di ricerca nel testo delle scansioni. */
@Composable
private fun SearchField(
    query: String,
    searching: Boolean,
    onQueryChange: (String) -> Unit,
    onExit: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val hairline = Outline

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = if (searching) 10.dp else 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // In ricerca la freccia prende il posto del titolo: è il modo più
        // diretto per uscire e lascia la parte alta ai risultati.
        AnimatedVisibility(
            visible = searching,
            enter = expandHorizontally(tween(180)) + fadeIn(tween(220)),
            exit = shrinkHorizontally(tween(140)) + fadeOut(tween(90)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackButton(
                    onClick = onExit,
                    size = 40.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(4.dp))
            }
        }

        // Il campo segue l'aspetto scelto per le carte. Con le arrotondate ha
        // un riquadro pieno. Con le sottolineate non ha contenitore, solo un
        // filetto sotto, come i filtri e le carte in quello stile.
        //
        // Il segnaposto resta visibile in entrambi i casi, perché senza
        // riquadro è l'unico segno che lì si può scrivere.
        val boxed = LocalCardStyle.current == CardStyle.ROUNDED
        Row(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .then(
                    if (boxed) {
                        Modifier
                            .clip(CornerRound)
                            .background(SurfaceContainer)
                            .padding(horizontal = 16.dp)
                    } else {
                        Modifier.drawBehind {
                            val y = size.height - 1.dp.toPx()
                            drawLine(
                                color = hairline,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.Search, null, Modifier.size(20.dp), OnSurfaceVariant)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(stringResource(R.string.search_hint), fontSize = TextBody, color = OnSurfaceVariant)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    textStyle = TextStyle(fontSize = TextBody, color = OnSurface),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // La crocetta svuota il campo senza uscire dalla ricerca.
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CornerMedium)
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Close, null, Modifier.size(16.dp), OnSurfaceVariant)
                }
            }
        }
    }
}

/** Messaggio quando non c'è nulla da mostrare. */
@Composable
private fun EmptyState(searching: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Folder, null, Modifier.size(40.dp), Outline)
        Text(
            text = if (searching) stringResource(R.string.empty_no_results) else stringResource(R.string.empty_category),
            fontSize = TextBody,
            fontWeight = FontWeight.Medium,
            color = OnSurfaceStrong,
        )
        Text(
            text = if (searching) stringResource(R.string.empty_no_results_hint)
            else stringResource(R.string.empty_category_hint),
            fontSize = TextLabel,
            color = OnSurfaceVariant,
        )
    }
}

/** Una cartella con i suoi documenti in orizzontale. */
@Composable
private fun ShelfRow(
    folder: DocFolder,
    docs: List<DocumentRecord>,
    editing: Boolean,
    /** Id dei documenti selezionati; nessuno fuori dalla selezione. */
    selected: Set<String>,
    onOpenDocument: (DocumentRecord) -> Unit,
    onDocumentActions: (DocumentRecord) -> Unit,
    onOpenFolder: () -> Unit,
    onRename: () -> Unit,
    /** Null per le cartelle che non si possono eliminare, che quindi non mostrano il pulsante. */
    onDelete: (() -> Unit)?,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = folderName(folder),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
                modifier = Modifier.clickable(enabled = !editing, onClick = onOpenFolder),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = docs.size.toString(),
                fontSize = TextLabel,
                color = OnSurfaceFaint,
            )
            Spacer(Modifier.weight(1f))
            if (editing) {
                SquareButton(Icons.Default.Edit, stringResource(R.string.rename_folder_action), onRename)
                Spacer(Modifier.width(6.dp))
                SquareButton(Icons.Default.KeyboardArrowUp, stringResource(R.string.move_up), onMoveUp)
                Spacer(Modifier.width(6.dp))
                SquareButton(Icons.Default.KeyboardArrowDown, stringResource(R.string.move_down), onMoveDown)
                if (onDelete != null) {
                    Spacer(Modifier.width(6.dp))
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CornerMedium)
                            .background(DangerContainer)
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Default.Delete, null, Modifier.size(17.dp), DangerText)
                        Text(stringResource(R.string.delete), fontSize = TextLabel, fontWeight = FontWeight.Medium, color = DangerText)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CornerMedium)
                        .clickable(onClick = onOpenFolder),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        stringResource(R.string.open_folder, folderName(folder)),
                        Modifier.size(20.dp),
                        OnSurfaceVariant,
                    )
                }
            }
        }

        if (docs.isEmpty()) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 14.dp)
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(CornerMedium)
                    .border(1.dp, Outline, CornerMedium),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.folder_empty),
                    fontSize = TextLabel,
                    color = OnSurfaceFaint,
                )
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(docs.size) { i ->
                    DocCard(
                        doc = docs[i],
                        selected = if (selected.isEmpty()) null else docs[i].id in selected,
                        onClick = { onOpenDocument(docs[i]) },
                        onLongClick = { onDocumentActions(docs[i]) },
                    )
                }
            }
        }
    }
}

/** Pulsante quadrato usato nella modalità modifica. */
@Composable
private fun SquareButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CornerMedium)
            .background(SurfaceHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(18.dp), OnSurfaceStrong)
    }
}

/**
 * Carta di un documento. Pressione lunga per il menu.
 *
 * @param selected se è selezionato, o null fuori dalla selezione
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocCard(doc: DocumentRecord, selected: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit) {
    val underlined = LocalCardStyle.current == CardStyle.UNDERLINED

    // I due stili decidono se la carta ha un contenitore. Con le arrotondate
    // le pagine stanno in un contenitore staccato dal fondo, con il nome
    // dentro. Con le sottolineate il contenitore non c'è, le pagine sono
    // squadrate e un filetto chiude l'elemento. La differenza deve vedersi a
    // colpo d'occhio, altrimenti l'impostazione non avrebbe senso.
    Column(
        Modifier
            .width(if (underlined) 104.dp else 118.dp)
            .then(if (underlined) Modifier else Modifier.clip(CornerMedium).background(SurfaceHigh))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { if (selected != null) this.selected = selected }
            .then(if (underlined) Modifier else Modifier.padding(7.dp)),
    ) {
        Box {
            val shape = if (underlined) RectangleShape else CornerSmall
            // I fogli dietro indicano quante pagine ha il documento: nessuno con
            // una pagina, uno con due, due da tre in su. Una carta fronte e
            // retro sta su un solo foglio A4 e conta come una pagina.
            val sheets = if (doc.isSheet) 1 else doc.pageFiles.size
            if (sheets >= 3) {
                Box(
                    Modifier
                        .padding(start = 5.dp, top = 6.dp)
                        .size(width = 104.dp, height = 132.dp)
                        .clip(shape)
                        .background(PaperStack2),
                )
            }
            if (sheets >= 2) {
                Box(
                    Modifier
                        .padding(start = 3.dp, top = 3.dp)
                        .size(width = 104.dp, height = 132.dp)
                        .clip(shape)
                        .background(PaperStack1),
                )
            }
            PaperThumb(
                kind = doc.kind,
                shape = shape,
                modifier = Modifier.size(width = 104.dp, height = 138.dp),
            )
            if (selected != null) SelectionMark(selected, Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        Text(
            text = doc.title,
            fontSize = TextLabel,
            fontWeight = FontWeight.Medium,
            color = OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp),
        )
        Text(
            text = "${doc.pageLabel()} · ${formatDate(doc.createdAtEpochMs, "dMMM")}",
            fontSize = TextMeta,
            color = OnSurfaceFaint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (underlined) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Outline),
            )
        }
    }
}

/** Pulsante tratteggiato per creare una cartella. */
@Composable
private fun NewFolderButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(56.dp)
            .clip(CornerMedium)
            .border(1.dp, OutlineDashed, CornerMedium)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Default.CreateNewFolder, null, Modifier.size(22.dp), Accent)
        Text(stringResource(R.string.new_folder), fontSize = TextBody, fontWeight = FontWeight.Medium, color = Accent)
    }
}

/** Riga in fondo alla libreria che apre il cestino. Compare solo se contiene qualcosa. */
@Composable
private fun TrashRow(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CornerMedium)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Delete, null, Modifier.size(20.dp), OnSurfaceVariant)
        Text(stringResource(R.string.trash), fontSize = TextBody, color = OnSurfaceStrong)
        Text(count.toString(), fontSize = TextLabel, color = OnSurfaceFaint)
    }
}

/** Barra in fondo con il pulsante Scansiona. */
@Composable
private fun ScanBar(onScan: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        // La lista continua sotto la barra. La dissolvenza lo fa capire, e senza
        // l'ultima riga sembrerebbe tagliata di netto.
        Box(Modifier.fillMaxWidth().height(20.dp).background(BottomFade))
        Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .background(BottomBar),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .height(56.dp)
                    .clip(CornerRound)
                    .background(Accent)
                    .clickable(onClick = onScan)
                    .padding(start = 22.dp, end = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Icon(Icons.Default.CameraAlt, null, Modifier.size(25.dp), OnAccent)
                Text(stringResource(R.string.scan), fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnAccent)
            }
        }
    }
}
