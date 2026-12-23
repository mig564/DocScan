package it.example.docscan.ui.review

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.Images
import it.example.docscan.ui.MissingPage
import it.example.docscan.ui.PendingScan
import it.example.docscan.ui.sharedScan
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineDashed
import it.example.docscan.ui.theme.TextMeta

@Composable
internal fun PagePreview(pending: PendingScan, busy: Boolean) {
    val context = LocalContext.current
    val uri = pending.selectedUri
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        bitmap = uri?.let { Images.decodeSampled(context, it, 900) }
    }

    Box(contentAlignment = Alignment.Center) {
        // Le proporzioni vengono dalla scansione. Con un valore fisso, un foglio
        // orizzontale o un ritaglio stretto finirebbero in un rettangolo che
        // non è il loro.
        val ratio = bitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: 0.72f
        Box(
            modifier = Modifier
                .padding(vertical = 8.dp)
                .fillMaxHeight(0.96f)
                .aspectRatio(ratio)
                // Il documento salvato si apre sulla prima pagina.
                .then(if (pending.selectedPage == 0) Modifier.sharedScan() else Modifier)
                .clip(CornerSmall)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.page_number, pending.selectedPage + 1),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                MissingPage(Modifier.fillMaxSize())
            }
        }

        if (pending.pageCount > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 20.dp, end = 6.dp)
                    .clip(CornerMedium)
                    .background(Color(0xCC20201E))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "${pending.selectedPage + 1} / ${pending.pageCount}",
                    fontSize = TextMeta,
                    // Cifre a larghezza fissa, così il contatore non cambia larghezza sfogliando.
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    color = Color.White,
                )
            }
        }

        if (busy) {
            CircularProgressIndicator(
                color = Accent,
                modifier = Modifier.align(Alignment.BottomCenter).size(22.dp),
            )
        }
    }
}

@Composable
internal fun PageStrip(pending: PendingScan, onSelectPage: (Int) -> Unit, onAddPages: () -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(pending.pageUris.size) { index ->
            PageThumb(
                index = index,
                selected = index == pending.selectedPage,
                pending = pending,
                onClick = { onSelectPage(index) },
            )
        }
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 46.dp, height = 60.dp)
                        .clip(CornerSmall)
                        .border(1.dp, OutlineDashed, CornerSmall)
                        .clickable(onClick = onAddPages),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Add, stringResource(R.string.add_pages), Modifier.size(22.dp), Accent)
                }
                Text(stringResource(R.string.add), fontSize = TextMeta, color = Accent)
            }
        }
    }
}

@Composable
private fun PageThumb(index: Int, selected: Boolean, pending: PendingScan, onClick: () -> Unit) {
    val context = LocalContext.current
    val uri = pending.pageUris.getOrNull(index)
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    // Le miniature si decodificano piccole, perché dieci pagine a piena
    // risoluzione in memoria farebbero chiudere il processo.
    LaunchedEffect(uri) {
        bitmap = uri?.let { Images.decodeSampled(context, it, 160) }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 60.dp)
                .clip(CornerSmall)
                .background(Color.White)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) Accent else Outline,
                    shape = CornerSmall,
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = stringResource(R.string.page_number, index + 1),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = "${index + 1}",
            fontSize = TextMeta,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = if (selected) Accent else OnSurfaceFaint,
        )
    }
}
