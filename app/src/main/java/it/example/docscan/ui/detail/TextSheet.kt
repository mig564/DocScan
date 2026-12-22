package it.example.docscan.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ocr.PageText
import it.example.docscan.ui.BottomSheet
import it.example.docscan.ui.theme.AccentTint
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.OnAccentTint
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceMid
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.OutlineControl
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Il testo letto, in un pannello dal basso: diviso per pagina, selezionabile
 * tenendo premuto, con "Copia tutto".
 *
 * Se il file con le posizioni manca o non si legge, resta solo il testo in
 * blocco, che si mostra così con l'invito a rileggere il documento.
 *
 * @param pages testo per pagina, o null se c'è solo il testo in blocco
 * @param loaded falso finché [pages] si sta ancora caricando
 */
@Composable
fun TextSheet(
    record: DocumentRecord,
    pages: List<PageText?>?,
    loaded: Boolean,
    readingText: Boolean,
    onReread: () -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val byPage = pages?.mapIndexedNotNull { i, page ->
        page?.lines?.joinToString("\n") { it.text }?.takeIf { it.isNotBlank() }?.let { i to it }
    }
    val all = byPage?.joinToString("\n\n") { it.second } ?: record.searchText

    BottomSheet(onDismiss = onDismiss) {
        Text(
            stringResource(R.string.menu_text),
            fontSize = TextSubtitle,
            fontWeight = FontWeight.Medium,
            color = OnSurface,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        if (loaded && pages == null) {
            Text(stringResource(R.string.reread_hint), fontSize = TextLabel, color = OnSurfaceVariant)
            OutlinedAction(
                label = stringResource(if (readingText) R.string.reading_text else R.string.reread),
                enabled = !readingText,
                onClick = onReread,
                modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (all.isBlank()) {
                Text(stringResource(R.string.no_text), fontSize = TextBody, color = OnSurfaceVariant)
            } else {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (byPage != null) {
                            byPage.forEach { (index, text) ->
                                Text(
                                    stringResource(R.string.page_header, index + 1),
                                    fontSize = TextLabel,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.6.sp,
                                    color = OnSurfaceMid,
                                )
                                Text(text, fontSize = TextBody, lineHeight = 22.sp, color = OnSurface)
                            }
                        } else {
                            Text(all, fontSize = TextBody, lineHeight = 22.sp, color = OnSurface)
                        }
                    }
                }
            }
        }
        if (all.isNotBlank()) {
            Row(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(CornerMedium)
                    .background(AccentTint)
                    .clickable { clipboard.setText(AnnotatedString(all)) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp), OnAccentTint)
                Text(stringResource(R.string.copy_all), fontSize = TextBody, fontWeight = FontWeight.Medium, color = OnAccentTint)
            }
        }
    }
}

/** Pulsante contornato alto 48dp, a tutta larghezza. */
@Composable
internal fun OutlinedAction(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CornerMedium)
            .border(1.dp, OutlineControl, CornerMedium)
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(label, fontSize = TextBody, color = if (enabled) OnSurfaceStrong else OnSurfaceVariant)
    }
}
