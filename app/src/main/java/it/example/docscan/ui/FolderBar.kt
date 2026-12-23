package it.example.docscan.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import it.example.docscan.ui.theme.LocalDarkTheme
import it.example.docscan.ui.theme.OnFolder
import it.example.docscan.ui.theme.TextSubtitle

/** Altezza della barra, senza lo spazio dell'orologio. */
val FolderBarHeight = 56.dp

/**
 * Barra del colore della cartella, che arriva fin dietro l'orologio.
 *
 * @param background trasparente se il colore lo disegna già la schermata
 */
@Composable
fun FolderBar(
    title: String,
    background: Color,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    LightStatusIcons()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .statusBarsPadding()
            .height(FolderBarHeight)
            .padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackButton(onClick = onBack, tint = OnFolder)
        Text(
            text = title,
            fontSize = TextSubtitle,
            fontWeight = FontWeight.Medium,
            color = OnFolder,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        actions()
    }
}

/** Orologio e batteria bianchi finché la barra colorata è sullo schermo. */
@Composable
private fun LightStatusIcons() {
    val view = LocalView.current
    val dark = LocalDarkTheme.current
    // Durante un passaggio ci sono due schermate: decide quella che entra.
    val active = LocalScreenMotion.current?.active ?: true
    DisposableEffect(view, dark, active) {
        if (!active) return@DisposableEffect onDispose { }
        val controller = WindowCompat.getInsetsController((view.context as Activity).window, view)
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = !dark }
    }
}
