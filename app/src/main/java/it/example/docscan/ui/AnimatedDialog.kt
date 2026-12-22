package it.example.docscan.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import it.example.docscan.ui.theme.CornerLarge
import it.example.docscan.ui.theme.Scrim
import it.example.docscan.ui.theme.Surface

/** Comandi di chiusura passati al contenuto di un [AnimatedDialog]. */
class DialogHandle internal constructor(private val closeWith: ((() -> Unit)?) -> Unit) {
    /** Chiude annullando. A uscita finita chiama `onDismiss`. */
    fun dismiss() = closeWith(null)

    /**
     * Chiude eseguendo [action] a uscita finita.
     *
     * L'azione aspetta la fine dell'uscita perché quasi sempre è lei a togliere
     * il riquadro dalla composizione. Eseguita subito, lo toglierebbe a metà
     * dell'animazione.
     */
    fun confirm(action: () -> Unit) = closeWith(action)
}

/**
 * Riquadro di dialogo centrato, con velo dietro e apertura animata.
 *
 * Velo, centratura, insets, consumo dei tocchi e animazione stanno qui, una
 * volta per tutti i dialoghi dell'app (nome di documento o cartella,
 * conferma di eliminazione).
 *
 * Un riquadro centrato non ha un bordo da cui arrivare, quindi a differenza
 * dei pannelli compare sul posto, sfumando e crescendo da 0.92 alla misura
 * piena. Come ovunque nell'app, chiudere è più rapido che aprire.
 *
 * Alla chiusura toglie anche il fuoco e la tastiera. Se la tastiera restasse
 * alzata mentre il riquadro sfuma, si vedrebbero due movimenti scollegati.
 */
@Composable
fun AnimatedDialog(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(handle: DialogHandle) -> Unit,
) {
    // Che cosa fare a uscita finita; null vuol dire "annulla".
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }

    val phase = rememberOverlayPhase(onClosed = { pending?.invoke() ?: onDismiss() })

    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val handle = DialogHandle { action ->
        pending = action
        focus.clearFocus(force = true)
        keyboard?.hide()
        phase.close()
    }

    // Il tasto indietro lo intercetta il riquadro. Se passasse dal ViewModel,
    // il riquadro uscirebbe dalla composizione prima che l'animazione si veda.
    BackHandler { handle.dismiss() }

    AnimatedVisibility(
        visibleState = phase.state,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(120)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // safeDrawing tiene conto insieme di barre di sistema, ritaglio
                // del display e tastiera. Sommando systemBarsPadding e imePadding
                // la barra di navigazione si conterebbe due volte.
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { handle.dismiss() },
            )
            Column(
                modifier = Modifier
                    .animateEnterExit(
                        enter = scaleIn(tween(180, easing = FastOutSlowInEasing), initialScale = 0.92f),
                        exit = scaleOut(tween(130, easing = FastOutLinearInEasing), targetScale = 0.94f),
                    )
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .clip(CornerLarge)
                    .background(Surface)
                    // Consuma i tocchi, altrimenti un tocco sulla scheda
                    // arriverebbe allo scrim e chiuderebbe il dialogo. Toccando
                    // il riquadro fuori dal campo spariscono cursore e
                    // tastiera, e il dialogo resta aperto.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { focus.clearFocus() }
                    // Su schermi bassi con la tastiera aperta il riquadro non
                    // ci sta, quindi scorre invece di essere tagliato.
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                content = { content(handle) },
            )
        }
    }
}
