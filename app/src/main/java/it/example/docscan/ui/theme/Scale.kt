package it.example.docscan.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Le due scale del progetto: cinque raggi degli angoli e sei corpi del testo.
 *
 * Ogni raggio e ogni corpo del testo dell'interfaccia viene da qui, perché
 * riquadri arrotondati in modo appena diverso sembrano messi insieme a caso.
 * Quando sembra servire un valore nuovo, quasi sempre va bene uno di questi.
 */

// ---------------------------------------------------------------- Raggi

/** Dentro le carte: miniature, quadratini, pastiglie piccole. */
val CornerSmall = RoundedCornerShape(4.dp)

/** Contenitori veri: campi, carte, fogli, riquadri di scelta. */
val CornerMedium = RoundedCornerShape(12.dp)

/**
 * Superfici che coprono la schermata: i riquadri di dialogo.
 *
 * Va usato dove l'altezza non è fissa. Un riquadro alto arrotondato con
 * [CornerRound] diventa un ovale, e le curve tagliano il contenuto agli
 * angoli, a partire dal titolo in cima.
 */
val CornerLarge = RoundedCornerShape(20.dp)

/**
 * Tondo pieno, per i pulsanti circolari e le pastiglie.
 *
 * È una percentuale pari a metà del lato più corto. Su un quadrato di 44dp
 * dà un cerchio, su una fascia alta 38dp una pastiglia. Su un elemento alto e
 * senza misura fissa darebbe un ovale: lì va usato [CornerLarge].
 */
val CornerRound = RoundedCornerShape(50)

/** Il bordo alto dei fogli che salgono dal basso. */
val CornerSheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

// ---------------------------------------------------------------- Corpi

/** Titolo di schermata. L'unico corpo grande dell'app. */
val TextDisplay = 26.sp

/** Titolo di sezione o di foglio. */
val TextTitle = 19.sp

/** Sottotitolo, voci di elenco importanti. */
val TextSubtitle = 17.sp

/** Testo corrente: pulsanti, righe, contenuto. */
val TextBody = 15.sp

/** Testo di servizio: etichette, voci secondarie. */
val TextLabel = 13.sp

/** Dati e contatori: date sotto le carte, numeri di pagina, avvisi. */
val TextMeta = 11.sp
