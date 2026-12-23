package it.example.docscan.ui.review

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.data.Images
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.ExportStage
import it.example.docscan.ui.MissingPage
import it.example.docscan.ui.PendingScan
import it.example.docscan.ui.pendingPageLabel
import it.example.docscan.ui.sharedScan
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineDashed
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.SurfaceDim
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta
import it.example.docscan.ui.theme.TextSubtitle

// Altezze fisse della fascia in fondo: lo spazio riservato resta lo stesso anche
// quando i pulsanti spariscono, altrimenti all'apertura della tastiera l'anteprima
// si allargherebbe di colpo.
private val FileNameFieldHeight = 58.dp   // 6.dp di stacco sopra + 52.dp di campo
private val BottomActionsHeight = 76.dp   // 8.dp sopra + 54.dp di pulsanti + 14.dp sotto
private val BottomBarHeight = FileNameFieldHeight + BottomActionsHeight

/**
 * Stacco fra il campo del nome e la tastiera. Oltre 76.dp la fascia coprirebbe i
 * controlli sopra.
 */
private val KeyboardGap = 7.dp

/**
 * Più breve dell'animazione della tastiera (circa 250 ms), così i pulsanti sono già
 * a posto quando finisce di scendere.
 */
private const val BandAnimationMillis = 200

@Composable
fun ReviewScreen(
    pending: PendingScan?,
    busy: Boolean,
    exportStage: ExportStage,
    folders: List<DocFolder>,
    onBack: () -> Unit,
    onFileNameChange: (String) -> Unit,
    onOpenExport: () -> Unit,
    onCloseExport: () -> Unit,
    onShowFolders: () -> Unit,
    onBackToDestinations: () -> Unit,
    onSaveToFolder: (DocFolder) -> Unit,
    onExportExternal: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onRemovePage: (Int) -> Unit,
    onAddPages: () -> Unit,
    onShare: () -> Unit,
    onFitModeChange: (FitMode) -> Unit,
    onReadTextChange: (Boolean) -> Unit,
    captureLabel: String?,
) {
    // Si accende con il fuoco del campo, che cambia subito al tocco, e si spegne
    // solo a tastiera scesa del tutto.
    var renaming by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Si legge l'ingombro della tastiera e non isImeVisible, che cambia già
    // all'inizio della discesa: i pulsanti si riaprirebbero dietro la tastiera. Il
    // derivedStateOf evita di ricomporre la schermata a ogni fotogramma.
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) {
        derivedStateOf { ime.getBottom(density) > 0 }
    }

    // A tastiera scesa si toglie il fuoco e si spegne "renaming". Passano tutti da
    // qui: freccia in alto, tasto indietro e tasto d'invio.
    LaunchedEffect(imeVisible) {
        if (!imeVisible) {
            focus.clearFocus()
            renaming = false
        }
    }

    // Prima si toglie il fuoco, poi si nasconde la tastiera: nell'ordine inverso il
    // campo ancora attivo la richiamerebbe subito.
    fun stopRenaming() {
        // Con una tastiera fisica nessuna discesa spegnerà la rinomina, quindi si
        // chiude qui.
        if (!imeVisible) renaming = false
        focus.clearFocus(force = true)
        keyboard?.hide()
    }

    BackHandler(enabled = renaming) { stopRenaming() }

    Box(Modifier.fillMaxSize().background(SurfaceDim)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                pending = pending,
                busy = busy,
                renaming = renaming,
                // Durante la rinomina la freccia chiude la tastiera: uscire dalla
                // revisione sarebbe troppo facile per sbaglio.
                onBack = { if (renaming) stopRenaming() else onBack() },
            )

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val fmt = pending?.scanMode?.format
                when {
                    pending == null -> Loading()

                    fmt != null -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        A4Preview(
                            pageUris = pending.pageUris,
                            format = fmt,
                            fitMode = pending.fitMode,
                            modifier = Modifier
                                .weight(1f)
                                .align(Alignment.CenterHorizontally)
                                .sharedScan(),
                        )
                        Text(
                            text = stringResource(R.string.a4_caption),
                            fontSize = TextMeta,
                            color = OnSurfaceFaint,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    else -> PagePreview(pending, busy)
                }
            }

            // I controlli restano visibili anche durante la rinomina, altrimenti il
            // layout salterebbe.
            if (pending != null) {
                if (pending.scanMode.format != null) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (captureLabel != null) {
                            CaptureBackButton(captureLabel, onAddPages)
                        }
                        FitModeSelector(pending.fitMode, onFitModeChange)
                        ReadTextToggle(pending.readText, onReadTextChange)
                    }
                } else {
                    PageStrip(pending, onSelectPage, onAddPages)
                    PageActions(pending, onRemovePage, onReadTextChange)
                }
            }

            // Spazio riservato alla fascia in fondo, disegnata a parte.
            Spacer(Modifier.height(BottomBarHeight))
        }

        // La fascia sale con la tastiera mentre il contenuto dietro resta fermo,
        // per questo sta fuori dalla colonna e si posiziona da sola in fondo.
        if (pending != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    // Senza fondo pieno il campo si leggerebbe male sopra
                    // l'anteprima.
                    .background(SurfaceDim),
            ) {
                FileNameField(
                    name = pending.fileName,
                    onChange = onFileNameChange,
                    onDone = { stopRenaming() },
                    // Il fuoco accende la rinomina ma non la spegne: ci pensa la
                    // discesa della tastiera.
                    onFocused = { renaming = true },
                )
                // Stessa durata dei pulsanti, così il campo torna nella fascia in
                // un solo movimento.
                val gap by animateDpAsState(
                    targetValue = if (renaming) KeyboardGap else 0.dp,
                    animationSpec = tween(BandAnimationMillis),
                    label = "keyboardGap",
                )
                Spacer(Modifier.height(gap))
                AnimatedVisibility(
                    visible = !renaming,
                    enter = expandVertically(tween(BandAnimationMillis)) +
                        fadeIn(tween(BandAnimationMillis)),
                    exit = shrinkVertically(tween(BandAnimationMillis)) +
                        fadeOut(tween(BandAnimationMillis)),
                ) {
                    BottomActions(
                        enabled = !busy,
                        onSave = onOpenExport,
                        onShare = onShare,
                    )
                }
            }
        }

        if (pending != null && exportStage != ExportStage.CLOSED) {
            ExportSheet(
                pending = pending,
                stage = exportStage,
                folders = folders,
                onShowFolders = onShowFolders,
                onBackToDestinations = onBackToDestinations,
                onSaveToFolder = onSaveToFolder,
                onExportExternal = onExportExternal,
                onDismiss = onCloseExport,
            )
        }
    }
}

