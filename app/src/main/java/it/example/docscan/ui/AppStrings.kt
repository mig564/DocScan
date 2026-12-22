package it.example.docscan.ui

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.withLanguage

/**
 * Testi nella lingua scelta nell'app, per il codice che sta fuori da Compose.
 *
 * Il Context localizzato si costruisce una volta per lingua e si riusa finché
 * la lingua non cambia.
 *
 * @param language la lingua corrente, letta a ogni richiesta
 */
class AppStrings(private val base: Context, private val language: () -> AppLanguage) {

    @Volatile
    private var cached: Pair<AppLanguage, Context>? = null

    /** Context nella lingua corrente. */
    val context: Context
        get() {
            val current = language()
            cached?.let { (lang, ctx) -> if (lang == current) return ctx }
            return base.withLanguage(current).also { cached = current to it }
        }

    val resources: Resources get() = context.resources

    /**
     * Stringa localizzata, con o senza segnaposto.
     *
     * @param args valori da mettere al posto dei segnaposto
     */
    fun get(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    /**
     * Plurale localizzato per [count].
     *
     * @param count quantità che sceglie fra singolare e plurale; non riempie i
     *   segnaposto
     * @param args valori da mettere al posto dei segnaposto
     */
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        resources.getQuantityString(id, count, *args)
}
