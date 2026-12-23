package it.example.docscan.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import it.example.docscan.ui.theme.SoftStop

/** Tempi in millisecondi: quando parte il primo pezzo, distanza fra uno e l'altro, durata di ognuno. */
internal class OpeningStep(val start: Int, val gap: Int, val duration: Int, val lastIndex: Int) {

    val end = start + lastIndex * gap + duration

    /**
     * A che punto è il pezzo [index] dopo [elapsed] millisecondi: 0 fuori posto, 1 arrivato.
     * Oltre [lastIndex] si muovono tutti insieme, così un elenco lungo non fa aspettare.
     */
    fun progress(index: Int, elapsed: Float): Float {
        val delay = start + index.coerceAtMost(lastIndex) * gap
        return SoftStop.transform(((elapsed - delay) / duration).coerceIn(0f, 1f))
    }
}

internal val FolderStep = OpeningStep(start = 0, gap = 40, duration = 280, lastIndex = 4)
internal val RowStep = OpeningStep(start = 60, gap = 26, duration = 260, lastIndex = 8)
internal val BarStep = OpeningStep(start = 100, gap = 0, duration = 300, lastIndex = 0)

internal val OpeningMillis = maxOf(FolderStep.end, RowStep.end, BarStep.end)

/** Il tempo passato da quando la schermata iniziale ha cominciato a comparire. */
internal class OpeningMotion {

    private val clock = Animatable(0f)

    /** Da leggere mentre si disegna, così a ogni fotogramma non si ricompone nulla. */
    val elapsed: Float get() = clock.value

    suspend fun play() {
        clock.animateTo(OpeningMillis.toFloat(), tween(OpeningMillis, easing = LinearEasing))
    }
}

/**
 * Prepara l'ingresso della schermata iniziale e lo fa partire quando i documenti sono pronti.
 *
 * @param play vero solo la prima volta che la schermata compare dopo l'avvio
 * @param ready vero quando l'archivio è caricato
 * @param onStarted chiamata alla partenza, per non ripetere l'animazione
 * @return null se la schermata deve comparire già ferma
 */
@Composable
internal fun rememberOpeningMotion(play: Boolean, ready: Boolean, onStarted: () -> Unit): OpeningMotion? {
    val motion = remember { if (play) OpeningMotion() else null }
    LaunchedEffect(ready) {
        if (motion != null && ready) {
            onStarted()
            motion.play()
        }
    }
    return motion
}

/** La cartella numero [index] arriva da destra. */
internal fun Modifier.folderOpening(motion: OpeningMotion?, index: Int): Modifier {
    if (motion == null) return this
    return graphicsLayer {
        val progress = FolderStep.progress(index, motion.elapsed)
        alpha = progress
        translationX = (1f - progress) * 90.dp.toPx()
    }
}

/** La riga numero [index] dell'elenco sale dal basso. */
internal fun Modifier.rowOpening(motion: OpeningMotion?, index: Int): Modifier {
    if (motion == null) return this
    return graphicsLayer {
        val progress = RowStep.progress(index, motion.elapsed)
        alpha = progress
        translationY = (1f - progress) * 34.dp.toPx()
    }
}

/** La barra con il pulsante entra dal bordo in fondo. */
internal fun Modifier.barOpening(motion: OpeningMotion?): Modifier {
    if (motion == null) return this
    return graphicsLayer {
        translationY = (1f - BarStep.progress(0, motion.elapsed)) * size.height
    }
}
