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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import it.example.docscan.ui.BottomSheet
import it.example.docscan.ui.ExportStage
import it.example.docscan.ui.PaperThumb
import it.example.docscan.ui.PendingScan
import it.example.docscan.ui.folderName
import it.example.docscan.ui.pendingPageLabel
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnAccent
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
import it.example.docscan.ui.theme.TextTitle

// Altezze della fascia in fondo, dichiarate qui e non misurate a runtime.
// Lo spazio che la colonna riserva sotto di sé deve restare identico anche
// quando i due pulsanti spariscono: se lo ricavassimo dalla fascia com'è
// disegnata in quel momento, all'apertura della tastiera l'anteprima si
// riallargherebbe di colpo, ed è esattamente il salto da evitare.
private val FileNameFieldHeight = 58.dp   // 6.dp di stacco sopra + 52.dp di campo
private val BottomActionsHeight = 76.dp   // 8.dp sopra + 54.dp di pulsanti + 14.dp sotto
private val BottomBarHeight = FileNameFieldHeight + BottomActionsHeight

/**
 * Stacco fra il campo del nome e il bordo alto della tastiera.
 * Puoi alzarlo fino a 76.dp senza toccare altro: oltre quel valore la fascia
 * diventa più alta dello spazio riservato in fondo alla colonna e comincia a
 * coprire i controlli sopra.
 */
private val KeyboardGap = 7.dp

/**
 * Durata della comparsa e della scomparsa dei due pulsanti.
 *
 * Sta sotto ai ~250ms dell'animazione di sistema della tastiera: i pulsanti
 * devono essere già a posto quando la tastiera finisce di scendere, non
 * arrivare buoni ultimi.
 */
private const val BandAnimationMillis = 200