@Composable
private fun Loading() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircularProgressIndicator(color = Accent)
        Text(stringResource(R.string.review_reading), fontSize = TextLabel, color = OnSurfaceVariant)
    }
}

@Composable
private fun TopBar(
    pending: PendingScan?,
    busy: Boolean,
    renaming: Boolean,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .background(Surface)
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackButton(onClick = onBack)
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(
                    if (renaming) R.string.rename_file else R.string.review_title,
                ),
                fontSize = TextSubtitle,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
            )
            if (!renaming) {
                Text(
                    text = when {
                        pending == null -> "…"
                        busy && !pending.analyzed -> stringResource(R.string.review_reading)
                        busy -> stringResource(
                            R.string.review_rereading,
                            pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided),
                        )
                        else -> pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided)
                    },
                    fontSize = TextLabel,
                    color = OnSurfaceVariant,
                )
            }
        }

    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
}

@Composable
private fun PagePreview(pending: PendingScan, busy: Boolean) {
    val context = LocalContext.current
    val uri = pending.selectedUri
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        bitmap = uri?.let { Images.decodeSampled(context, it, 900) }
    }

    Box(contentAlignment = Alignment.Center) {
        // Le proporzioni vengono dalla scansione. Con un valore fisso, un foglio
        // orizzontale o un ritaglio stretto finirebbero in un rettangolo che
        // non è il loro.
        val ratio = bitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: 0.72f
        Box(
            modifier = Modifier
                .padding(vertical = 8.dp)
                .fillMaxHeight(0.96f)
                .aspectRatio(ratio)
                // Il documento salvato si apre sulla prima pagina.
                .then(if (pending.selectedPage == 0) Modifier.sharedScan() else Modifier)
                .clip(CornerSmall)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.page_number, pending.selectedPage + 1),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                MissingPage(Modifier.fillMaxSize())
            }
        }

        if (pending.pageCount > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 20.dp, end = 6.dp)
                    .clip(CornerMedium)
                    .background(Color(0xCC20201E))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "${pending.selectedPage + 1} / ${pending.pageCount}",
                    fontSize = TextMeta,
                    // Cifre a larghezza fissa, così il contatore non cambia larghezza sfogliando.
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    color = Color.White,
                )
            }
        }

        if (busy) {
            CircularProgressIndicator(
                color = Accent,
                modifier = Modifier.align(Alignment.BottomCenter).size(22.dp),
            )
        }
    }
}

