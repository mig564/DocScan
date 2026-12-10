package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.AccentColor
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.AppSettings
import it.example.docscan.data.CardStyle
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.ThemeMode
import kotlinx.coroutines.flow.update

/** Impostazioni: lette all'avvio, salvate a ogni modifica. */
class SettingsController(
    private val ctx: ControllerContext,
    private val store: SettingsStore,
) {

    /**
     * Carica le impostazioni salvate. Sincrona: il tema serve prima del primo
     * frame, altrimenti l'app lampeggerebbe in chiaro prima di passare allo scuro.
     */
    fun load() = ctx.state.update { it.copy(settings = store.load()) }

    fun openSettings() = ctx.updateDialogs { copy(showSettings = true) }

    fun closeSettings() = ctx.updateDialogs { copy(showSettings = false) }

    fun setLanguage(language: AppLanguage) = updateSettings { copy(language = language) }

    fun setThemeMode(mode: ThemeMode) = updateSettings { copy(themeMode = mode) }

    fun setAccent(accent: AccentColor) = updateSettings { copy(accent = accent) }

    fun setCardStyle(style: CardStyle) = updateSettings { copy(cardStyle = style) }

    /** [label] arriva già leggibile dall'Activity, che sa interrogare SAF. */
    fun setDefaultFolder(uri: Uri, label: String) {
        updateSettings { copy(defaultFolderUri = uri.toString(), defaultFolderLabel = label) }
        ctx.toast(ctx.strings.get(R.string.msg_default_folder, label))
    }

    /**
     * Dimentica la cartella predefinita. Il permesso SAF resta valido per il
     * sistema, ma l'app torna a chiedere la destinazione ogni volta.
     */
    fun clearDefaultFolder() = updateSettings { copy(defaultFolderUri = null, defaultFolderLabel = null) }

    /** Cartella fissa per le esportazioni, o null: allora si apre il selettore. */
    fun defaultFolderUri(): String? = ctx.state.value.settings.defaultFolderUri

    private fun updateSettings(transform: AppSettings.() -> AppSettings) {
        val next = ctx.state.value.settings.transform()
        store.save(next)
        ctx.state.update { it.copy(settings = next) }
    }
}
