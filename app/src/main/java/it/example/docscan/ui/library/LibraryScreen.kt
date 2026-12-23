package it.example.docscan.ui.library

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.ui.BarIcon
import it.example.docscan.ui.DocumentRow
import it.example.docscan.ui.LibraryUi
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.appLocale
import it.example.docscan.ui.documentGroups
import it.example.docscan.ui.folderName
import it.example.docscan.ui.pageLabel
import it.example.docscan.ui.rememberLast
import it.example.docscan.ui.rowMotion
import it.example.docscan.ui.theme.BottomBarHeight
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextDisplay
import it.example.docscan.ui.trash.trashIconPlace

@Composable
fun LibraryScreen(
    library: LibraryUi,
    playOpening: Boolean,
    onOpeningPlayed: () -> Unit,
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
    val opening = rememberOpeningMotion(playOpening, ready = library.loaded, onStarted = onOpeningPlayed)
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
                    AnimatedVisibility(
                        visible = library.trash.isNotEmpty() && !selecting,
                        enter = scaleIn(tween(180), initialScale = 0.6f) + fadeIn(tween(180)),
                        exit = scaleOut(tween(140), targetScale = 0.6f) + fadeOut(tween(90)),
                    ) {
                        BarIcon(
                            icon = Icons.Default.Delete,
                            description = stringResource(R.string.trash),
                            onClick = onOpenTrash,
                            modifier = Modifier.trashIconPlace(),
                        )
                    }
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
                                opening = opening,
                                loadThumb = loadThumb,
                                onOpen = onOpenFolder,
                                onActions = onFolderActions,
                                onCreate = onCreateFolder,
                            )
                        }
                    }

                    if (groups.isEmpty()) {
                        item(key = "empty") { EmptyState(library.query.isNotBlank(), Modifier.rowOpening(opening, 0)) }
                    }

                    var rows = 0
                    groups.forEach { group ->
                        val labelRow = rows
                        rows += group.docs.size + 1
                        item(key = group.key, contentType = "group") {
                            GroupLabel(group, Modifier.rowMotion(this).rowOpening(opening, labelRow))
                        }
                        itemsIndexed(
                            items = group.docs,
                            key = { _, doc -> doc.id },
                            contentType = { _, _ -> "document" },
                        ) { index, doc ->
                            DocumentRow(
                                modifier = Modifier.rowMotion(this).rowOpening(opening, labelRow + 1 + index),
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
                }
            }
        }

        // La barra scende appena si tocca la ricerca, con gli stessi tempi
        // dell'intestazione: la schermata sembra aprirsi per far posto ai
        // risultati.
        val barVisible = !searching || selecting
        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.BottomCenter).barOpening(opening),
            enter = slideInVertically(tween(180)) { it },
            exit = slideOutVertically(tween(140)) { it },
        ) {
            LibraryBar(rememberLast(selecting, barVisible), library.selected.size, selectionActions, onScan)
        }
    }
}
