package it.example.docscan.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Raggi degli angoli, altezza delle barre e corpi del testo: le misure comuni a più schermate. */

/** Dentro le carte: miniature, quadratini, pastiglie piccole. */
val CornerSmall = RoundedCornerShape(4.dp)

/** Contenitori veri: campi, carte, fogli, riquadri di scelta. */
val CornerMedium = RoundedCornerShape(12.dp)

/** Riquadri di dialogo e altre superfici alte: con [CornerRound] diventerebbero ovali. */
val CornerLarge = RoundedCornerShape(20.dp)

/** Tondo pieno, per pulsanti circolari e pastiglie. */
val CornerRound = RoundedCornerShape(50)

val CornerSheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/** Barra in fondo: Scansiona e la selezione si danno il cambio nello stesso posto. */
val BottomBarHeight = 86.dp

/** Titolo di schermata. L'unico corpo grande dell'app. */
val TextDisplay = 27.5.sp

/** Titolo di sezione o di foglio. */
val TextTitle = 20.sp

/** Sottotitolo, voci di elenco importanti. */
val TextSubtitle = 18.sp

/** Testo corrente: pulsanti, righe, contenuto. */
val TextBody = 16.sp

/** Testo di servizio: etichette, voci secondarie. */
val TextLabel = 14.sp

/** Dati e contatori: date sotto le carte, numeri di pagina, avvisi. */
val TextMeta = 12.5.sp

/** Nome sulla cartella: segue la larghezza della cartella, non gli altri testi. */
val TextFolderName = 12.5.sp

/** Numero di documenti sulla cartella, e scritta del riquadro che ne crea una nuova. */
val TextFolderCount = 11.5.sp
