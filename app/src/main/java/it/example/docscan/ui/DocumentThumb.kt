package it.example.docscan.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.ThumbBackground
import it.example.docscan.ui.theme.ThumbEdge

/** Distingue una pagina ancora da leggere da una che non si legge. */
sealed interface ThumbState {
    data object Loading : ThumbState
    data object Missing : ThumbState
    data class Ready(val bitmap: Bitmap) : ThumbState
}

@Composable
fun rememberThumb(doc: DocumentRecord, loadThumb: suspend (DocumentRecord) -> Bitmap?): ThumbState {
    val state by produceState<ThumbState>(ThumbState.Loading, doc.id, doc.pageFiles.firstOrNull()) {
        value = loadThumb(doc)?.let { ThumbState.Ready(it) } ?: ThumbState.Missing
    }
    return state
}

/** Miniatura della prima pagina in un riquadro A4, uguale in tutti gli elenchi. */
@Composable
fun DocumentThumb(
    doc: DocumentRecord,
    loadThumb: suspend (DocumentRecord) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width = 49.dp, height = 69.dp)
            .clip(CornerSmall)
            .background(ThumbBackground),
        contentAlignment = Alignment.Center,
    ) {
        when (val thumb = rememberThumb(doc, loadThumb)) {
            ThumbState.Loading -> Unit
            ThumbState.Missing -> MissingPage()
            is ThumbState.Ready -> {
                val bitmap = thumb.bitmap
                val fit = thumbFit(bitmap.width, bitmap.height)
                val long = fit == ThumbFit.TOP
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    alignment = if (long) Alignment.TopCenter else Alignment.Center,
                    contentScale = if (fit == ThumbFit.WHOLE) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxHeight().fillMaxWidth(if (long) LONG_PAGE_WIDTH else 1f),
                )
            }
        }
        // Il bordo sta anche sopra l'immagine: un foglio bianco si confonderebbe
        // con lo sfondo chiaro.
        Box(Modifier.appearAfterPage().fillMaxSize().border(1.dp, ThumbEdge, CornerSmall))
    }
}

/** Simbolo al posto di una pagina che non si può mostrare. */
@Composable
fun MissingPage(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Description, null, Modifier.size(20.dp), OnSurfaceFaint)
    }
}
