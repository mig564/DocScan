package it.example.docscan.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.example.docscan.R
import it.example.docscan.data.AccentColor
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.AppSettings
import it.example.docscan.data.CardStyle
import it.example.docscan.data.PageScroll
import it.example.docscan.data.PdfMethod
import it.example.docscan.data.ThemeMode
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.ConfirmDialog
import it.example.docscan.ui.rememberOverlayPhase
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineControl
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.PaperSheen
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.SurfaceHigh
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle
import it.example.docscan.ui.theme.accentPreview

/**
 * Schermata impostazioni, a schermo intero e non come pannello a scomparsa:
 * con tante voci un pannello non avrebbe posto per un titolo e il suo
 * scorrimento litigherebbe con il trascinamento della maniglia.
 *
 * Copre la schermata sottostante con un fondo pieno, quindi non è trasparente e
 * non lascia passare i tocchi. Entra e esce scorrendo da destra, e il tasto
 * indietro di sistema lo intercetta lei per poter animare l'uscita prima di
 * avvisare il ViewModel.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentColor) -> Unit,
    onCardStyleChange: (CardStyle) -> Unit,
    onPageScrollChange: (PageScroll) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onReadTextChange: (Boolean) -> Unit,
    onPdfMethodChange: (PdfMethod) -> Unit,
    onPdfHideCardNumbersChange: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onClearFolder: () -> Unit,
    onAppLockChange: (Boolean) -> Unit,
    onHideScreensChange: (Boolean) -> Unit,
    onResetSettings: () -> Unit,
    appVersion: String,
    onBack: () -> Unit,
) {
    // Stessa meccanica dei pannelli: la chiusura è in due tempi, perché anche
    // qui il chiamante ci mostra con un `if` e ci toglierebbe dalla
    // composizione prima che l'uscita possa vedersi.
    val phase = rememberOverlayPhase(onClosed = onBack)

    // La categoria aperta, o null per l'elenco delle categorie. Si riparte
    // sempre dall'elenco quando le impostazioni si riaprono.
    var category by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }

    // Indietro: da una categoria all'elenco, dall'elenco fuori dalle impostazioni.
    val back: () -> Unit = { if (category != null) category = null else phase.close() }

    // Il ripristino passa da una conferma: un tocco sbagliato cancellerebbe
    // tutte le scelte fatte.
    var confirmReset by remember { mutableStateOf(false) }

    // Il back di sistema lo intercettiamo noi, per lo stesso motivo per cui lo
    // intercetta il pannello: passando dal ViewModel salterebbe l'animazione.
    // Questo BackHandler si registra dopo quello dell'Activity e ha quindi la
    // precedenza finché le impostazioni sono aperte.
    BackHandler { back() }

    AnimatedVisibility(
        visibleState = phase.state,
        // Entra da destra e se ne va da destra, come una schermata spinta sopra
        // la libreria: è la direzione che corrisponde alla freccia in alto a
        // sinistra con cui si torna indietro. Breve, come chiedevi: 200 per
        // entrare e 160 per uscire, in linea con il resto dell'app dove
        // chiudere è sempre più rapido di aprire.
        enter = slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { it },
        exit = slideOutHorizontally(tween(160, easing = FastOutLinearInEasing)) { it },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Surface)
                // È un sovrapposto, fuori dal Box di MainActivity che applica il
                // padding delle barre di sistema: lo applica da sé, così la barra
                // in alto non finisce sotto l'orologio né il fondo sotto la barra
                // di navigazione.
                .windowInsetsPadding(WindowInsets.systemBars)
                // Consuma i tocchi: sotto c'è ancora la libreria, e senza questo un
                // tap su una zona vuota arriverebbe a lei.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // Stesse misure della barra di Revisione e di Cartella (altezza 60dp,
            // rientro 8dp, titolo a 17sp, filetto sotto), così passando da una
            // schermata all'altra la freccia resta ferma.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BackButton(onClick = back)
                Text(
                    text = stringResource(category?.title ?: R.string.settings),
                    fontSize = TextSubtitle,
                    fontWeight = FontWeight.Medium,
                    color = OnSurface,
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))

            // Elenco delle categorie, o le impostazioni di quella aperta. Una
            // categoria entra da destra; tornando, l'elenco rientra da sinistra.
            AnimatedContent(
                targetState = category,
                modifier = Modifier.fillMaxWidth().weight(1f),
                transitionSpec = {
                    val forward = targetState != null
                    (slideInHorizontally(tween(200)) { if (forward) it else -it / 3 } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(tween(160)) { if (forward) -it / 3 else it } + fadeOut(tween(160)))
                },
                label = "categoria",
            ) { current ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 32.dp),
                ) {
                    when (current) {
                        null -> CategoryList(onOpen = { category = it })
                        SettingsCategory.APPEARANCE -> {
                            // ------------------------------------------------------- Tema
                            SectionLabel(stringResource(R.string.theme))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ThemeOption(
                                    icon = Icons.Default.LightMode,
                                    label = stringResource(R.string.theme_light),
                                    selected = settings.themeMode == ThemeMode.LIGHT,
                                    onClick = { onThemeChange(ThemeMode.LIGHT) },
                                    modifier = Modifier.weight(1f),
                                )
                                ThemeOption(
                                    icon = Icons.Default.DarkMode,
                                    label = stringResource(R.string.theme_dark),
                                    selected = settings.themeMode == ThemeMode.DARK,
                                    onClick = { onThemeChange(ThemeMode.DARK) },
                                    modifier = Modifier.weight(1f),
                                )
                                ThemeOption(
                                    icon = Icons.Default.PhoneAndroid,
                                    label = stringResource(R.string.theme_system),
                                    selected = settings.themeMode == ThemeMode.SYSTEM,
                                    onClick = { onThemeChange(ThemeMode.SYSTEM) },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(Modifier.height(22.dp))

                            // ------------------------------------------------------- Colore
                            SectionLabel(stringResource(R.string.accent_color))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AccentColor.entries.forEach { option ->
                                    AccentSwatch(
                                        accent = option,
                                        selected = settings.accent == option,
                                        onClick = { onAccentChange(option) },
                                    )
                                }
                            }

                            Spacer(Modifier.height(22.dp))

                            // -------------------------------------------------------- Schede
                            SectionLabel(stringResource(R.string.card_style))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CardStyleOption(
                                    label = stringResource(R.string.card_style_underlined),
                                    style = CardStyle.UNDERLINED,
                                    selected = settings.cardStyle == CardStyle.UNDERLINED,
                                    onClick = { onCardStyleChange(CardStyle.UNDERLINED) },
                                    modifier = Modifier.weight(1f),
                                )
                                CardStyleOption(
                                    label = stringResource(R.string.card_style_rounded),
                                    style = CardStyle.ROUNDED,
                                    selected = settings.cardStyle == CardStyle.ROUNDED,
                                    onClick = { onCardStyleChange(CardStyle.ROUNDED) },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(Modifier.height(22.dp))

                            // ----------------------------------------------- Scorrimento pagine
                            SectionLabel(stringResource(R.string.page_scroll))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoicePill(stringResource(R.string.page_scroll_horizontal), settings.pageScroll == PageScroll.HORIZONTAL,
                                    { onPageScrollChange(PageScroll.HORIZONTAL) }, Modifier.weight(1f))
                                ChoicePill(stringResource(R.string.page_scroll_vertical), settings.pageScroll == PageScroll.VERTICAL,
                                    { onPageScrollChange(PageScroll.VERTICAL) }, Modifier.weight(1f))
                            }

                            Spacer(Modifier.height(22.dp))

                            // ------------------------------------------------------- Lingua
                            SectionLabel(stringResource(R.string.language))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoicePill(stringResource(R.string.theme_system), settings.language == AppLanguage.SYSTEM,
                                    { onLanguageChange(AppLanguage.SYSTEM) }, Modifier.weight(1f))
                                ChoicePill(stringResource(R.string.language_italian), settings.language == AppLanguage.ITALIAN,
                                    { onLanguageChange(AppLanguage.ITALIAN) }, Modifier.weight(1f))
                                ChoicePill(stringResource(R.string.language_english), settings.language == AppLanguage.ENGLISH,
                                    { onLanguageChange(AppLanguage.ENGLISH) }, Modifier.weight(1f))
                            }
                        }
                        SettingsCategory.SCANNING -> {
                            SwitchRow(
                                title = stringResource(R.string.read_text_switch),
                                hint = stringResource(R.string.read_text_switch_hint),
                                checked = settings.readText,
                                onCheckedChange = onReadTextChange,
                            )
                        }
                        SettingsCategory.PDF -> {
                            // ---------------------------------------------------------- PDF
                            SectionLabel(stringResource(R.string.settings_pdf))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoicePill(stringResource(R.string.pdf_method_searchable), settings.pdfMethod == PdfMethod.SEARCHABLE,
                                    { onPdfMethodChange(PdfMethod.SEARCHABLE) }, Modifier.weight(1f))
                                ChoicePill(stringResource(R.string.pdf_method_classic), settings.pdfMethod == PdfMethod.CLASSIC,
                                    { onPdfMethodChange(PdfMethod.CLASSIC) }, Modifier.weight(1f))
                            }
                            Hint(
                                stringResource(
                                    if (settings.pdfMethod == PdfMethod.SEARCHABLE) R.string.pdf_method_searchable_hint
                                    else R.string.pdf_method_classic_hint,
                                ),
                            )

                            // Senza testo nel PDF, classico o senza lettura, la scelta sui
                            // numeri di carta non conta.
                            if (settings.pdfMethod == PdfMethod.SEARCHABLE && settings.readText) {
                                Spacer(Modifier.height(12.dp))
                                SwitchRow(
                                    title = stringResource(R.string.pdf_card_numbers),
                                    hint = stringResource(R.string.pdf_card_numbers_hint),
                                    checked = settings.pdfHideCardNumbers,
                                    onCheckedChange = onPdfHideCardNumbersChange,
                                )
                            }

                            Spacer(Modifier.height(22.dp))

                            // -------------------------------------------- Cartella predefinita
                            SectionLabel(stringResource(R.string.export_folder))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .height(62.dp)
                                    .clip(CornerMedium)
                                    .background(SurfaceContainer)
                                    .clickable(onClick = onPickFolder)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(Icons.Default.Folder, null, Modifier.size(22.dp), Accent)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = settings.defaultFolderLabel ?: stringResource(R.string.ask_every_time),
                                        fontSize = TextBody,
                                        fontWeight = FontWeight.Medium,
                                        color = OnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (settings.defaultFolderUri == null)
                                            stringResource(R.string.pick_folder_hint)
                                        else stringResource(R.string.change_folder_hint),
                                        fontSize = TextLabel,
                                        color = OnSurfaceVariant,
                                    )
                                }
                                if (settings.defaultFolderUri != null) {
                                    // Il pulsante si vede alto 32dp ma si tocca su 48:
                                    // il riquadro esterno è l'area di tocco.
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(CornerMedium)
                                            .clickable(onClick = onClearFolder),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .height(32.dp)
                                                .border(1.dp, OutlineControl, CornerMedium)
                                                .padding(horizontal = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(stringResource(R.string.reset), fontSize = TextLabel, color = OnSurfaceStrong)
                                        }
                                    }
                                }
                            }
                        }
                        SettingsCategory.PRIVACY -> {
                            SwitchRow(
                                title = stringResource(R.string.app_lock),
                                hint = stringResource(R.string.app_lock_hint),
                                checked = settings.appLock,
                                onCheckedChange = onAppLockChange,
                            )
                            Spacer(Modifier.height(10.dp))
                            SwitchRow(
                                title = stringResource(R.string.hide_screens),
                                hint = stringResource(R.string.hide_screens_hint),
                                checked = settings.hideScreens,
                                onCheckedChange = onHideScreensChange,
                            )
                        }
                        SettingsCategory.ABOUT -> {
                            Text(
                                stringResource(R.string.app_version, appVersion),
                                fontSize = TextBody,
                                color = OnSurface,
                            )
                            Hint(stringResource(R.string.about_components))
                            Box(
                                modifier = Modifier
                                    .padding(top = 16.dp)
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(CornerMedium)
                                    .border(1.dp, OutlineControl, CornerMedium)
                                    .clickable { confirmReset = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(stringResource(R.string.reset_settings), fontSize = TextBody, color = OnSurfaceStrong)
                            }
                            Hint(stringResource(R.string.reset_settings_hint))
                        }
                    }
                }
            }
        }
    }

    // Dopo la schermata, così il dialogo le sta sopra e il suo tasto indietro ha
    // la precedenza su quello delle impostazioni.
    if (confirmReset) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_reset_title),
            message = stringResource(R.string.confirm_reset_body),
            confirmLabel = stringResource(R.string.confirm_reset_action),
            onConfirm = {
                confirmReset = false
                onResetSettings()
            },
            onDismiss = { confirmReset = false },
        )
    }
}

// ------------------------------------------------------------------ Parti

/** Le categorie delle impostazioni, ognuna con la sua pagina. */
private enum class SettingsCategory(
    @StringRes val title: Int,
    @StringRes val summary: Int,
    val icon: ImageVector,
) {
    APPEARANCE(R.string.group_appearance, R.string.category_appearance_summary, Icons.Default.Palette),
    SCANNING(R.string.group_scanning, R.string.category_scanning_summary, Icons.Default.TextFields),
    PDF(R.string.group_pdf, R.string.category_pdf_summary, Icons.Default.PictureAsPdf),
    PRIVACY(R.string.group_privacy, R.string.category_privacy_summary, Icons.Default.Lock),
    ABOUT(R.string.group_about, R.string.category_about_summary, Icons.Default.Info),
}

