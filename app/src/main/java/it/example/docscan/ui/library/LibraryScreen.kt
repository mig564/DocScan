package it.example.docscan.ui.library
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.BarIcon
import it.example.docscan.ui.DocumentGroup
import it.example.docscan.ui.DocumentRow
import it.example.docscan.ui.EmptyMessage
import it.example.docscan.ui.GroupKind
import it.example.docscan.ui.LibraryUi
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.SelectionCommands
import it.example.docscan.ui.appLocale
import it.example.docscan.ui.documentGroups
import it.example.docscan.ui.folderName
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.pageLabel
import it.example.docscan.ui.rememberLast
import it.example.docscan.ui.rowMotion
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.BottomBar
import it.example.docscan.ui.theme.BottomBarHeight
import it.example.docscan.ui.theme.BottomFade
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextDisplay
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.WarnContainer
import it.example.docscan.ui.theme.WarnText

@Composable
fun LibraryScreen(
    library: LibraryUi,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    onQueryChange: (String) -> Unit,
    onOpenDocument: (DocumentRecord) -> Unit,
    onDocumentActions: (DocumentRecord) -> Unit,
    onOpenFolder: (Folder) -> Unit,
    onFolderActions: (Folder) -> Unit,
    onCreateFolder: () -> Unit,
    onPurgeUnreadable: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleSelected: (DocumentRecord) -> Unit,
    selectionActions: SelectionActions,
    onOpenTrash: () -> Unit,
    onScan: () -> Unit,
) {
    val selecting = library.selected.isNotEmpty()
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

    fun exitSearch() {
        onQueryChange("")
        focus.clearFocus()      // toglie il cursore lampeggiante
        keyboard?.hide()
    }

    // Riletta a ogni rientro: l'app può restare aperta per giorni, e "Oggi" cambia.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleResumeEffect(Unit) {
        now = System.currentTimeMillis()
        onPauseOrDispose { }
    }
    val locale = appLocale()
    val groups = remember(library.records, library.query, now, locale) { library.documentGroups(now, locale) }
    val foldersById = remember(library.folders) { library.folders.associateBy { it.id } }

    Box(Modifier.fillMaxSize().background(Surface)) {
        Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !searching,
                enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(90)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.library_title),
                        fontSize = TextDisplay,
                        color = OnSurface,
                        modifier = Modifier.weight(1f),
                    )
                    BarIcon(Icons.Default.Settings, stringResource(R.string.settings), onOpenSettings)
                }
            }

            if (library.unreadable.isNotEmpty()) {
                UnreadableBanner(library.unreadable.size, onPurgeUnreadable)
            }

            SearchField(library.query, searching, onQueryChange, ::exitSearch)

            // Prima del caricamento l'elenco non c'è, così poi compare intero invece
            // di riempirsi una riga alla volta.
            if (library.loaded) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = if (searching && !selecting) 24.dp else BottomBarHeight + 30.dp),
                ) {
                    if (library.query.isBlank()) {
                        item(key = "folders") {
                            FolderStrip(
                                modifier = Modifier.rowMotion(this),
                                folders = library.folders,
                                records = library.records,
                                loadThumb = loadThumb,
                                onOpen = onOpenFolder,
                                onActions = onFolderActions,
                                onCreate = onCreateFolder,
                            )
                        }
                    }

                    if (groups.isEmpty()) {
                        item(key = "empty") { EmptyState(library.query.isNotBlank()) }
                    }

                    groups.forEach { group ->
                        item(key = group.key, contentType = "group") { GroupLabel(group, Modifier.rowMotion(this)) }
                        items(group.docs, key = { it.id }, contentType = { "document" }) { doc ->
                            DocumentRow(
                                modifier = Modifier.rowMotion(this),
                                doc = doc,
                                detail = stringResource(
                                    R.string.document_detail,
                                    foldersById[doc.folderId]?.let { folderName(it) }.orEmpty(),
                                    doc.pageLabel(),
                                ),
                                showFolder = true,
                                selected = if (selecting) doc.id in library.selected else null,
                                loadThumb = loadThumb,
                                onClick = { if (selecting) onToggleSelected(doc) else onOpenDocument(doc) },
                                onActions = { if (selecting) onToggleSelected(doc) else onDocumentActions(doc) },
                            )
                        }
                    }

                    if (library.trash.isNotEmpty() && !searching && !selecting) {
                        item(key = "trash") { TrashRow(library.trash.size, onOpenTrash, Modifier.rowMotion(this)) }
                    }
                }
            }
        }

        // La barra scende appena si tocca la ricerca, con gli stessi tempi
        // dell'intestazione: la schermata sembra aprirsi per far posto ai
        // risultati.
        val barVisible = !searching || selecting
        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(180)) { it },
            exit = slideOutVertically(tween(140)) { it },
        ) {
            LibraryBar(rememberLast(selecting, barVisible), library.selected.size, selectionActions, onScan)
        }
    }
}

