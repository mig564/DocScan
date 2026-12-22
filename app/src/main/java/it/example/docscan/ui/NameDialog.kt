package it.example.docscan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.example.docscan.R
import it.example.docscan.data.DocumentRecord
import it.example.docscan.ui.theme.CornerMedium
import it.example.docscan.ui.theme.DangerText
import it.example.docscan.ui.theme.Accent
import it.example.docscan.ui.theme.OnAccent
import it.example.docscan.ui.theme.OnSurface
import it.example.docscan.ui.theme.OnSurfaceStrong
import it.example.docscan.ui.theme.Outline
import it.example.docscan.ui.theme.SurfaceContainer
import it.example.docscan.ui.theme.TextBody
import it.example.docscan.ui.theme.TextLabel
import it.example.docscan.ui.theme.TextSubtitle

/**
 * Dialogo per un nome, uguale per documenti e cartelle. È uno solo perché due
 * copie si separerebbero alla prima modifica.
 */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String = stringResource(R.string.save),
    /** Messaggio d'errore, oppure null se il nome va bene. */
    validate: (String) -> String? = { null },
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    // L'errore compare solo dopo un tentativo di conferma. Mostrandolo durante
    // la digitazione, "nome vuoto" comparirebbe prima che l'utente scriva.
    var error by remember(initial) { mutableStateOf<String?>(null) }

    AnimatedDialog(onDismiss = onDismiss) { dialog ->
        /**
         * Azione del pulsante di conferma e del tasto invio. Se il nome non va
         * bene mostra l'errore, altrimenti chiude il dialogo e la rinomina parte
         * a uscita finita.
         */
        fun submit() {
            val problem = validate(draft)
            if (problem != null) error = problem else dialog.confirm { onConfirm(draft) }
        }

        Text(title, fontSize = TextSubtitle, fontWeight = FontWeight.Medium, color = OnSurface)
        Spacer(Modifier.height(14.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(CornerMedium)
                .background(SurfaceContainer)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it; error = null },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                textStyle = TextStyle(fontSize = TextBody, color = OnSurface),
                cursorBrush = SolidColor(Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Spazio riservato all'errore, così il dialogo non cambia altezza quando
        // compare.
        Box(Modifier.fillMaxWidth().height(26.dp), contentAlignment = Alignment.CenterStart) {
            error?.let { Text(it, fontSize = TextLabel, color = DangerText) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CornerMedium)
                    .border(1.dp, Outline, CornerMedium)
                    .clickable { dialog.dismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.cancel), fontSize = TextBody, color = OnSurfaceStrong)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CornerMedium)
                    .background(Accent)
                    .clickable { submit() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    confirmLabel,
                    fontSize = TextBody,
                    fontWeight = FontWeight.Medium,
                    color = OnAccent,
                )
            }
        }
    }
}

/**
 * Dialogo per rinominare un documento, con il titolo attuale già scritto. Rifiuta
 * solo un nome vuoto: un nome già usato lo numera il repository.
 *
 * @param onConfirm riceve il testo digitato
 */
@Composable
fun RenameDialog(record: DocumentRecord, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    // Il testo si legge qui perché `validate` è una lambda normale e non può
    // chiamare funzioni composable.
    val emptyError = stringResource(R.string.msg_name_empty)
    NameDialog(
        title = stringResource(R.string.rename_document),
        initial = record.title,
        validate = { if (it.trim().isBlank()) emptyError else null },
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
