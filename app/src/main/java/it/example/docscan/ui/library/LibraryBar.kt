package it.example.docscan.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.SelectionActions
import it.example.docscan.ui.SelectionCommands
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.BottomBar
import it.example.docscan.ui.theme.BottomBarHeight
import it.example.docscan.ui.theme.BottomFade
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.TextBody

/** Barra in fondo: resta ferma, e con la selezione cambia solo il contenuto. */
@Composable
internal fun LibraryBar(selecting: Boolean, count: Int, selectionActions: SelectionActions, onScan: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(20.dp).background(BottomFade))
        Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineSoft))
        // Prima esce un contenuto e poi entra l'altro, senza accavallarsi.
        AnimatedContent(
            targetState = selecting,
            transitionSpec = {
                (fadeIn(tween(130, delayMillis = 80)) + scaleIn(tween(130, delayMillis = 80), initialScale = 0.95f)) togetherWith
                    fadeOut(tween(80))
            },
            contentAlignment = Alignment.Center,
            label = "libraryBar",
            modifier = Modifier.fillMaxWidth().height(BottomBarHeight).background(BottomBar),
        ) { showCommands ->
            if (showCommands) {
                SelectionCommands(count, selectionActions)
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ScanButton(onScan) }
            }
        }
    }
}

@Composable
private fun ScanButton(onScan: () -> Unit) {
    Row(
        modifier = Modifier
            .height(62.dp)
            .clip(CornerRound)
            .background(Accent)
            .clickable(onClick = onScan)
            .padding(start = 22.dp, end = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(Icons.Default.CameraAlt, null, Modifier.size(26.dp), OnAccent)
        Text(stringResource(R.string.scan), fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnAccent)
    }
}
