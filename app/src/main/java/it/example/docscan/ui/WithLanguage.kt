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
 * Costruisce un Context con la lingua richiesta e lo mette al posto di quello
 * corrente: `stringResource` legge da lì, quindi ogni testo cambia senza che
 * nessuna schermata debba saperlo.
 *
 * Con [AppLanguage.SYSTEM] fornisce il Context di partenza, cioè non cambia
 * niente, ma lo fa passando dallo stesso identico punto del codice.
 *
 * `content()` si chiama in un solo punto per tutte le lingue. Con due
 * chiamate (una dentro il provider, una fuori per "Sistema") Compose le
 * vedrebbe come due posizioni diverse nell'albero: cambiando lingua
 * ricostruirebbe tutto il sottoalbero, perdendo ogni `remember` (scorrimento,
 * testo nella ricerca, animazioni). Così cambia solo il valore fornito.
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
