package it.example.docscan.ui.detail

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.BottomSheet
import it.example.docscan.ui.formatDate
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineSoft
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Le informazioni del documento, da leggere. Quello che i metadati non
 * registrano si omette: il tipo di PDF nella riga del PDF e la riga
 * dell'ultima modifica.
 *
 * @param loadPdfSize dimensione del PDF; si chiede solo ad apertura del pannello
 */
@Composable
fun InfoSheet(
    record: DocumentRecord,
    folderName: String,
    loadPdfSize: suspend () -> Long?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var pdfSize by remember(record.id) { mutableStateOf<Long?>(null) }
    LaunchedEffect(record) { pdfSize = loadPdfSize() }

    val size = pdfSize?.let { Formatter.formatShortFileSize(context, it) }
    val type = when (record.pdfHasText) {
        true -> stringResource(R.string.info_pdf_text)
        false -> stringResource(R.string.info_pdf_images)
        null -> null
    }
    val pdf = listOfNotNull(size, type).joinToString(" · ").ifEmpty { "—" }

    BottomSheet(onDismiss = onDismiss) {
        Text(
            stringResource(R.string.info),
            fontSize = TextSubtitle,
            fontWeight = FontWeight.Medium,
            color = OnSurface,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        InfoRow(stringResource(R.string.info_pages), record.pageCount.toString())
        InfoRow(stringResource(R.string.info_pdf), pdf)
        InfoRow(
            stringResource(R.string.info_text),
            stringResource(
                when {
                    !record.textRead -> R.string.info_text_not_read
                    // Letto ma senza nulla trovato, come una foto o una pagina bianca.
                    record.searchText.isBlank() -> R.string.info_text_empty
                    else -> R.string.info_text_read
                },
            ),
        )
        InfoRow(stringResource(R.string.info_folder), folderName)
        InfoRow(stringResource(R.string.info_created), formatDate(record.createdAtEpochMs, DATE_TIME))
        record.modifiedAtEpochMs?.let {
            InfoRow(stringResource(R.string.info_modified), formatDate(it, DATE_TIME))
        }
    }
}

private const val DATE_TIME = "dMMMyyyyHHmm"

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(label, fontSize = TextBody, color = OnSurfaceVariant)
        Text(value, fontSize = TextBody, color = OnSurface, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
    HorizontalDivider(color = OutlineSoft)
}