/**
 * Un pulsante per categoria: icona, nome e cosa contiene, così si sa dove
 * cercare prima di entrare.
 */
@Composable
private fun CategoryList(onOpen: (SettingsCategory) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsCategory.entries.forEach { c ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CornerMedium)
                    .background(SurfaceContainer)
                    .clickable { onOpen(c) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(c.icon, null, Modifier.size(22.dp), Accent)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(c.title), fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnSurface)
                    Text(stringResource(c.summary), fontSize = TextLabel, color = OnSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), OnSurfaceVariant)
            }
        }
    }
}

/**
 * Titoletto di una sezione, in maiuscolo: si distingue dalla spiegazione sotto
 * per peso, spaziatura e un grigio più scuro, non solo per la grandezza.
 */
@Composable
private fun SectionLabel(text: String) {
    Text(text, fontSize = TextLabel, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp, color = OnSurfaceMid)
}

/**
 * Un'impostazione sì/no: titolo e spiegazione a sinistra, interruttore a
 * destra. Si tocca tutta la riga, e TalkBack la legge come un interruttore.
 */
@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CornerMedium)
            .background(SurfaceContainer)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnSurface)
            Text(hint, Modifier.padding(top = 3.dp), fontSize = TextLabel, color = OnSurfaceVariant)
        }
        // Senza un suo onCheckedChange: il tocco lo gestisce la riga, così
        // l'interruttore non diventa un secondo bersaglio per TalkBack.
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAccent,
                checkedTrackColor = Accent,
                checkedBorderColor = Accent,
                uncheckedThumbColor = OutlineControl,
                uncheckedTrackColor = Surface,
                uncheckedBorderColor = OutlineControl,
            ),
        )
    }
}

