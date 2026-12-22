package it.example.docscan.data

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import it.example.docscan.R
import java.util.Locale

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Colore d'accento. Nessuno è vicino al rosso, che resta solo per l'eliminazione. */
enum class AccentColor { RUST, BLUE, PLUM, GREEN }

/**
 * Aspetto delle carte: con angoli tondi su fondo pieno, o senza contenitore e
 * separate da un filetto.
 */
enum class CardStyle { ROUNDED, UNDERLINED }

/** Lingua dell'interfaccia. Le parole che l'estrattore cerca nei documenti restano italiane. */
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ITALIAN("it"),
    ENGLISH("en"),
}

/** Questo Context con i testi in [language]; con [AppLanguage.SYSTEM] resta com'è. */
fun Context.withLanguage(
    language: AppLanguage,
    base: Configuration = resources.configuration,
): Context {
    val tag = language.tag ?: return this
    val locale = Locale.forLanguageTag(tag)
    val config = Configuration(base).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    return createConfigurationContext(config)
}

enum class PageScroll { HORIZONTAL, VERTICAL }

/**
 * [defaultFolderUri] è un URI SAF con un permesso permanente, [defaultFolderLabel]
 * il suo nome leggibile.
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentColor = AccentColor.RUST,
    val cardStyle: CardStyle = CardStyle.UNDERLINED,
    val pageScroll: PageScroll = PageScroll.HORIZONTAL,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val defaultFolderUri: String? = null,
    val defaultFolderLabel: String? = null,
    /** Chiede impronta, volto o PIN del telefono all'apertura: vedi LockPolicy. */
    val appLock: Boolean = false,
    /**
     * Vero: niente screenshot e anteprima vuota nelle app recenti. Acceso
     * finché l'utente non lo spegne, perché l'archivio è fatto di documenti
     * d'identità.
     */
    val hideScreens: Boolean = true,
)

/**
 * Le impostazioni stanno in SharedPreferences e non nell'archivio cifrato, perché
 * il tema va letto subito: altrimenti l'app lampeggia in chiaro all'avvio.
 */
class SettingsStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("docscan_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ACCENT = "accent_color"
        private const val KEY_CARD_STYLE = "card_style"
        private const val KEY_PAGE_SCROLL = "page_scroll"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_FOLDER_URI = "default_folder_uri"
        private const val KEY_FOLDER_LABEL = "default_folder_label"
        private const val KEY_APP_LOCK = "app_lock"
        private const val KEY_HIDE_SCREENS = "hide_screens"
    }

    fun load(): AppSettings = AppSettings(
        themeMode = enumPref(KEY_THEME, ThemeMode.SYSTEM),
        accent = enumPref(KEY_ACCENT, AccentColor.RUST),
        cardStyle = enumPref(KEY_CARD_STYLE, CardStyle.UNDERLINED),
        pageScroll = enumPref(KEY_PAGE_SCROLL, PageScroll.HORIZONTAL),
        language = enumPref(KEY_LANGUAGE, AppLanguage.SYSTEM),
        defaultFolderUri = prefs.getString(KEY_FOLDER_URI, null),
        defaultFolderLabel = prefs.getString(KEY_FOLDER_LABEL, null),
        appLock = prefs.getBoolean(KEY_APP_LOCK, false),
        hideScreens = prefs.getBoolean(KEY_HIDE_SCREENS, true),
    )

    /** Valore di un enum salvato per nome; [default] se manca o non è più un valore valido. */
    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E): E =
        prefs.getString(key, null)
            ?.let { name -> enumValues<E>().firstOrNull { it.name == name } }
            ?: default

    fun save(settings: AppSettings) {
        prefs.edit {
            putString(KEY_THEME, settings.themeMode.name)
            putString(KEY_ACCENT, settings.accent.name)
            putString(KEY_CARD_STYLE, settings.cardStyle.name)
            putString(KEY_PAGE_SCROLL, settings.pageScroll.name)
            putString(KEY_LANGUAGE, settings.language.name)
            putString(KEY_FOLDER_URI, settings.defaultFolderUri)
            putString(KEY_FOLDER_LABEL, settings.defaultFolderLabel)
            putBoolean(KEY_APP_LOCK, settings.appLock)
            putBoolean(KEY_HIDE_SCREENS, settings.hideScreens)
        }
    }

    /**
     * Rende leggibile l'id di una cartella SAF: "primary:Download/Scansioni"
     * diventa "Download › Scansioni".
     */
    fun prettyLabel(treeDocumentId: String?): String {
        if (treeDocumentId.isNullOrBlank()) return context.getString(R.string.no_folder_chosen)
        val path = treeDocumentId.substringAfter(':', treeDocumentId)
        if (path.isBlank()) return context.getString(R.string.internal_storage)
        return path.split('/').filter { it.isNotBlank() }.joinToString(" › ")
    }
}
