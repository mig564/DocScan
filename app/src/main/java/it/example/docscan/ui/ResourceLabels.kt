package it.example.docscan.ui

import android.content.res.Resources
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.Folder
import it.example.docscan.data.fieldLabelRes
import it.example.docscan.data.folderNameRes

// Etichette per chi non sta in una composizione (i controller del ViewModel).
// Le forme composable, con lo stesso nome, stanno in Labels.kt.

/** "3 pagine", oppure "1 foglio A4 · fronte e retro" per una tessera. */
fun DocumentRecord.pageLabel(res: Resources): String =
    if (isSheet) res.getString(R.string.one_a4_sheet)
    else res.getQuantityString(R.plurals.pages, pageCount, pageCount)

/** Etichetta tradotta di un campo, o il testo dell'utente per i campi aggiunti a mano. */
fun fieldLabel(res: Resources, label: String): String =
    fieldLabelRes(label)?.let(res::getString) ?: label

/** Nome tradotto di una cartella predefinita, o il nome scritto dall'utente. */
fun folderName(res: Resources, folder: Folder): String =
    folderNameRes(folder.nameKey)?.let(res::getString) ?: folder.name
