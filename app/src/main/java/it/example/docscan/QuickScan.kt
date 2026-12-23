package it.example.docscan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.SettingsStore
import it.example.docscan.data.logProblem
import it.example.docscan.data.withLanguage

private const val QUICK_SCAN_ID = "quick_scan"

/**
 * Mette "Scansione rapida" nel menu che compare tenendo premuta l'icona dell'app.
 * Se la voce c'è già, ne aggiorna il testo.
 *
 * Si crea da codice e non nel manifest, dove il testo seguirebbe la lingua del
 * telefono e non quella scelta nell'app.
 */
fun publishQuickScan(context: Context, language: AppLanguage) {
    val label = context.withLanguage(language).getString(R.string.quick_scan)
    val shortcut = ShortcutInfoCompat.Builder(context, QUICK_SCAN_ID)
        .setShortLabel(label)
        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_scan))
        .setIntent(quickScanIntent(context))
        .build()
    runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, listOf(shortcut)) }
        .onFailure { logProblem("quick scan shortcut not published", it) }
}

/**
 * Lo stesso intent dell'icona, più la richiesta di scansione. Se DocScan è già
 * aperta si usa quella, così un lavoro a metà non va perso.
 */
private fun quickScanIntent(context: Context) = Intent(context, MainActivity::class.java).apply {
    action = Intent.ACTION_MAIN
    addCategory(Intent.CATEGORY_LAUNCHER)
    putExtra(MainActivity.EXTRA_QUICK_SCAN, true)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/** Riscrive la voce del menu quando cambia la lingua del telefono, anche ad app chiusa. */
class LanguageChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_LOCALE_CHANGED) return
        publishQuickScan(context, SettingsStore(context).load().language)
    }
}
