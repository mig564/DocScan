package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.AccentColor
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.AppSettings
import it.example.docscan.data.CardStyle
import it.example.docscan.data.PageScroll
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.ThemeMode
import kotlinx.coroutines.flow.update

class SettingsController(
    private val ctx: ControllerContext,
    private val store: SettingsStore,
) {

    /** In modo sincrono, perché il tema serve prima del primo disegno. */
    fun load() = ctx.state.update { it.copy(settings = store.load()) }

    fun openSettings() = ctx.updateDialogs { copy(showSettings = true) }

    fun closeSettings() = ctx.updateDialogs { copy(showSettings = false) }

    fun setLanguage(language: AppLanguage) = updateSettings { copy(language = language) }

    fun setThemeMode(mode: ThemeMode) = updateSettings { copy(themeMode = mode) }

    fun setAccent(accent: AccentColor) = updateSettings { copy(accent = accent) }

    fun setCardStyle(style: CardStyle) = updateSettings { copy(cardStyle = style) }

    fun setPageScroll(scroll: PageScroll) = updateSettings { copy(pageScroll = scroll) }

    /**
     * Accende o spegne il blocco. Prima di accenderlo l'Activity verifica che
     * l'utente sappia sbloccare il telefono, perché un blocco impossibile da
     * superare lo chiuderebbe fuori dal suo archivio.
     */
    fun setAppLock(on: Boolean) = updateSettings { copy(appLock = on) }

    fun setHideScreens(hide: Boolean) = updateSettings { copy(hideScreens = hide) }

    fun setDefaultFolder(uri: Uri, label: String) {
        updateSettings { copy(defaultFolderUri = uri.toString(), defaultFolderLabel = label) }
        ctx.toast(ctx.strings.get(R.string.msg_default_folder, label))
    }

    /** Il permesso SAF resta valido, ma l'app torna a chiedere la destinazione. */
    fun clearDefaultFolder() = updateSettings { copy(defaultFolderUri = null, defaultFolderLabel = null) }

    fun defaultFolderUri(): String? = ctx.state.value.settings.defaultFolderUri

    private fun updateSettings(transform: AppSettings.() -> AppSettings) {
        val next = ctx.state.value.settings.transform()
        store.save(next)
        ctx.state.update { it.copy(settings = next) }
    }
}
