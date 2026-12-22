package it.example.docscan.ui

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.withLanguage

/** Testi nella lingua scelta nell'app, per il codice fuori da Compose. */
class AppStrings(private val base: Context, private val language: () -> AppLanguage) {

    @Volatile
    private var cached: Pair<AppLanguage, Context>? = null

    val context: Context
        get() {
            val current = language()
            cached?.let { (lang, ctx) -> if (lang == current) return ctx }
            return base.withLanguage(current).also { cached = current to it }
        }

    val resources: Resources get() = context.resources

    fun get(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    /** [count] sceglie fra singolare e plurale; non riempie i segnaposto. */
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        resources.getQuantityString(id, count, *args)
}
