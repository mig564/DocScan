package it.example.docscan.data

// Conversione delle preferenze salvate, senza dipendenze da Android, così i
// test la provano sulla JVM.

/** Come scorrono le pagine nel documento aperto. */
enum class PageScroll { HORIZONTAL, VERTICAL }

/**
 * Interruttore "leggi il testo" dal valore salvato sotto `text_reading`.
 * Solo "OFF" lo spegne; qualunque altro valore, o nessun valore, lo lascia
 * acceso, che è il predefinito.
 *
 * @param raw il valore salvato, o null se non è mai stato salvato
 * @return vero se la lettura del testo è accesa
 */
fun parseReadText(raw: String?): Boolean = raw != "OFF"

/**
 * Valore da salvare per l'interruttore. Sono stringhe già scritte sui telefoni:
 * non si cambiano.
 *
 * @return "FULL" se è acceso, "OFF" se è spento
 */
fun readTextPref(on: Boolean): String = if (on) "FULL" else "OFF"
