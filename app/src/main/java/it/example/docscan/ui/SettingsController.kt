package it.example.docscan.ui

import android.net.Uri
import it.example.docscan.R
import it.example.docscan.data.AccentColor
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.AppSettings
import it.example.docscan.data.CardStyle
import it.example.docscan.data.PageScroll
import it.example.docscan.data.PdfMethod
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.ThemeMode
import kotlinx.coroutines.flow.update

/** Impostazioni: lette all'avvio, salvate a ogni modifica. */
class SettingsController(
    private val ctx: ControllerContext,
    private val store: SettingsStore,
) {

    /**
     * Carica le impostazioni salvate in modo sincrono, perché il tema serve
     * prima del primo frame. Altrimenti l'app comparirebbe chiara per un
     * istante prima di passare al tema scuro.
     */
    fun load() = ctx.state.update { it.copy(settings = store.load()) }

    /** Apre la schermata delle impostazioni. */
    fun openSettings() = ctx.updateDialogs { copy(showSettings = true) }

    /** Chiude la schermata delle impostazioni. */
    fun closeSettings() = ctx.updateDialogs { copy(showSettings = false) }

    // Ogni funzione set… cambia una sola impostazione e la salva subito.
    // L'interfaccia si aggiorna perché legge le impostazioni dallo stato.

    fun setLanguage(language: AppLanguage) = updateSettings { copy(language = language) }

    fun setThemeMode(mode: ThemeMode) = updateSettings { copy(themeMode = mode) }

    fun setAccent(accent: AccentColor) = updateSettings { copy(accent = accent) }

    fun setCardStyle(style: CardStyle) = updateSettings { copy(cardStyle = style) }

    fun setReadText(on: Boolean) = updateSettings { copy(readText = on) }

    fun setPageScroll(scroll: PageScroll) = updateSettings { copy(pageScroll = scroll) }

    fun setPdfMethod(method: PdfMethod) = updateSettings { copy(pdfMethod = method) }

    /**
     * Accende o spegne il blocco. Prima di accenderlo l'Activity verifica che
     * l'utente sappia sbloccare il telefono, perché un blocco impossibile da
     * superare lo chiuderebbe fuori dal suo archivio.
     */
    fun setAppLock(on: Boolean) = updateSettings { copy(appLock = on) }

    fun setHideScreens(hide: Boolean) = updateSettings { copy(hideScreens = hide) }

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

    /** Cartella fissa per le esportazioni, o null se ogni volta si apre il selettore. */
    fun defaultFolderUri(): String? = ctx.state.value.settings.defaultFolderUri

    /**
     * Torna ai valori predefiniti, tranne due. La cartella di esportazione
     * resta perché è legata a un permesso dato dall'utente. Il blocco
     * dell'app resta perché non deve spegnersi con un tocco, come dice anche
     * la riga sotto il pulsante.
     */
    fun resetToDefaults() {
        updateSettings {
            AppSettings(defaultFolderUri = defaultFolderUri, defaultFolderLabel = defaultFolderLabel, appLock = appLock)
        }
        ctx.toast(ctx.strings.get(R.string.msg_settings_reset))
    }

    /**
     * Applica [transform] alle impostazioni attuali, le salva e aggiorna lo
     * stato.
     */
    private fun updateSettings(transform: AppSettings.() -> AppSettings) {
        val next = ctx.state.value.settings.transform()
        store.save(next)
        ctx.state.update { it.copy(settings = next) }
    }
}
