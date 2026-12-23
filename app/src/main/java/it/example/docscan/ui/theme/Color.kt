package it.example.docscan.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Superfici neutre più il blu dell'icona. I nomi pubblici in fondo al file seguono da
// soli il tema attivo.
val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * [onBase] è il colore del testo sopra [base]: scuro nel tema scuro, dove
 * l'accento è schiarito.
 */
internal class AccentTones(
    val base: Color,
    val strong: Color,
    val onBase: Color,
    val container: Color,
    val onContainer: Color,
    val tint: Color,
    val onTint: Color,
)

private val BlueLight = AccentTones(
    base = Color(0xFF2B4C8C), strong = Color(0xFF1E3A6E), onBase = Color(0xFFFFFFFF),
    container = Color(0xFFDEE5F3), onContainer = Color(0xFF12244A),
    tint = Color(0xFFEFF2F9), onTint = Color(0xFF24406F),
)
private val BlueDark = AccentTones(
    base = Color(0xFF9DB6E3), strong = Color(0xFFB7CAED), onBase = Color(0xFF0C1526),
    container = Color(0xFF22334F), onContainer = Color(0xFFD6E1F3),
    tint = Color(0xFF1A2231), onTint = Color(0xFFC3D1E8),
)

internal fun tonesFor(dark: Boolean): AccentTones = if (dark) BlueDark else BlueLight

private val LSurface = Color(0xFFFFFFFF)
private val LSurfaceDim = Color(0xFFEDEDEB)
private val LSurfaceContainer = Color(0xFFF1F1EF)

private val LOnSurface = Color(0xFF20201E)
private val LOnSurfaceStrong = Color(0xFF33332F)
private val LOnSurfaceMid = Color(0xFF4C4C48)
private val LOnSurfaceSoft = Color(0xFF3E3E3A)
// Grigio dei testi secondari, con contrasto di almeno 4,5:1 anche sui
// contenitori, perché lo si usa per spiegazioni piccole.
private val LOnSurfaceVariant = Color(0xFF6B6B64)
private val LOnSurfaceFaint = Color(0xFF8D8D87)

private val LOutline = Color(0xFFD9D9D4)
private val LOutlineSoft = Color(0xFFE5E5E1)
private val LOutlineFaint = Color(0xFFEEEEEB)
private val LOutlineDashed = Color(0xFFCBCBC5)
private val LOutlineControl = Color(0xFF8A8A84)

private val LDangerText = Color(0xFF8C2F1E)
private val LDangerContainer = Color(0xFFF6E2DD)
private val LWarnText = Color(0xFF8A5A08)
private val LWarnContainer = Color(0xFFF5EBD8)

private val LToastBg = Color(0xFF2A2A28)
private val LToastText = Color(0xFFF1F1EE)

private val LPaperEdge = Color(0xFFDCDCD6)
private val LBottomBar = Color(0xFFF2F2F0)
private val LScrim = Color(0x6B121212)

private val DSurface = Color(0xFF1C1D20)
private val DSurfaceDim = Color(0xFF151514)
private val DSurfaceContainer = Color(0xFF262625)

private val DOnSurface = Color(0xFFE9E9E5)
private val DOnSurfaceStrong = Color(0xFFD6D6D1)
private val DOnSurfaceMid = Color(0xFFC0C0BA)
private val DOnSurfaceSoft = Color(0xFFC9C9C3)
private val DOnSurfaceVariant = Color(0xFF9A9A93)
private val DOnSurfaceFaint = Color(0xFF7C7C76)

private val DOutline = Color(0xFF464643)
private val DOutlineSoft = Color(0xFF2F2F2D)
private val DOutlineFaint = Color(0xFF262624)
private val DOutlineDashed = Color(0xFF575752)
private val DOutlineControl = Color(0xFF78786F)

private val DDangerText = Color(0xFFF2B4A2)
private val DDangerContainer = Color(0xFF4A1E14)
private val DWarnText = Color(0xFFF3CB8B)
private val DWarnContainer = Color(0xFF42300B)

// Il toast si inverte: chiaro su scuro di giorno, scuro su chiaro di notte.
private val DToastBg = Color(0xFFE9E9E5)
private val DToastText = Color(0xFF1C1C1B)

private val DPaperEdge = Color(0xFF6C6C67)
private val DBottomBar = Color(0xFF232322)
private val DScrim = Color(0x9E000000)

private fun pick(dark: Boolean, light: Color, night: Color) = if (dark) night else light

