package it.example.docscan

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import it.example.docscan.data.logProblem

/**
 * Riceve PDF e foto dal menu "Condividi" delle altre app e li passa a
 * [MainActivity]. Non mostra nulla.
 *
 * Serve perché Android aprirebbe la schermata che riceve la condivisione dentro
 * l'altra app. Passando da qui DocScan si apre sempre per conto suo, e se era
 * già aperto si usa quello, senza un secondo DocScan con dati non aggiornati.
 */
class ImportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = sharedUris()
        if (uris.isNotEmpty()) runCatching { forward(uris) }.onFailure { logProblem("shared files not forwarded", it) }
        finish()
    }

    /** I file condivisi, uno o più; nessuno se l'altra app ha mandato dati non validi. */
    private fun sharedUris(): List<Uri> = runCatching {
        when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    /**
     * Apre [MainActivity] con lo stesso intent dell'icona dell'app, più i file.
     * Con un intent diverso, un tocco successivo sull'icona aprirebbe un secondo
     * DocScan. I file stanno anche nel ClipData, che trasmette il permesso di
     * leggerli.
     */
    private fun forward(uris: List<Uri>) {
        val clip = ClipData.newRawUri(null, uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                putParcelableArrayListExtra(MainActivity.EXTRA_IMPORT, ArrayList(uris))
                clipData = clip
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            },
        )
    }
}
