package it.example.docscan.ui.detail

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import kotlin.math.roundToInt

private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2.5f

/**
 * Contenitore con le proporzioni della pagina, il più grande che ci sta,
 * ingrandibile da 1× a 4×. A 1× il gesto con un dito passa allo scorrimento
 * delle pagine. Il doppio tocco ingrandisce sul punto toccato o torna a 1×.
 *
 * @param onTap tocco singolo sulla pagina
 * @param onLongPress riceve il punto premuto e dove si trova la pagina in quel momento
 * @param overlay disegnato sopra la pagina senza ingrandirsi con lei. Riceve anche la
 *   parte dello schermo in cui la pagina si vede
 */
@Composable
internal fun Zoomable(
    ratio: Float,
    onZoomChange: (Boolean) -> Unit,
    onTap: () -> Unit = {},
    onLongPress: (Offset, ZoomedPage) -> Unit = { _, _ -> },
    overlay: @Composable (ZoomedPage, visible: () -> Rect) -> Unit = { _, _ -> },
    content: @Composable () -> Unit,
) {
    val tapped by rememberUpdatedState(onTap)
    val longPressed by rememberUpdatedState(onLongPress)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Se la pagina esce dalla vista ancora ingrandita, smette di bloccare lo scorrimento.
    DisposableEffect(Unit) { onDispose { if (scale > 1f) onZoomChange(false) } }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val place = PagePlacement.fit(
            viewWidth = constraints.maxWidth.toFloat(),
            viewHeight = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else null,
            ratio = ratio,
            margin = with(density) { PageMargin.toPx() },
        )
        fun Float.dp() = with(density) { this@dp.toDp() }
        fun page() = ZoomedPage(place, scale, offset)

        // La parte che si vede davvero: in colonna la pagina può essere scorsa a metà.
        var visible by remember { mutableStateOf(Rect.Zero) }

        Box(Modifier.size(place.viewWidth.dp(), place.viewHeight.dp())) {
            Box(
                Modifier
                    .layout { measurable, _ ->
                        val area = page().touchArea.roundToIntRect()
                        val touch = measurable.measure(Constraints.fixed(area.width, area.height))
                        // Dichiarando la misura vera, più grande del contenitore,
                        // verrebbe ricentrata.
                        layout(0, 0) { touch.place(area.topLeft) }
                    }
                    .onGloballyPositioned {
                        visible = it.boundsInWindow().translate(page().touchArea.topLeft - it.positionInWindow())
                    }
                    .pointerInput(place) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            // Un dito fermo trema sempre un po': la pagina si sposta solo
                            // oltre una certa distanza, se no la pressione lunga non riesce.
                            var travelled = Offset.Zero
                            do {
                                val event = awaitPointerEvent()
                                // Già usato da altri: una maniglia o una pressione lunga.
                                val taken = event.changes.any { it.isConsumed }
                                if (!taken) travelled += event.calculatePan()
                                val moving = travelled.getDistance() > viewConfiguration.touchSlop
                                if (!taken && (event.changes.size > 1 || scale > 1f && moving)) {
                                    val newScale = (scale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                                    offset = if (newScale == 1f) Offset.Zero else place.clamp(offset + event.calculatePan(), newScale)
                                    if (newScale != scale) {
                                        scale = newScale
                                        onZoomChange(scale > 1f)
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(place) {
                        detectTapGestures(
                            onTap = { tapped() },
                            onLongPress = { longPressed(it + page().touchArea.topLeft, page()) },
                            onDoubleTap = { touched ->
                                val tap = touched + page().touchArea.topLeft
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = DOUBLE_TAP_ZOOM
                                    offset = place.clamp((place.center - tap) * (DOUBLE_TAP_ZOOM - 1f), DOUBLE_TAP_ZOOM)
                                }
                                onZoomChange(scale > 1f)
                            },
                        )
                    },
            )
            Box(
                Modifier
                    .offset { IntOffset(place.left.roundToInt(), place.top.roundToInt()) }
                    .size(place.width.dp(), place.height.dp())
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            ) {
                content()
            }
            overlay(page()) { visible }
        }
    }
}
