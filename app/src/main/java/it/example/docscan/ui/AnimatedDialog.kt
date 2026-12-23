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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.CornerLarge
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerContainer
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.Scrim
import it.example.docscan.ui.theme.Surface
import it.example.docscan.ui.theme.TextBody

class DialogHandle internal constructor(private val closeWith: ((() -> Unit)?) -> Unit) {
    fun dismiss() = closeWith(null)

    /**
     * [action] aspetta la fine dell'uscita, perché quasi sempre toglie il riquadro
     * dalla composizione.
     */
    fun confirm(action: () -> Unit) = closeWith(action)
}

/**
 * Riquadro centrato, con velo dietro e apertura animata, usato da tutti i dialoghi.
 * Alla chiusura toglie anche fuoco e tastiera.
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

/**
 * I due pulsanti in fondo a un dialogo: Annulla e la conferma.
 *
 * @param danger vero se si perde qualcosa: la conferma diventa rossa
 */
@Composable
fun DialogButtons(confirmLabel: String, onCancel: () -> Unit, onConfirm: () -> Unit, danger: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(CornerMedium)
                .border(1.dp, Outline, CornerMedium)
                .clickable(onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.cancel), fontSize = TextBody, color = OnSurfaceStrong)
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(CornerMedium)
                .background(if (danger) DangerContainer else Accent)
                .clickable(onClick = onConfirm),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = confirmLabel,
                fontSize = TextBody,
                fontWeight = FontWeight.Medium,
                color = if (danger) DangerText else OnAccent,
            )
        }
    }
}
