package it.example.docscan.ui.trash

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import it.example.docscan.ui.FadeMillis
import it.example.docscan.ui.LocalScreenMotion
import it.example.docscan.ui.MorphMillis
import it.example.docscan.ui.theme.Outline as OutlineColor
import it.example.docscan.ui.theme.Surface
import kotlin.math.hypot

/** Dove si trova l'icona del cestino: da lì si apre la schermata e lì si richiude. */
class TrashIconPlace {
    var center by mutableStateOf<Offset?>(null)
}

/** Da mettere sull'icona del cestino, per ricordarne la posizione. */
@Composable
fun Modifier.trashIconPlace(): Modifier {
    val place = LocalScreenMotion.current?.trashIcon ?: return this
    return onGloballyPositioned { place.center = it.boundsInRoot().center }
}

/**
 * Sfondo della schermata del cestino, che si apre in un cerchio dall'icona toccata e
 * tornando indietro si richiude lì. Come per le cartelle, all'inizio è di un colore
 * pieno che poi svanisce.
 */
@Composable
fun Modifier.openFromTrashIcon(): Modifier {
    val motion = LocalScreenMotion.current ?: return background(Surface)
    val transition = motion.visibility.transition
    val opened by transition.animateFloat(
        transitionSpec = { tween(MorphMillis, easing = FastOutSlowInEasing) },
        label = "trashCircle",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    val cover by transition.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) {
                tween(FadeMillis, delayMillis = MorphMillis / 4, easing = LinearEasing)
            } else {
                tween(FadeMillis / 2, easing = LinearEasing)
            }
        },
        label = "trashCover",
    ) { if (it == EnterExitState.Visible) 0f else 1f }
    val coverColor = OutlineColor

    return graphicsLayer {
        clip = opened < 1f
        if (clip) {
            val center = motion.trashIcon.center ?: Offset(size.width, 0f)
            shape = CircleAt(center, farthestCorner(center, size) * opened)
        }
    }
        .background(Surface)
        .drawWithContent {
            drawContent()
            if (cover > 0f) drawRect(coverColor, alpha = cover)
        }
}

/** Il raggio che serve a un cerchio con centro in [center] per coprire tutto lo schermo. */
internal fun farthestCorner(center: Offset, size: Size): Float =
    hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))

private class CircleAt(private val center: Offset, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(Rect(center, radius), CornerRadius(radius)))
}
