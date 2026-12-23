package it.example.docscan.ui.review

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.FitMode
import it.example.docscan.data.Folder as DocFolder
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.ExportStage
import it.example.docscan.ui.PendingScan
import it.example.docscan.ui.pendingPageLabel
import it.example.docscan.ui.sharedScan
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceDim
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta
import it.example.docscan.ui.theme.TextSubtitle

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
            Spacer(Modifier.height(ReviewBarHeight))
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