/** Riga di spiegazione sotto una scelta. */
@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(top = 6.dp), fontSize = TextLabel, color = OnSurfaceVariant)
}

/** Riquadro di scelta del tema. */
@Composable
private fun ThemeOption(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(76.dp)
            .clip(CornerMedium)
            .then(
                if (selected) Modifier.background(AccentContainer)
                else Modifier.border(1.dp, OutlineControl, CornerMedium),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (selected) OnAccentContainer else OnSurfaceStrong,
            )
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    null,
                    Modifier.size(13.dp),
                    OnAccentContainer,
                )
                Spacer(Modifier.width(3.dp))
            }
            Text(
                text = label,
                fontSize = TextLabel,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) OnAccentContainer else OnSurfaceStrong,
            )
        }
    }
}

/** Pillola di scelta a testo, una tra più opzioni: come le opzioni del tema, senza icona. */
@Composable
private fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(CornerMedium)
            .then(
                if (selected) Modifier.background(AccentContainer)
                else Modifier.border(1.dp, OutlineControl, CornerMedium),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = TextLabel,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) OnAccentContainer else OnSurfaceStrong,
        )
    }
}

/**
 * Pastiglia di scelta del colore.
 *
 * Mostra la tinta del tema attivo, non quella chiara: se scegli il blu di notte
 * devi vedere il blu che avrai di notte. L'anello di selezione è staccato dal
 * cerchio da un alone del colore di sfondo, altrimenti su un accento scuro non
 * si distinguerebbe dal cerchio stesso.
 */
