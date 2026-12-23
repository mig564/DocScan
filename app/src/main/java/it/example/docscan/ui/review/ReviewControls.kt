package it.example.docscan.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.PendingScan
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.AccentContainer
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnAccentContainer
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextMeta

// Altezze fisse della fascia in fondo: lo spazio riservato resta lo stesso anche
// quando i pulsanti spariscono, altrimenti all'apertura della tastiera l'anteprima
// si allargherebbe di colpo.
private val FileNameFieldHeight = 58.dp   // 6.dp di stacco sopra + 52.dp di campo
private val BottomActionsHeight = 76.dp   // 8.dp sopra + 54.dp di pulsanti + 14.dp sotto
internal val ReviewBarHeight = FileNameFieldHeight + BottomActionsHeight

/**
 * "Rimuovi pagina" è scritto per esteso, perché una piccola X sulla miniatura si
 * preme per sbaglio.
 */
@Composable
internal fun PageActions(pending: PendingScan, onRemovePage: (Int) -> Unit, onReadTextChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReadTextToggle(pending.readText, onReadTextChange)
        if (pending.pageCount <= 1) return@Row
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(CornerMedium)
                .clickable { onRemovePage(pending.selectedPage) }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Default.Delete, null, Modifier.size(17.dp), DangerText)
            Text(
                text = stringResource(R.string.remove_page),
                fontSize = TextLabel,
                fontWeight = FontWeight.Medium,
                color = DangerText,
            )
        }
    }
}

/** Vale per la sola scansione in revisione. Da spento il PDF non ha testo selezionabile. */
@Composable
internal fun ReadTextToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CornerMedium)
            .then(if (on) Modifier.background(AccentContainer) else Modifier.border(1.dp, Outline, CornerMedium))
            .clickable { onChange(!on) }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (on) Icon(Icons.Default.Check, null, Modifier.size(16.dp), OnAccentContainer)
        Text(
            text = stringResource(R.string.review_read_text),
            fontSize = TextLabel,
            fontWeight = FontWeight.Medium,
            color = if (on) OnAccentContainer else OnSurfaceStrong,
        )
    }
}

@Composable
internal fun FileNameField(
    name: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    onFocused: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FileNameFieldHeight)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp)
            .clip(CornerMedium)
            .background(SurfaceContainer)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Description, null, Modifier.size(20.dp), OnSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.file_name_label), fontSize = TextMeta, color = OnSurfaceVariant)
            BasicTextField(
                value = name,
                onValueChange = onChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                textStyle = TextStyle(fontSize = TextBody, color = OnSurface),
                cursorBrush = SolidColor(Accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFocused() },
            )
        }
    }
}

@Composable
internal fun BottomActions(enabled: Boolean, onSave: () -> Unit, onShare: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(BottomActionsHeight)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .clip(CornerMedium)
                .border(1.dp, Outline, CornerMedium)
                .clickable(enabled = enabled, onClick = onShare)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Share, null, Modifier.size(20.dp), OnSurfaceStrong)
            Text(stringResource(R.string.share), fontSize = TextBody, color = OnSurfaceStrong)
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(CornerMedium)
                .background(if (enabled) Accent else Outline)
                .clickable(enabled = enabled, onClick = onSave),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        ) {
            Icon(Icons.Default.Save, null, Modifier.size(21.dp), if (enabled) OnAccent else Color.White)
            Text(
                stringResource(R.string.save_to_phone),
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = if (enabled) OnAccent else Color.White,
            )
        }
    }
}
