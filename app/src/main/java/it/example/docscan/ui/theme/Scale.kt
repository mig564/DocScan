package it.example.docscan.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Raggi degli angoli e corpi del testo: ogni valore dell'interfaccia viene da qui. */

/** Dentro le carte: miniature, quadratini, pastiglie piccole. */
val CornerSmall = RoundedCornerShape(4.dp)

/** Contenitori veri: campi, carte, fogli, riquadri di scelta. */
val CornerMedium = RoundedCornerShape(12.dp)

/** Riquadri di dialogo e altre superfici alte: con [CornerRound] diventerebbero ovali. */
val CornerLarge = RoundedCornerShape(20.dp)

/** Tondo pieno, per pulsanti circolari e pastiglie. */
val CornerRound = RoundedCornerShape(50)

val CornerSheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/** Titolo di schermata. L'unico corpo grande dell'app. */
val TextDisplay = 25.sp

/** Titolo di sezione o di foglio. */
val TextTitle = 18.5.sp

/** Sottotitolo, voci di elenco importanti. */
val TextSubtitle = 16.5.sp

/** Testo corrente: pulsanti, righe, contenuto. */
val TextBody = 14.5.sp

/** Testo di servizio: etichette, voci secondarie. */
val TextLabel = 12.5.sp

/** Dati e contatori: date sotto le carte, numeri di pagina, avvisi. */
val TextMeta = 11.5.sp
