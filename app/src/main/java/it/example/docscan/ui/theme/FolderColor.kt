package it.example.docscan.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import it.example.docscan.data.DocumentRepository
import it.example.docscan.data.FolderId

private val Blue = Color(0xFF2B4C8C)
private val Green = Color(0xFF2E6B45)
private val Rust = Color(0xFFB4441F)
private val Plum = Color(0xFF5E4B8B)
private val Teal = Color(0xFF1F6673)
private val Ochre = Color(0xFF80570F)
private val Slate = Color(0xFF565D68)

private val customColors = listOf(Ochre, Teal, Plum, Green, Blue, Rust)

/** Sopra ogni colore di cartella il testo è bianco, in tutti e due i temi. */
val OnFolder = Color.White

/**
 * Colore di una cartella. Dipende solo dall'id, quindi resta lo stesso quando la
 * cartella cambia nome o posto. Due cartelle create dall'utente possono averlo uguale.
 */
fun folderColor(folderId: String): Color = when (folderId) {
    FolderId.INVOICES -> Blue
    FolderId.RECEIPTS -> Green
    FolderId.CONTRACTS -> Rust
    FolderId.CARDS -> Plum
    FolderId.DOCUMENTS -> Teal
    DocumentRepository.FOLDER_UNSORTED -> Slate
    else -> customColors[Math.floorMod(folderId.hashCode(), customColors.size)]
}

/** Il quadratino accanto al nome: sul fondo scuro il colore pieno non si vedrebbe. */
@Composable
@ReadOnlyComposable
fun folderMarkColor(folderId: String): Color =
    if (LocalDarkTheme.current) lerp(folderColor(folderId), Color.White, 0.35f) else folderColor(folderId)
