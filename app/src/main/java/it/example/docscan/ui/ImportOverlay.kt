package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody

/**
 * Copre l'app mentre i file ricevuti diventano pagine. Ferma i tocchi, perché
 * alla fine si apre la revisione qualunque schermata ci sia sotto.
 */
@Composable
fun ImportOverlay(onCancel: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Surface)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator(Modifier.size(36.dp), color = Accent)
            Text(stringResource(R.string.importing), fontSize = TextBody, color = OnSurface)
            Box(
                modifier = Modifier
                    .height(46.dp)
                    .clip(CornerMedium)
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.cancel), fontSize = TextBody, fontWeight = FontWeight.Medium, color = Accent)
            }
        }
    }
}