@Composable
private fun PageStrip(pending: PendingScan, onSelectPage: (Int) -> Unit, onAddPages: () -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(pending.pageUris.size) { index ->
            PageThumb(
                index = index,
                selected = index == pending.selectedPage,
                pending = pending,
                onClick = { onSelectPage(index) },
            )
        }
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 46.dp, height = 60.dp)
                        .clip(CornerSmall)
                        .border(1.dp, OutlineDashed, CornerSmall)
                        .clickable(onClick = onAddPages),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Add, stringResource(R.string.add_pages), Modifier.size(22.dp), Accent)
                }
                Text(stringResource(R.string.add), fontSize = TextMeta, color = Accent)
            }
        }
    }
}

@Composable
private fun PageThumb(index: Int, selected: Boolean, pending: PendingScan, onClick: () -> Unit) {
    val context = LocalContext.current
    val uri = pending.pageUris.getOrNull(index)
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    // Le miniature si decodificano piccole, perché dieci pagine a piena
    // risoluzione in memoria farebbero chiudere il processo.
    LaunchedEffect(uri) {
        bitmap = uri?.let { Images.decodeSampled(context, it, 160) }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 60.dp)
                .clip(CornerSmall)
                .background(Color.White)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) Accent else Outline,
                    shape = CornerSmall,
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(R.string.page_number, index + 1),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = "${index + 1}",
            fontSize = TextMeta,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = if (selected) Accent else OnSurfaceFaint,
        )
    }
}

/**
 * "Rimuovi pagina" è scritto per esteso, perché una piccola X sulla miniatura si
 * preme per sbaglio.
 */
@Composable
private fun PageActions(pending: PendingScan, onRemovePage: (Int) -> Unit, onReadTextChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReadTextToggle(pending.readText, onReadTextChange)
        if (pending.pageCount <= 1) return@Row
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(CornerMedium)
                .clickable { onRemovePage(pending.selectedPage) }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Default.Delete, null, Modifier.size(17.dp), DangerText)
            Text(
                text = stringResource(R.string.remove_page),
                fontSize = TextLabel,
                fontWeight = FontWeight.Medium,
                color = DangerText,
            )
        }
    }
}

/** Vale per la sola scansione in revisione. Da spento il PDF non ha testo selezionabile. */
@Composable
private fun ReadTextToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CornerMedium)
            .then(if (on) Modifier.background(AccentContainer) else Modifier.border(1.dp, Outline, CornerMedium))
            .clickable { onChange(!on) }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (on) Icon(Icons.Default.Check, null, Modifier.size(16.dp), OnAccentContainer)
        Text(
            text = stringResource(R.string.review_read_text),
            fontSize = TextLabel,
            fontWeight = FontWeight.Medium,
            color = if (on) OnAccentContainer else OnSurfaceStrong,
        )
    }
}

@Composable
private fun FileNameField(
    name: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    onFocused: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FileNameFieldHeight)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp)
            .clip(CornerMedium)
            .background(SurfaceContainer)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Description, null, Modifier.size(20.dp), OnSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.file_name_label), fontSize = TextMeta, color = OnSurfaceVariant)
            BasicTextField(
                value = name,
                onValueChange = onChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                textStyle = TextStyle(fontSize = TextBody, color = OnSurface),
                cursorBrush = SolidColor(Accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFocused() },
            )
        }
    }
}

@Composable
private fun BottomActions(enabled: Boolean, onSave: () -> Unit, onShare: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(BottomActionsHeight)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .clip(CornerMedium)
                .border(1.dp, Outline, CornerMedium)
                .clickable(enabled = enabled, onClick = onShare)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Share, null, Modifier.size(20.dp), OnSurfaceStrong)
            Text(stringResource(R.string.share), fontSize = TextBody, color = OnSurfaceStrong)
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(CornerMedium)
                .background(if (enabled) Accent else Outline)
                .clickable(enabled = enabled, onClick = onSave),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        ) {
            Icon(Icons.Default.Save, null, Modifier.size(21.dp), if (enabled) OnAccent else Color.White)
            Text(
                stringResource(R.string.save_to_phone),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = if (enabled) OnAccent else Color.White,
            )
        }
    }
}