/** Revisione dopo la scansione: anteprima, nome file, salvataggio. */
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
    // Lo stato "sto rinominando" si accende con il fuoco del campo, che cambia
    // di colpo al tocco, e non con l'ingombro della tastiera: l'inset cresce
    // durante l'animazione, e per qualche fotogramma i controlli sarebbero già
    // spariti senza che l'altezza si sia ridotta, con un salto dell'anteprima.
    //
    // Si spegne invece solo con la tastiera scesa del tutto, mai con il fuoco:
    // vedi il commento sul campo più in basso.
    var renaming by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Torniamo a leggere l'ingombro della tastiera, non isImeVisible. La
    // differenza è il momento: isImeVisible cambia al primo fotogramma della
    // discesa, l'inset arriva a zero solo alla fine. E l'attesa qui serve. Se
    // "renaming" si spegne subito, i pulsanti si riaprono mentre la tastiera li
    // sta ancora scavalcando scendendo, e l'animazione la vedi solo a metà,
    // dietro la tastiera: sembra che non ci sia. Aspettando che la tastiera
    // abbia finito di scendere, i pulsanti si riaprono a schermo libero.
    // Il derivedStateOf serve perché durante la discesa l'inset cambia a ogni
    // fotogramma: senza, la schermata si ricomporrebbe sessanta volte al
    // secondo per una risposta che è sempre la stessa.
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) {
        derivedStateOf { ime.getBottom(density) > 0 }
    }

    // Tastiera scesa del tutto: fuoco via, così il cursore smette di lampeggiare,
    // e "renaming" spento, che è quello che fa partire l'animazione della fascia.
    // Con una tastiera a schermo è l'unico punto in cui "renaming" si spegne: ci
    // passano la freccia in alto, il back di sistema e il tasto d'invio, quindi
    // l'animazione è la stessa in tutti e tre i casi.
    LaunchedEffect(imeVisible) {
        if (!imeVisible) {
            focus.clearFocus()
            renaming = false
        }
    }

    // Uscita dalla rinomina. Finché la tastiera c'è non spegne "renaming" da sé:
    // si limita a chiuderla e lascia che sia la discesa a farlo, come quando la
    // chiudi tu. È da qui che passano la freccia in alto, il back di sistema e
    // il tasto d'invio, e per questo l'animazione è la stessa in tutti i casi.
    // L'ordine conta: prima si toglie il fuoco e poi si nasconde la tastiera.
    // Al contrario, il campo ancora acceso richiamerebbe subito la tastiera:
    // l'inset non scenderebbe mai a zero e la freccia non farebbe nulla.
    fun stopRenaming() {
        // Se la tastiera non è alzata non ci sarà nessuna discesa a spegnere la
        // rinomina: capita con una tastiera fisica collegata, dove l'inset resta
        // a zero. In quel caso chiudiamo qui, altrimenti i pulsanti resterebbero
        // nascosti per sempre.
        if (!imeVisible) renaming = false
        focus.clearFocus(force = true)
        keyboard?.hide()
    }

    // Il back di sistema, mentre rinomini, chiude la tastiera come la freccia.
    BackHandler(enabled = renaming) { stopRenaming() }

    Box(Modifier.fillMaxSize().background(SurfaceDim)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                pending = pending,
                busy = busy,
                renaming = renaming,
                // Durante la rinomina la freccia chiude la tastiera invece di
                // uscire: è il passo indietro più vicino, e uscire dalla
                // revisione con un tocco solo sarebbe troppo facile per sbaglio.
                // Fuori dalla rinomina torna a essere la freccia di sempre.
                onBack = { if (renaming) stopRenaming() else onBack() },
            )

            // L'anteprima riempie lo spazio fra barra e controlli. Non serve
            // più congelarne l'altezza: la tastiera non tocca questa colonna,
            // quindi non c'è nulla da cui difendersi.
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
                                .align(Alignment.CenterHorizontally),
                        )
                        Text(
                            text = stringResource(R.string.a4_caption, fmt.label),
                            fontSize = TextMeta,
                            color = OnSurfaceFaint,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    else -> PagePreview(pending, busy)
                }
            }

            // I controlli restano visibili anche mentre rinomini: nasconderli
            // libererebbe spazio un istante prima che la tastiera lo tolga, e
            // il layout salterebbe. Per fare posto al campo bastano i due
            // pulsanti in fondo.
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

            // Spazio riservato alla fascia in fondo, che è disegnata a parte.
            // È sempre lo stesso, anche mentre i pulsanti sono nascosti: così
            // niente di ciò che sta sopra si muove quando appare la tastiera.
            Spacer(Modifier.height(BottomBarHeight))
        }

        // La fascia sale con la tastiera, il contenuto dietro no: è il motivo
        // per cui sta fuori dalla colonna e si posiziona da sola in fondo.
        if (pending != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    // Il fondo pieno serve solo quando la fascia sale sopra
                    // l'anteprima: senza, il campo galleggerebbe sopra la
                    // pagina e si leggerebbe male.
                    .background(SurfaceDim),
            ) {
                FileNameField(
                    name = pending.fileName,
                    onChange = onFileNameChange,
                    onDone = { stopRenaming() },
                    // Il fuoco accende la rinomina ma non la spegne. Uscendo si
                    // toglie il fuoco a mano: se "renaming" lo seguisse si
                    // spegnerebbe con la tastiera ancora alzata, e la fascia si
                    // riaprirebbe dietro di lei. "renaming" si spegne solo a
                    // tastiera scesa, così tutte le uscite animano allo stesso modo.
                    onFocused = { renaming = true },
                )
                // Lo stacco dalla tastiera si richiude mentre i pulsanti si
                // riaprono: due animazioni della stessa durata, così il campo
                // scende con la tastiera e risale dentro la fascia in un
                // movimento solo. Vale in tutte le uscite, compresa la freccia
                // in alto: passano tutte dalla discesa della tastiera, quindi
                // partono nello stesso momento e si vedono per intero.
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

// -------------------------------------------------------------------- Parti

/** Attesa durante il riconoscimento del testo. */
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

/** Barra con il numero di pagine acquisite. */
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
                        // Le pagine compaiono subito: alla prima lettura non è
                        // ancora una "rilettura".
                        busy && !pending.analyzed -> stringResource(R.string.review_reading)
                        busy -> stringResource(R.string.review_rereading, pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided))
                        else -> stringResource(R.string.review_enhanced, pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided))
                    },
                    fontSize = TextLabel,
                    color = OnSurfaceVariant,
                )
            }
        }

    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
}

/** Anteprima della pagina selezionata, decodificata ridotta. */
@Composable
private fun PagePreview(pending: PendingScan, busy: Boolean) {
    val context = LocalContext.current
    val uri = pending.selectedUri
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        bitmap = uri?.let { Images.decodeSampled(context, it, 900) }
    }

    Box(contentAlignment = Alignment.Center) {
        // Il rapporto lo detta la scansione, non un valore fisso: un foglio
        // orizzontale o un ritaglio stretto verrebbero altrimenti incorniciati
        // in un rettangolo che non è il loro.
        val ratio = bitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: 0.72f
        Box(
            modifier = Modifier
                .padding(vertical = 8.dp)
                .fillMaxHeight(0.96f)
                .aspectRatio(ratio)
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
                PaperThumb(pending.kind, Modifier.fillMaxSize())
            }
        }

        // Senza contatore, con otto pagine si perde il conto di dove si è.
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
                    // Cifre a larghezza fissa: il contatore non cambia larghezza sfogliando.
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

/** Striscia delle pagine acquisite, con la piastrella finale per aggiungerne. */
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

