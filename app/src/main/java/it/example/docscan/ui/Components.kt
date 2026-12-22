package it.example.docscan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceStrong

/** Pulsante tondo con la sola icona, per le barre e le righe. Sotto i 44dp è scomodo da toccare. */
@Composable
fun BarIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = OnSurfaceStrong,
) {
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CornerRound)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(22.dp), if (enabled) tint else OnSurfaceFaint)
    }
}

/** Freccia indietro, uguale in tutte le barre. */
@Composable
fun BackButton(onClick: () -> Unit, tint: Color = OnSurfaceStrong) {
    BarIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick, tint = tint)
}
