package it.example.docscan.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.fieldLabelRes
import it.example.docscan.data.folderNameRes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Etichette per le schermate. Le stesse etichette, per chi non sta in una
// composizione, sono in ResourceLabels.kt.

/** "3 pagine", oppure "1 foglio A4 · fronte e retro" per una tessera. */
@Composable
fun DocumentRecord.pageLabel(): String = pendingPageLabel(pageCount, isSheet)

/** Numero di pagine di una scansione ancora in revisione. */
@Composable
fun pendingPageLabel(pageCount: Int, isSheet: Boolean): String =
    if (isSheet) stringResource(R.string.one_a4_sheet)
    else pluralStringResource(R.plurals.pages, pageCount, pageCount)

/** Etichetta tradotta di un campo, o il testo dell'utente per i campi aggiunti a mano. */
@Composable
fun fieldLabel(label: String): String = fieldLabelRes(label)?.let { stringResource(it) } ?: label

/** Nome tradotto di una cartella predefinita o mensola, o il nome scritto dall'utente. */
@Composable
fun folderName(folder: Folder): String = folderNameRes(folder.nameKey)?.let { stringResource(it) } ?: folder.name

/**
 * Data nella lingua dell'app.
 *
 * [skeleton] dice quali parti mostrare ("dMMM", "dMMMyyyy", "ddMMyyjjmm"), non
 * in che ordine: ordine e separatori li sceglie la lingua. "j" le lascia anche
 * la scelta fra 24 ore e AM/PM.
 */
@Composable
fun formatDate(epochMs: Long, skeleton: String): String {
    val configuration = LocalConfiguration.current
    val locale = if (configuration.locales.isEmpty()) Locale.getDefault() else configuration.locales[0]
    val format = remember(locale, skeleton) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
    return format.format(Date(epochMs))
}
