package it.example.docscan.data

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import it.example.docscan.R
import java.util.Locale

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/**
 * Colore d'accento scelto dall'utente.
 *
 * Sono quattro tinte pensate per reggere come inchiostro sul tema chiaro, non
 * come pastelli: ognuna ha una versione schiarita per il tema scuro, dove una
 * tinta scura sparirebbe. Nessuna è vicina al rosso dell'eliminazione, che deve
 * restare l'unico rosso dell'interfaccia.
 */
enum class AccentColor { RUST, BLUE, PLUM, GREEN }

/**
 * Aspetto delle carte dei documenti.
 *
 * [ROUNDED] è la carta con angoli tondi su fondo pieno. [UNDERLINED] toglie il
 * contenitore e separa gli elementi con un filetto, lasciando che sia la pagina
 * scansionata l'unica forma piena della schermata.
 */
enum class CardStyle { ROUNDED, UNDERLINED }

/**
 * Lingua dell'interfaccia.
 *
 * [SYSTEM] segue la lingua del telefono, ed è il valore al primo avvio: un'app
 * che parte in una lingua che non hai scelto è già un errore.
 *
 * Riguarda solo i testi mostrati. Le parole che l'estrattore cerca dentro i
 * documenti restano italiane: servono a riconoscere fatture e tessere italiane,
 * non a parlare con l'utente.
 */
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ITALIAN("it"),
    ENGLISH("en"),
}

/**
 * Questo Context nella lingua [language]. Lo usano WithLanguage per le
 * composizioni e, fuori da Compose, controller, repository e Toast
 * dell'Activity. È l'unico punto in cui si costruisce.
 *
 * Con [AppLanguage.SYSTEM] restituisce il Context com'è.
 *
 * @param base configurazione di partenza; in Compose è quella della composizione
 */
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

/**
 * Come si crea il PDF.
 *
 * SEARCHABLE: le foto entrano come JPEG e sopra c'è il testo letto, invisibile
 * ma selezionabile, come in Adobe Scan; il file è leggero e si crea subito.
 * CLASSIC: Android ridisegna ogni pagina; niente testo, file più pesanti e più
 * lenti da creare. Resta per confronto.
 */
enum class PdfMethod { SEARCHABLE, CLASSIC }

/** Come creare un PDF: le due impostazioni che lo riguardano, prese insieme. */
data class PdfOptions(
    val method: PdfMethod = PdfMethod.SEARCHABLE,
    val hideCardNumbers: Boolean = true,
)

/**
 * Impostazioni dell'app.
 *
 * [defaultFolderUri] non è un percorso: da Android 10 lo storage è isolato e un
 * percorso non sarebbe scrivibile. È un URI SAF su cui l'utente ha concesso un
 * permesso persistente scegliendo la cartella una volta.
 * [defaultFolderLabel] è la versione leggibile da mostrare.
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentColor = AccentColor.RUST,
    val cardStyle: CardStyle = CardStyle.UNDERLINED,
    val pageScroll: PageScroll = PageScroll.HORIZONTAL,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val defaultFolderUri: String? = null,
    val defaultFolderLabel: String? = null,
    /**
     * Vero: le nuove scansioni partono con la lettura del testo accesa, che
     * serve alla ricerca, al PDF selezionabile e al nome proposto. In
     * revisione si cambia per la sola scansione in corso.
     */
    val readText: Boolean = true,
    val pdfMethod: PdfMethod = PdfMethod.SEARCHABLE,
    /**
     * Vero: nel testo selezionabile del PDF i numeri di carta mostrano solo le
     * ultime quattro cifre. Sull'immagine restano come sono stati fotografati.
     */
    val pdfHideCardNumbers: Boolean = true,
    /** Chiede impronta, volto o PIN del telefono all'apertura: vedi LockPolicy. */
    val appLock: Boolean = false,
    /**
     * Vero: niente screenshot e anteprima vuota nelle app recenti. Acceso
     * finché l'utente non lo spegne, perché l'archivio è fatto di documenti
     * d'identità.
     */
    val hideScreens: Boolean = true,
) {
    val pdfOptions: PdfOptions get() = PdfOptions(pdfMethod, pdfHideCardNumbers)
}

/**
 * Le impostazioni stanno in SharedPreferences, non nell'archivio cifrato: non
 * sono contenuto dei documenti, e il tema va letto in modo sincrono prima della
 * prima composizione, altrimenti l'app lampeggia in chiaro per un frame.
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
        private const val KEY_TEXT_READING = "text_reading"
        private const val KEY_PDF_METHOD = "pdf_method"
        private const val KEY_PDF_HIDE_CARDS = "pdf_hide_card_numbers"
        private const val KEY_APP_LOCK = "app_lock"
        private const val KEY_HIDE_SCREENS = "hide_screens"
    }

    /**
     * Legge le impostazioni salvate, con i valori predefiniti dove mancano.
     *
     * Sincrona di proposito: il tema serve prima del primo frame. Se un valore
     * salvato non corrisponde più a nessuna costante, per esempio dopo un
     * aggiornamento che ne ha rinominata una, si torna al predefinito invece di
     * far crashare l'avvio.
     */
    fun load(): AppSettings = AppSettings(
        themeMode = enumPref(KEY_THEME, ThemeMode.SYSTEM),
        accent = enumPref(KEY_ACCENT, AccentColor.RUST),
        cardStyle = enumPref(KEY_CARD_STYLE, CardStyle.UNDERLINED),
        pageScroll = parsePageScroll(prefs.getString(KEY_PAGE_SCROLL, null)),
        language = enumPref(KEY_LANGUAGE, AppLanguage.SYSTEM),
        defaultFolderUri = prefs.getString(KEY_FOLDER_URI, null),
        defaultFolderLabel = prefs.getString(KEY_FOLDER_LABEL, null),
        readText = parseReadText(prefs.getString(KEY_TEXT_READING, null)),
        pdfMethod = enumPref(KEY_PDF_METHOD, PdfMethod.SEARCHABLE),
        pdfHideCardNumbers = prefs.getBoolean(KEY_PDF_HIDE_CARDS, true),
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
            putString(KEY_TEXT_READING, readTextPref(settings.readText))
            putString(KEY_PDF_METHOD, settings.pdfMethod.name)
            putBoolean(KEY_PDF_HIDE_CARDS, settings.pdfHideCardNumbers)
            putBoolean(KEY_APP_LOCK, settings.appLock)
            putBoolean(KEY_HIDE_SCREENS, settings.hideScreens)
        }
    }

    /** Da `primary:Download/Scansioni` a `Download › Scansioni`. */
    fun prettyLabel(treeDocumentId: String?): String {
        if (treeDocumentId.isNullOrBlank()) return context.getString(R.string.no_folder_chosen)
        val path = treeDocumentId.substringAfter(':', treeDocumentId)
        if (path.isBlank()) return context.getString(R.string.internal_storage)
        return path.split('/').filter { it.isNotBlank() }.joinToString(" › ")
    }
}