@Composable
private fun GroupLabel(group: DocumentGroup, modifier: Modifier = Modifier) {
    Text(
        text = when (group.kind) {
            GroupKind.TODAY -> stringResource(R.string.group_today)
            GroupKind.THIS_WEEK -> stringResource(R.string.group_this_week)
            GroupKind.RESULTS -> stringResource(R.string.group_results)
            GroupKind.MONTH -> formatDate(group.monthStartMs, "MMMMyyyy").replaceFirstChar { it.titlecase() }
        },
        fontSize = TextLabel,
        fontWeight = FontWeight.Medium,
        color = OnSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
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
                text = pluralStringResource(R.plurals.unreadable_count, count, count),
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

@Composable
private fun SearchField(
    query: String,
    searching: Boolean,
    onQueryChange: (String) -> Unit,
    onExit: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = if (searching) 10.dp else 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = searching,
            enter = expandHorizontally(tween(180)) + fadeIn(tween(220)),
            exit = shrinkHorizontally(tween(140)) + fadeOut(tween(90)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackButton(onClick = onExit)
                Spacer(Modifier.width(4.dp))
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .height(47.dp)
                .clip(CornerRound)
                .background(AccentContainer)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.Search, null, Modifier.size(22.dp), OnSurfaceMid)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(stringResource(R.string.search_hint), fontSize = TextBody, color = OnSurfaceMid)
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
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CornerMedium)
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Close, stringResource(R.string.clear_search), Modifier.size(18.dp), OnSurfaceMid)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(searching: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Folder, null, Modifier.size(40.dp), Outline)
        EmptyMessage(
            title = stringResource(if (searching) R.string.empty_no_results else R.string.empty_category),
            hint = stringResource(if (searching) R.string.empty_no_results_hint else R.string.empty_category_hint),
        )
    }
}

@Composable
private fun TrashRow(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CornerMedium)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Delete, null, Modifier.size(22.dp), OnSurfaceVariant)
        Text(stringResource(R.string.trash), fontSize = TextBody, color = OnSurfaceStrong)
        Text(count.toString(), fontSize = TextLabel, color = OnSurfaceFaint)
    }
}

/** Barra in fondo: resta ferma, e con la selezione cambia solo il contenuto. */
@Composable
private fun LibraryBar(selecting: Boolean, count: Int, selectionActions: SelectionActions, onScan: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(20.dp).background(BottomFade))
        Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
        // Prima esce un contenuto e poi entra l'altro, senza accavallarsi.
        AnimatedContent(
            targetState = selecting,
            transitionSpec = {
                (fadeIn(tween(130, delayMillis = 80)) + scaleIn(tween(130, delayMillis = 80), initialScale = 0.95f)) togetherWith
                    fadeOut(tween(80))
            },
            contentAlignment = Alignment.Center,
            label = "libraryBar",
            modifier = Modifier.fillMaxWidth().height(BottomBarHeight).background(BottomBar),
        ) { showCommands ->
            if (showCommands) {
                SelectionCommands(count, selectionActions)
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ScanButton(onScan) }
            }
        }
    }
}

@Composable
private fun ScanButton(onScan: () -> Unit) {
    Row(
        modifier = Modifier
            .height(62.dp)
            .clip(CornerRound)
            .background(Accent)
            .clickable(onClick = onScan)
            .padding(start = 22.dp, end = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(Icons.Default.CameraAlt, null, Modifier.size(26.dp), OnAccent)
        Text(stringResource(R.string.scan), fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnAccent)
    }
}
