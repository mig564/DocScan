package it.example.docscan.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.ScaleToBounds
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import it.example.docscan.ui.theme.CornerFolder
import it.example.docscan.ui.theme.CornerSmall
import it.example.docscan.ui.theme.SoftStop
import it.example.docscan.ui.theme.folderColor
import it.example.docscan.ui.trash.TrashIconPlace

/** Durata della miniatura che diventa pagina, della cartella e del cestino che si aprono. */
internal const val MorphMillis = 360

internal const val FadeMillis = 200

/**
 * Quello che serve a una schermata per animarsi insieme a quella che la sostituisce.
 *
 * @property list elenco da cui si è aperto il documento. Lo stesso documento sta nella
 *   schermata iniziale e nella sua cartella: senza questo le due righe si confonderebbero
 * @property from schermata che c'era prima
 * @property active falso mentre la schermata sta uscendo
 * @property trashIcon punto da cui si apre il cestino
 */
@OptIn(ExperimentalSharedTransitionApi::class)
class ScreenMotion(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val list: Screen,
    val from: Screen,
    val active: Boolean,
    val trashIcon: TrashIconPlace,
)

/** Null quando la schermata è mostrata da sola: allora non si anima niente. */
val LocalScreenMotion = compositionLocalOf<ScreenMotion?> { null }

