package it.example.docscan.ui.settings
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.AppSettings
import it.example.docscan.data.PageScroll
import it.example.docscan.data.ThemeMode
import it.example.docscan.ui.AnimatedDialog
import it.example.docscan.ui.BackButton
import it.example.docscan.ui.rememberOverlayPhase
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineControl
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Copre tutto lo schermo e intercetta il tasto indietro, per animare l'uscita prima
 * di avvisare il ViewModel.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onPageScrollChange: (PageScroll) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onPickFolder: () -> Unit,
    onClearFolder: () -> Unit,
    onAppLockChange: (Boolean) -> Unit,
    onHideScreensChange: (Boolean) -> Unit,
    appVersion: String,
    onBack: () -> Unit,
) {
    val phase = rememberOverlayPhase(onClosed = onBack)
    var open by rememberSaveable { mutableStateOf<OpenSetting?>(null) }

    BackHandler { phase.close() }

    AnimatedVisibility(
        visibleState = phase.state,
        enter = slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { it },
        exit = slideOutHorizontally(tween(160, easing = FastOutLinearInEasing)) { it },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Surface)
                // La schermata sta fuori dal Box di MainActivity che applica il
                // padding delle barre di sistema, quindi lo applica da sé.
                .windowInsetsPadding(WindowInsets.systemBars)
                // Consuma i tocchi, perché sotto c'è ancora la libreria e un tocco
                // su una zona vuota arriverebbe a lei.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BackButton(onClick = phase::close)
                Text(
                    text = stringResource(R.string.settings),
                    fontSize = TextSubtitle,
                    fontWeight = FontWeight.Medium,
                    color = OnSurface,
                )
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                ValueRow(stringResource(R.string.theme), stringResource(settings.themeMode.label)) {
                    open = OpenSetting.THEME
                }
                ValueRow(stringResource(R.string.language), stringResource(settings.language.label)) {
                    open = OpenSetting.LANGUAGE
                }
                ValueRow(stringResource(R.string.page_scroll), stringResource(settings.pageScroll.label)) {
                    open = OpenSetting.PAGE_SCROLL
                }
                ValueRow(
                    title = stringResource(R.string.export_folder),
                    value = settings.defaultFolderLabel ?: stringResource(R.string.ask_every_time),
                ) {
                    // Senza una cartella c'è una sola cosa da fare: sceglierla.
                    if (settings.defaultFolderUri == null) onPickFolder() else open = OpenSetting.EXPORT_FOLDER
                }
                Separator()
                SwitchRow(
                    title = stringResource(R.string.app_lock),
                    hint = stringResource(R.string.app_lock_hint),
                    checked = settings.appLock,
                    onCheckedChange = onAppLockChange,
                )
                SwitchRow(
                    title = stringResource(R.string.hide_screens),
                    hint = stringResource(R.string.hide_screens_hint),
                    checked = settings.hideScreens,
                    onCheckedChange = onHideScreensChange,
                )
                Separator()
                ValueRow(stringResource(R.string.about), stringResource(R.string.about_summary)) {
                    open = OpenSetting.ABOUT
                }
            }
        }
    }

    val close = { open = null }
    when (open) {
        OpenSetting.THEME -> ChoiceDialog(
            title = stringResource(R.string.theme),
            options = ThemeMode.entries,
            selected = settings.themeMode,
            label = { stringResource(it.label) },
            onSelect = onThemeChange,
            onClose = close,
        )
        OpenSetting.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.language),
            options = AppLanguage.entries,
            selected = settings.language,
            label = { stringResource(it.label) },
            onSelect = onLanguageChange,
            onClose = close,
        )
        OpenSetting.PAGE_SCROLL -> ChoiceDialog(
            title = stringResource(R.string.page_scroll),
            options = PageScroll.entries,
            selected = settings.pageScroll,
            label = { stringResource(it.label) },
            onSelect = onPageScrollChange,
            onClose = close,
        )
        OpenSetting.EXPORT_FOLDER -> AnimatedDialog(onDismiss = close) { handle ->
            DialogTitle(stringResource(R.string.export_folder))
            DialogAction(stringResource(R.string.choose_folder)) { handle.confirm { close(); onPickFolder() } }
            DialogAction(stringResource(R.string.ask_every_time)) { handle.confirm { close(); onClearFolder() } }
        }
        OpenSetting.ABOUT -> AnimatedDialog(onDismiss = close) {
            DialogTitle(stringResource(R.string.app_name))
            Text(stringResource(R.string.app_version, appVersion), fontSize = TextBody, color = OnSurface)
            Text(
                text = stringResource(R.string.about_components),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        null -> Unit
    }
}

/** La voce aperta in un riquadro sopra l'elenco. */
private enum class OpenSetting { THEME, LANGUAGE, PAGE_SCROLL, EXPORT_FOLDER, ABOUT }

private val ThemeMode.label: Int
    @StringRes get() = when (this) {
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
        ThemeMode.SYSTEM -> R.string.same_as_phone
    }

private val AppLanguage.label: Int
    @StringRes get() = when (this) {
        AppLanguage.SYSTEM -> R.string.same_as_phone
        AppLanguage.ITALIAN -> R.string.language_italian
        AppLanguage.ENGLISH -> R.string.language_english
    }

private val PageScroll.label: Int
    @StringRes get() = when (this) {
        PageScroll.HORIZONTAL -> R.string.page_scroll_horizontal
        PageScroll.VERTICAL -> R.string.page_scroll_vertical
    }

/** Una voce con sotto il valore attuale. */
@Composable
private fun ValueRow(title: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, fontSize = TextBody, color = OnSurface)
        Text(
            text = value,
            fontSize = TextLabel,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** Si tocca tutta la riga, e TalkBack la legge come un interruttore. */
@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = TextBody, color = OnSurface)
            Text(hint, Modifier.padding(top = 2.dp), fontSize = TextLabel, color = OnSurfaceVariant)
        }
        // L'interruttore non ha un suo onCheckedChange: il tocco lo gestisce la
        // riga, così TalkBack non lo legge come un secondo elemento.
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

@Composable
private fun Separator() {
    Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(OutlineSoft))
}

@Composable
private fun DialogTitle(text: String) {
    Text(
        text = text,
        fontSize = TextSubtitle,
        fontWeight = FontWeight.Medium,
        color = OnSurface,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun DialogAction(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CornerMedium).clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, fontSize = TextBody, color = OnSurface)
    }
}

/** Scelta fra più valori: un tocco sceglie e chiude. */
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onClose: () -> Unit,
) {
    AnimatedDialog(onDismiss = onClose) { handle ->
        DialogTitle(title)
        Column(Modifier.selectableGroup()) {
            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CornerMedium)
                        .selectable(selected = option == selected, role = Role.RadioButton) {
                            handle.confirm {
                                onClose()
                                onSelect(option)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(
                        selected = option == selected,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(selectedColor = Accent, unselectedColor = OutlineControl),
                    )
                    Text(label(option), fontSize = TextBody, color = OnSurface)
                }
            }
        }
    }
}