/** Miniatura di una pagina nel nastro laterale. */
@Composable
private fun PageThumb(index: Int, selected: Boolean, pending: PendingScan, onClick: () -> Unit) {
    val context = LocalContext.current
    val uri = pending.pageUris.getOrNull(index)
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    // Miniature decodificate piccole: dieci pagine a piena risoluzione tenute
    // insieme in memoria farebbero saltare il processo.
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
 * Sotto le miniature: a sinistra la lettura del testo per questa scansione, a
 * destra "Rimuovi pagina" quando le pagine sono più di una. L'eliminazione è
 * scritta per esteso: una X minuscola sulla miniatura si preme per sbaglio.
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

/**
 * "Leggi il testo" per la sola scansione in revisione. Parte dall'impostazione:
 * spento, il documento si salva senza testo e con un PDF senza testo
 * selezionabile, ma più in fretta.
 */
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

/** Nome con cui il documento verrà salvato. */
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
                // Il tasto d'invio esce dalla rinomina passando per la stessa
                // uscita della freccia in alto e del back di sistema: una sola
                // strada, così l'animazione della fascia è identica nei tre casi.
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

/** Condividi e salva, affiancati. */
@Composable
private fun BottomActions(enabled: Boolean, onSave: () -> Unit, onShare: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(BottomActionsHeight)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Condividi è un'azione alla pari del salvataggio, non una
        // destinazione: sta accanto al pulsante, non sepolta nel foglio.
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

// ------------------------------------------------------------- Foglio salva

/** Pannello di salvataggio: destinazione, cartella, avanzamento. */
@Composable
private fun ExportSheet(
    pending: PendingScan,
    stage: ExportStage,
    folders: List<DocFolder>,
    onShowFolders: () -> Unit,
    onBackToDestinations: () -> Unit,
    onSaveToFolder: (DocFolder) -> Unit,
    onExportExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(
        onDismiss = onDismiss,
        dismissible = stage != ExportStage.BUSY,
        // Dalla scelta della cartella il back torna alle destinazioni invece di
        // chiudere: è un passo dentro il pannello, non un'uscita, e infatti non
        // ha bisogno di animazione perché il pannello resta dov'è.
        onBack = if (stage == ExportStage.FOLDERS) onBackToDestinations else null,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
    ) {
        // Altezza minima comune alle tre fasi, così il pannello non salta
        // passando da "dove salvo" a "quale cartella" a "sto salvando".
        Column(Modifier.heightIn(min = 248.dp)) {
            when (stage) {
                ExportStage.DESTINATIONS -> {
                    Text(stringResource(R.string.save_sheet_title, pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided)), fontSize = TextTitle, color = OnSurface)
                    Text(
                        stringResource(R.string.save_sheet_subtitle),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    DestinationRow(
                        icon = Icons.Default.Folder,
                        label = stringResource(R.string.dest_archive),
                        sub = stringResource(R.string.dest_archive_desc),
                        onClick = onShowFolders,
                    )
                    Spacer(Modifier.height(8.dp))
                    DestinationRow(
                        icon = Icons.Default.Download,
                        label = stringResource(R.string.dest_external),
                        sub = stringResource(R.string.dest_external_desc),
                        onClick = onExportExternal,
                    )
                    Text(
                        stringResource(R.string.save_sheet_note),
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }

                ExportStage.FOLDERS -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackButton(
                            onClick = onBackToDestinations,
                            size = 38.dp,
                            iconSize = 21.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.choose_folder), fontSize = TextTitle, color = OnSurface)
                            Text(stringResource(R.string.choose_folder_subtitle), fontSize = TextLabel, color = OnSurfaceVariant)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .heightIn(max = 186.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        folders.forEach { folder ->
                            DestinationRow(
                                icon = Icons.Default.Folder,
                                label = folderName(folder),
                                sub = stringResource(R.string.on_phone),
                                onClick = { onSaveToFolder(folder) },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(CornerMedium)
                                .border(1.dp, OutlineDashed, CornerMedium)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(Icons.Default.CreateNewFolder, null, Modifier.size(22.dp), Accent)
                            Text(stringResource(R.string.folders_from_archive), fontSize = TextBody, color = OnSurfaceFaint)
                        }
                    }
                }

                ExportStage.BUSY -> {
                    Text(stringResource(R.string.saving), fontSize = TextTitle, color = OnSurface)
                    Text(
                        "${pending.fileName}.pdf · ${pendingPageLabel(pending.pageCount, pending.scanMode.isTwoSided)}",
                        fontSize = TextLabel,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 20.dp),
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CornerSmall),
                        color = Accent,
                    )
                    Spacer(Modifier.height(26.dp))
                }

                ExportStage.CLOSED -> Unit
            }
        }
    }
}

/** Riga di una destinazione o di una cartella. */
@Composable
private fun DestinationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    sub: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(CornerMedium)
            .background(SurfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), Accent)
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnSurface)
            Text(sub, fontSize = TextLabel, color = OnSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(19.dp), OnSurfaceFaint)
    }
}