/**
 * Mostra [screen] e anima il passaggio da una schermata all'altra.
 *
 * @param list l'elenco che sta dietro al documento aperto
 * @param saved conserva le posizioni di scorrimento degli elenchi
 * @param listKey distingue le posizioni di scorrimento da ricordare, una per elenco
 * @param content la schermata. Il secondo valore è falso mentre sta uscendo
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ScreenTransition(
    screen: Screen,
    list: Screen,
    saved: SaveableStateHolder,
    listKey: String,
    content: @Composable (Screen, Boolean) -> Unit,
) {
    val transition = updateTransition(screen, label = "screen")
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val sharedScope = this
        val trashIcon = remember { TrashIconPlace() }
        transition.AnimatedContent(
            transitionSpec = {
                val toTrash = targetState == Screen.TRASH
                val fromTrash = initialState == Screen.TRASH && targetState == Screen.LIBRARY
                val stayBehind = fadeOut(tween(1, delayMillis = MorphMillis))
                // Chi sta più in profondità resta sopra: entrando compare sulla
                // schermata di prima, tornando indietro la scopre.
                val change = when {
                    // Il cestino si apre e si chiude da sé, con openFromTrashIcon.
                    toTrash || fromTrash -> EnterTransition.None togetherWith stayBehind
                    targetState.depth >= initialState.depth -> fadeIn(tween(FadeMillis)) togetherWith stayBehind
                    else -> EnterTransition.None togetherWith fadeOut(tween(FadeMillis))
                }
                change.targetContentZIndex = targetState.depth.toFloat()
                // Le schermate sono tutte grandi uguali: niente da ridimensionare.
                change using null
            },
        ) { shown ->
            val active = shown == screen
            val from = remember { transition.segment.initialState }
            val shownList = rememberLast(list, active)
            val shownKey = rememberLast(listKey, active)
            val motion = remember(sharedScope, this, shownList, from, active) {
                ScreenMotion(sharedScope, this, if (shown == Screen.DETAIL) shownList else shown, from, active, trashIcon)
            }
            CompositionLocalProvider(LocalScreenMotion provides motion) {
                Box(Modifier.fillMaxSize().ignoreTouches(!active)) {
                    if (shown == Screen.LIBRARY || shown == Screen.FOLDER) {
                        // Tornando da un documento l'elenco è dove lo si era lasciato.
                        saved.SaveableStateProvider(shownKey) { content(shown, active) }
                    } else {
                        content(shown, active)
                    }
                }
            }
        }
    }
}

private val Screen.depth: Int
    get() = when (this) {
        Screen.LIBRARY -> 0
        Screen.FOLDER, Screen.TRASH, Screen.REVIEW -> 1
        Screen.DETAIL -> 2
        Screen.PAGE_EDIT -> 3
    }

/** Un tocco sulla schermata che sta uscendo agirebbe su dati già cambiati. */
private fun Modifier.ignoreTouches(ignore: Boolean): Modifier = pointerInput(ignore) {
    if (!ignore) return@pointerInput
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/**
 * L'ultimo [value] ricevuto con [update] vero. Tiene fermo un contenuto mentre
 * esce, quando i dati da cui viene sono già cambiati.
 */
@Composable
fun <T> rememberLast(value: T, update: Boolean): T {
    val last = remember { arrayOf<Any?>(value) }
    if (update) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T
}

/** La prima pagina di un documento: nell'elenco è la miniatura, nel documento la pagina intera. */
@Composable
fun Modifier.sharedPage(documentId: String): Modifier {
    val motion = LocalScreenMotion.current ?: return this
    return sharedPaper(motion, "page-${motion.list}-$documentId")
}

/** La pagina appena scansionata, che dopo il salvataggio diventa quella del documento. */
@Composable
fun Modifier.sharedScan(): Modifier {
    val motion = LocalScreenMotion.current ?: return this
    return sharedPaper(motion, "scan")
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.sharedPaper(motion: ScreenMotion, key: String): Modifier = with(motion.shared) {
    this@sharedPaper.sharedBounds(
        sharedContentState = rememberSharedContentState(key),
        animatedVisibilityScope = motion.visibility,
        enter = fadeIn(tween(FadeMillis / 2)),
        exit = fadeOut(tween(FadeMillis)),
        boundsTransform = Morph,
        resizeMode = ScaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
        clipInOverlayDuringTransition = OverlayClip(CornerSmall),
    )
}

/** La cartella nella schermata iniziale, che aprendosi diventa [FolderContainer]. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedFolder(folderId: String): Modifier {
    val motion = LocalScreenMotion.current ?: return this
    return with(motion.shared) {
        sharedBounds(
            sharedContentState = rememberSharedContentState("folder-$folderId"),
            animatedVisibilityScope = motion.visibility,
            enter = fadeIn(tween(FadeMillis / 2, delayMillis = MorphMillis - FadeMillis, easing = LinearEasing)),
            exit = fadeOut(tween(FadeMillis / 2, easing = LinearEasing)),
            boundsTransform = Morph,
            resizeMode = ScaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            zIndexInOverlay = 1f,
            clipInOverlayDuringTransition = OverlayClip(CornerFolder),
        )
    }
}

/**
 * Schermata di una cartella, che si allarga dalla cartella toccata. All'inizio è
 * tutta del suo colore, poi il colore svanisce e resta solo nella barra in alto.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FolderContainer(folderId: String, content: @Composable () -> Unit) {
    val motion = LocalScreenMotion.current
    if (motion == null) {
        content()
        return
    }
    with(motion.shared) {
        val state = rememberSharedContentState("folder-$folderId")
        val cover by motion.visibility.transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) {
                    tween(FadeMillis, delayMillis = MorphMillis / 4, easing = LinearEasing)
                } else {
                    tween(FadeMillis / 2, easing = LinearEasing)
                }
            },
            label = "folderCover",
        ) { if (it == EnterExitState.Visible) 0f else 1f }

        Box(
            Modifier
                .sharedBounds(
                    sharedContentState = state,
                    animatedVisibilityScope = motion.visibility,
                    enter = EnterTransition.None,
                    exit = ExitTransition.None,
                    boundsTransform = Morph,
                    resizeMode = ScaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                    clipInOverlayDuringTransition = OverlayClip(CornerFolder),
                )
                .fillMaxSize(),
        ) {
            content()
            // Aprendo un documento la cartella non si richiude: niente colore.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (state.isMatchFound) cover else 0f }
                    .background(folderColor(folderId)),
            )
        }
    }
}

/** Il colore della cartella scende dall'alto quando la scansione è appena stata salvata. */
@Composable
fun Modifier.dropInAfterScan(): Modifier {
    val motion = LocalScreenMotion.current ?: return this
    if (motion.from != Screen.REVIEW) return this
    return with(motion.visibility) {
        animateEnterExit(
            enter = slideInVertically(tween(MorphMillis, easing = SoftStop)) { -it },
            exit = ExitTransition.None,
        )
    }
}

/**
 * Per il bordo di una miniatura: tornando da un documento compare solo alla fine,
 * perché all'inizio sarebbe ingrandito con la pagina e sembrerebbe una cornice.
 */
@Composable
fun Modifier.appearAfterPage(): Modifier {
    val motion = LocalScreenMotion.current ?: return this
    if (motion.from != Screen.DETAIL) return this
    return with(motion.visibility) {
        animateEnterExit(
            enter = fadeIn(tween(FadeMillis, delayMillis = MorphMillis - FadeMillis)),
            exit = ExitTransition.None,
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val Morph = BoundsTransform { _, _ -> tween(MorphMillis, easing = FastOutSlowInEasing) }
