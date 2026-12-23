package it.example.docscan.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.Surface

/**
 * Menu a comparsa, con l'aspetto e la lingua dell'app.
 *
 * DropdownMenu si apre in una finestra sua, che riparte dalla lingua del telefono.
 * Per questo il contesto con la lingua scelta va passato di nuovo a [content].
 */
@Composable
fun AppMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = CornerMedium,
        containerColor = Surface,
    ) {
        CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides configuration) {
            content()
        }
    }
}
