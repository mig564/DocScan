package it.example.docscan.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import it.example.docscan.ui.theme.CornerSheet
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.OutlineFaint
import it.example.docscan.ui.theme.Scrim
import it.example.docscan.ui.theme.Surface
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Pannello dal basso, unico per tutta l'app. Si chiude toccando fuori o trascinando
 * la maniglia.
 */
@Composable
fun BottomSheet(
    onDismiss: () -> Unit,
    /** Falso durante un'operazione che non si può interrompere, come il salvataggio. */
    dismissible: Boolean = true,
    /** Cosa fa il tasto indietro nei pannelli a più passi. Se è null chiude il pannello. */
    onBack: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 96.dp.toPx() }
    val scrimSource = remember { MutableInteractionSource() }
    val sheetSource = remember { MutableInteractionSource() }

    val phase = rememberOverlayPhase(onClosed = onDismiss)

    fun requestDismiss() {
        if (dismissible) phase.close()
    }

    // Il tasto indietro lo intercetta il pannello: dal ViewModel uscirebbe subito
    // dalla composizione, senza animazione.
    BackHandler(enabled = dismissible) {
        if (onBack != null) onBack() else requestDismiss()
    }

    // Scrim e pannello stanno in un solo AnimatedVisibility. Due
    // AnimatedVisibility sullo stesso MutableTransitionState ne scriverebbero
    // entrambi lo stato corrente, ostacolandosi. Il contenitore non anima
    // niente: tiene il pannello nella composizione finché l'uscita non è
    // finita, e i due figli si animano ciascuno con animateEnterExit.
    AnimatedVisibility(
        visibleState = phase.state,
        enter = EnterTransition.None,
        exit = ExitTransition.None,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .animateEnterExit(
                        enter = fadeIn(tween(EnterMillis)),
                        exit = fadeOut(tween(ExitMillis)),
                    )
                    .background(Scrim)
                    .clickable(
                        enabled = dismissible,
                        interactionSource = scrimSource,
                        indication = null,
                        onClick = { requestDismiss() },
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    // Scorre senza dissolvenza: un foglio pieno che sbiadisce
                    // mentre si muove sembra un errore.
                    .animateEnterExit(
                        enter = slideInVertically(tween(EnterMillis, easing = FastOutSlowInEasing)) { it },
                        exit = slideOutVertically(tween(ExitMillis, easing = FastOutLinearInEasing)) { it },
                    )
                    .offsetY { dragOffset.value.roundToInt() }
                    .fillMaxWidth()
                    .clip(CornerSheet)
                    .background(Surface)
                    // Consuma i tocchi. Senza, un tocco su una zona vuota del
                    // pannello arriverebbe allo scrim e lo chiuderebbe.
                    .clickable(
                        interactionSource = sheetSource,
                        indication = null,
                        onClick = {},
                    )
                    .navigationBarsPadding(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .draggable(
                            enabled = dismissible,
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                // Solo verso il basso, così trascinando in su il
                                // pannello resta attaccato al fondo.
                                scope.launch {
                                    dragOffset.snapTo((dragOffset.value + delta).coerceAtLeast(0f))
                                }
                            },
                            onDragStopped = {
                                if (dragOffset.value > dismissThresholdPx) {
                                    requestDismiss()
                                } else {
                                    dragOffset.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 40.dp, height = 4.dp)
                            .clip(CornerSmall)
                            .background(if (dismissible) Outline else OutlineFaint),
                    )
                }

                Column(Modifier.padding(contentPadding), content = content)
            }
        }
    }
}

private const val EnterMillis = 280

private const val ExitMillis = 200

/** Sposta in verticale senza rimisurare il layout. */
private fun Modifier.offsetY(offset: () -> Int): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(IntOffset(0, offset()))
    }
}
