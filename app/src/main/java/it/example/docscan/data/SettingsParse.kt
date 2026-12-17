package it.example.docscan.data

// Lettura delle preferenze salvate, senza Android: le regole di conversione
// dai valori su disco stanno qui per poterle provare sulla JVM.

/** Come scorrono le pagine nel documento aperto. */
enum class PageScroll { HORIZONTAL, VERTICAL }

/** Scorrimento dal valore salvato sotto `page_scroll`; orizzontale se manca o non si riconosce. */
fun parsePageScroll(raw: String?): PageScroll =
    PageScroll.entries.firstOrNull { it.name == raw } ?: PageScroll.HORIZONTAL

/**
 * Interruttore "leggi il testo" dal valore salvato sotto `text_reading`:
 * "OFF" spegne; qualsiasi altro valore ("FULL", "TEXT_ONLY") o nessun valore
 * accende, che è il predefinito.
 */
fun parseReadText(raw: String?): Boolean = raw != "OFF"

/**
 * Valore da salvare per l'interruttore: "FULL" o "OFF", che tutte le versioni
 * dell'app leggono allo stesso modo: non vanno cambiati.
 */
fun readTextPref(on: Boolean): String = if (on) "FULL" else "OFF"
