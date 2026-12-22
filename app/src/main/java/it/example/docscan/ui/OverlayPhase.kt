package it.example.docscan.ui

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue

/**
 * Apertura e chiusura animate per un pannello o dialogo che il chiamante
 * mostra con un `if`.
 *
 * Il chiamante mette il pannello nella composizione con una condizione, e
 * quando la condizione diventa falsa il pannello sparisce all'istante. Se lo
 * si avvisasse appena l'utente tocca "chiudi", non ci sarebbe tempo per
 * animare l'uscita.
 *
 * Per questo la chiusura avviene in due tempi: [close] avvia l'animazione di
 * uscita, e solo quando è finita si avvisa il chiamante, che può togliere
 * tutto dalla composizione senza salti.
 *
 * [state] va passato a un `AnimatedVisibility(visibleState = ...)`, che
 * segnala quando l'animazione è conclusa.
 */
class OverlayPhase internal constructor(val state: MutableTransitionState<Boolean>) {
    /** Avvia l'uscita. Il chiamante viene avvisato quando è finita. */
    fun close() {
        state.targetState = false
    }
}

/**
 * Crea una [OverlayPhase] che si apre al primo fotogramma e chiama [onClosed]
 * quando l'uscita è terminata.
 */
@Composable
fun rememberOverlayPhase(onClosed: () -> Unit): OverlayPhase {
    val phase = remember { OverlayPhase(MutableTransitionState(false)) }

    // Al primo fotogramma il pannello è già nella composizione. Lo stato parte
    // da chiuso e si apre subito dopo, altrimenti sarebbe già quello finale e
    // non ci sarebbe niente da animare.
    LaunchedEffect(Unit) { phase.state.targetState = true }

    // La callback può cambiare fra una composizione e l'altra. Serve quella
    // valida quando l'uscita finisce, che può essere diversa da quella
    // ricevuta alla creazione.
    val notify by rememberUpdatedState(onClosed)

    // L'avviso si dà solo dopo che il pannello è stato visibile almeno una
    // volta. Al primo fotogramma stato corrente e obiettivo sono entrambi
    // falsi, proprio come a uscita conclusa: senza questo controllo il
    // pannello si chiuderebbe da solo appena aperto.
    var everShown by remember { mutableStateOf(false) }
    LaunchedEffect(phase.state.currentState) {
        if (phase.state.currentState) everShown = true
    }
    LaunchedEffect(phase.state.isIdle, phase.state.currentState) {
        if (everShown && phase.state.isIdle && !phase.state.currentState) notify()
    }

    return phase
}
