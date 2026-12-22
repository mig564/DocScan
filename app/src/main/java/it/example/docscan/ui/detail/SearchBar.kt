package it.example.docscan.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerRound
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceFaint
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.OnSurfaceVariant
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel

/**
 * Barra in alto durante la ricerca nel documento. La freccia indietro la
 * chiude, il campo cerca a ogni lettera, e il contatore "i di N" con le
 * frecce passa da un risultato all'altro.
 *
 * @param position risultato attuale (da 0) e totale, o null se non c'è nulla da contare
 */
@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    position: Pair<Int, Int>?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Row(
        modifier = modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.close_search), true, onClose)
        Box(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            if (query.isEmpty()) {
                Text(stringResource(R.string.search_field), fontSize = TextBody, color = OnSurfaceFaint)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = TextBody, color = OnSurface),
                cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        if (position != null) {
            Text(
                if (position.second == 0) stringResource(R.string.search_none)
                else stringResource(R.string.search_count, position.first + 1, position.second),
                fontSize = TextLabel,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        val canMove = position != null && position.second > 1
        BarIcon(Icons.Default.KeyboardArrowUp, stringResource(R.string.previous_result), canMove, onPrevious)
        BarIcon(Icons.Default.KeyboardArrowDown, stringResource(R.string.next_result), canMove, onNext)
    }
}

/** Icona tonda da 48dp della barra in alto. */
@Composable
internal fun BarIcon(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CornerRound)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(23.dp), if (enabled) OnSurfaceStrong else OnSurfaceFaint)
    }
}
