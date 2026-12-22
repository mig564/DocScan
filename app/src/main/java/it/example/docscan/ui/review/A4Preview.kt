package it.example.docscan.ui.review

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.CardSheet
import it.example.docscan.data.CardFormat
import it.example.docscan.data.FitMode
import it.example.docscan.data.Images
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineDashed
import it.example.docscan.ui.theme.PaperEdge
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta

/**
 * Foglio A4 vuoto con i due riquadri delle facciate, nelle stesse posizioni del PDF
 * ([CardSheet.slotFractions]).
 *
 * @param slotContent disegna la facciata 0 (fronte) o 1 (retro)
 */
@Composable
fun A4Sheet(
    format: CardFormat,
    modifier: Modifier = Modifier,
    slotContent: @Composable (Int) -> Unit,
) {
    val slots = remember(format) { CardSheet.slotFractions(format) }

    // Qui non c'è fillMaxWidth. Con `aspectRatio` su un modifier che riempie
    // tutta l'area, Compose sceglie da solo il lato che limita e il foglio
    // diventa il più grande possibile. Se il chiamante passa solo la
    // larghezza, l'altezza si ricava dalle proporzioni.
    Column(
        modifier = modifier
            .aspectRatio(CardSheet.A4_ASPECT_RATIO)
            .clip(CornerSmall)
            .background(Color.White)
            .border(1.dp, PaperEdge, CornerSmall),
    ) {
        var cursor = 0f
        slots.forEachIndexed { index, r ->
            Spacer(Modifier.weight(r.top - cursor))
            Row(Modifier.fillMaxWidth().weight(r.bottom - r.top)) {
                Spacer(Modifier.weight(r.left))
                Box(Modifier.fillMaxHeight().weight(r.right - r.left)) { slotContent(index) }
                Spacer(Modifier.weight(1f - r.right))
            }
            cursor = r.bottom
        }
        Spacer(Modifier.weight(1f - cursor))
    }
}

@Composable
fun A4Preview(
    pageUris: List<Uri>,
    format: CardFormat,
    fitMode: FitMode,
    modifier: Modifier = Modifier,
) {
    A4Sheet(format, modifier) { index ->
        val uri = pageUris.getOrNull(index)
        if (uri != null) {
            SlotImage(uri, fitMode)
        } else {
            Box(
                Modifier.fillMaxSize().border(1.dp, OutlineDashed, CornerSmall),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (index == 0) stringResource(R.string.front) else stringResource(R.string.back_side),
                    fontSize = TextMeta,
                    color = OnSurfaceFaint,
                )
            }
        }
    }
}

private const val SLOT_DECODE_WIDTH = 800

@Composable
private fun SlotImage(uri: Uri, fitMode: FitMode) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }

    // Si decodifica ridotta e fuori dal thread principale: occupa pochi
    // centimetri di schermo, e decodificata intera bloccherebbe l'interfaccia.
    LaunchedEffect(uri) {
        bitmap = Images.decodeSampled(context, uri, SLOT_DECODE_WIDTH)?.asImageBitmap()
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = if (fitMode == FitMode.TRUE_SCALE) ContentScale.Fit
            else ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(CornerSmall)
                .background(Color.White),
        )
    } else {
        Box(Modifier.background(Color(0xFFF0F0EC)))
    }
}

@Composable
fun FitModeSelector(selected: FitMode, onSelect: (FitMode) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FitMode.entries.forEach { mode ->
            val active = mode == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(CornerMedium)
                    .then(
                        if (active) Modifier.background(AccentContainer)
                        else Modifier.border(1.dp, Outline, CornerMedium),
                    )
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(mode.labelRes),
                    fontSize = TextLabel,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) OnAccentContainer else OnSurfaceStrong,
                )
                Text(
                    text = stringResource(mode.descriptionRes),
                    fontSize = TextMeta,
                    color = if (active) OnAccentContainer else OnSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun CaptureBackButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CornerMedium)
            .border(1.dp, Accent, CornerMedium)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Text(label, fontSize = TextBody, fontWeight = FontWeight.Medium, color = Accent)
    }
}