private val tones: AccentTones
    @Composable @ReadOnlyComposable
    get() = tonesFor(LocalDarkTheme.current)

val Accent: Color @Composable @ReadOnlyComposable get() = tones.base
val AccentStrong: Color @Composable @ReadOnlyComposable get() = tones.strong
val OnAccent: Color @Composable @ReadOnlyComposable get() = tones.onBase
val AccentContainer: Color @Composable @ReadOnlyComposable get() = tones.container
val OnAccentContainer: Color @Composable @ReadOnlyComposable get() = tones.onContainer
val AccentTint: Color @Composable @ReadOnlyComposable get() = tones.tint
val OnAccentTint: Color @Composable @ReadOnlyComposable get() = tones.onTint

val Surface: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LSurface, DSurface)
val SurfaceDim: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LSurfaceDim, DSurfaceDim)
val SurfaceContainer: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LSurfaceContainer, DSurfaceContainer)

val OnSurface: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOnSurface, DOnSurface)
val OnSurfaceStrong: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOnSurfaceStrong, DOnSurfaceStrong)
val OnSurfaceMid: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOnSurfaceMid, DOnSurfaceMid)
val OnSurfaceSoft: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOnSurfaceSoft, DOnSurfaceSoft)
val OnSurfaceVariant: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOnSurfaceVariant, DOnSurfaceVariant)
val OnSurfaceFaint: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOnSurfaceFaint, DOnSurfaceFaint)

val Outline: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOutline, DOutline)
val OutlineSoft: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOutlineSoft, DOutlineSoft)
val OutlineFaint: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOutlineFaint, DOutlineFaint)
val OutlineDashed: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOutlineDashed, DOutlineDashed)

/**
 * Bordo dei controlli che si riconoscono solo dal contorno, come le opzioni non
 * scelte. Ha contrasto di almeno 3:1 sul fondo e sui contenitori; i filetti
 * di separazione invece possono restare tenui.
 */
val OutlineControl: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LOutlineControl, DOutlineControl)

val DangerText: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LDangerText, DDangerText)
val DangerContainer: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LDangerContainer, DDangerContainer)
val WarnText: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LWarnText, DWarnText)
val WarnContainer: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LWarnContainer, DWarnContainer)

val ToastBg: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LToastBg, DToastBg)
val ToastText: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LToastText, DToastText)

/** Il toast ha il fondo invertito rispetto al tema, quindi serve l'accento dell'altro tema. */
val ToastAccent: Color
    @Composable @ReadOnlyComposable
    get() = tonesFor(!LocalDarkTheme.current).base

val PaperEdge: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LPaperEdge, DPaperEdge)
val BottomBar: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LBottomBar, DBottomBar)

/** Il grigio intorno alle miniature che non riempiono il riquadro. */
val ThumbBackground: Color
    @Composable @ReadOnlyComposable
    get() = pick(LocalDarkTheme.current, Color(0x1F8A949E), Color(0x1AC5CED8))
val ThumbEdge = Color(0x668A949E)

/** Testo sopra una pagina, che resta bianca anche nel tema scuro. */
val OnPaper = LOnSurfaceVariant

/** Il blu sopra una pagina: quello chiaro del tema scuro sul bianco non si vedrebbe. */
val AccentOnPaper = BlueLight.base

val Scrim: Color @Composable @ReadOnlyComposable get() = pick(LocalDarkTheme.current, LScrim, DScrim)

/** Fa capire che la lista continua sotto la barra in fondo. */
val BottomFade: Brush
    @Composable @ReadOnlyComposable
    get() = Brush.verticalGradient(
        listOf(Color.Transparent, pick(LocalDarkTheme.current, LSurface, DSurface)),
    )

// Valori grezzi per gli schemi Material, che si costruiscono fuori dalla
// composizione e quindi non possono leggere i CompositionLocal.
internal object LightRaw {
    val surface = LSurface
    val onSurface = LOnSurface
    val surfaceContainer = LSurfaceContainer
    val onSurfaceVariant = LOnSurfaceVariant
    val outline = LOutline
    val outlineSoft = LOutlineSoft
    val dangerText = LDangerText
    val dangerContainer = LDangerContainer
}

internal object DarkRaw {
    val surface = DSurface
    val onSurface = DOnSurface
    val surfaceContainer = DSurfaceContainer
    val onSurfaceVariant = DOnSurfaceVariant
    val outline = DOutline
    val outlineSoft = DOutlineSoft
    val dangerText = DDangerText
    val dangerContainer = DDangerContainer
}
