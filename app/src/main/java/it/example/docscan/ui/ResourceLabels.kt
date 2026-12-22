package it.example.docscan.ui

import android.content.res.Resources
import it.example.docscan.data.Folder
import it.example.docscan.data.folderNameRes

// Etichette per il codice fuori da Compose, cioè i controller del ViewModel.
// Le versioni composable, con lo stesso nome, sono in Labels.kt.

fun folderName(res: Resources, folder: Folder): String =
    folderNameRes(folder.nameKey)?.let(res::getString) ?: folder.name
