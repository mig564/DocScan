package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Quello che si vede ad app bloccata: niente documenti, solo l'invito a
 * sbloccare. Appena compare chiede subito impronta o PIN; se l'utente annulla,
 * resta il pulsante.
 */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Surface)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(40.dp), Accent)
        Text(
            stringResource(R.string.lock_title),
            Modifier.padding(top = 18.dp),
            fontSize = TextSubtitle,
            fontWeight = FontWeight.Medium,
            color = OnSurface,
        )
        Text(
            stringResource(R.string.lock_body),
            Modifier.padding(top = 6.dp),
            fontSize = TextBody,
            color = OnSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .padding(top = 28.dp)
                .width(200.dp)
                .height(44.dp)
                .clip(CornerMedium)
                .border(1.dp, Outline, CornerMedium)
                .clickable(onClick = onUnlock),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.lock_unlock), fontSize = TextBody, color = OnSurfaceStrong)
        }
    }
}
