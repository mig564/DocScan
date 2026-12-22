package it.example.docscan.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import it.example.docscan.data.AppLanguage
import it.example.docscan.data.withLanguage

/**
 * Applica la lingua scelta a tutto ciò che sta dentro.
 *
 * `content()` si chiama in un solo punto per tutte le lingue: con due chiamate, al
 * cambio di lingua Compose ricostruirebbe tutto e perderebbe ogni `remember`.
 */
@Composable
fun WithLanguage(language: AppLanguage, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    val localized = remember(language, configuration, context) {
        if (language.tag == null) null else context.withLanguage(language, configuration)
    }

    CompositionLocalProvider(
        LocalContext provides (localized ?: context),
        LocalConfiguration provides (localized?.resources?.configuration ?: configuration),
    ) {
        content()
    }
}