@Composable
private fun AccentSwatch(accent: AccentColor, selected: Boolean, onClick: () -> Unit) {
    val tone = accentPreview(accent)
    val name = stringResource(
        when (accent) {
            AccentColor.RUST -> R.string.accent_rust
            AccentColor.BLUE -> R.string.accent_blue
            AccentColor.PLUM -> R.string.accent_plum
            AccentColor.GREEN -> R.string.accent_green
        },
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CornerRound)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CornerMedium)
                .then(if (selected) Modifier.border(2.dp, tone, CornerMedium) else Modifier)
                .padding(if (selected) 4.dp else 0.dp)
                .clip(CornerMedium)
                .background(tone),
        )
    }
}

/** Riquadro di scelta dello stile delle carte, con un fac-simile dentro. */
@Composable
private fun CardStyleOption(
    label: String,
    style: CardStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rounded = style == CardStyle.ROUNDED
    Column(
        modifier = modifier
            .height(92.dp)
            .clip(CornerMedium)
            .then(
                if (selected) Modifier.background(AccentContainer)
                else Modifier.border(1.dp, OutlineControl, CornerMedium),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Fac-simile della carta: un foglio e, nello stile sottolineato, il
        // filetto che lo chiude. Vedere la forma vale più di leggerne il nome.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = if (rounded) {
                Modifier.clip(CornerSmall).background(SurfaceHigh).padding(4.dp)
            } else {
                Modifier
            },
        ) {
            Box(
                Modifier
                    .size(width = 24.dp, height = 30.dp)
                    .clip(if (rounded) CornerSmall else RectangleShape)
                    .background(PaperSheen),
            )
            if (!rounded) {
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .size(width = 24.dp, height = 1.dp)
                        .background(if (selected) OnAccentContainer else Outline),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = label,
            fontSize = TextLabel,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) OnAccentContainer else OnSurfaceStrong,
        )
    }
}
