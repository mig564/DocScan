package it.example.docscan

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import it.example.docscan.data.logProblem

/**
 * Passa i PDF ad altre app: "Apri con…" e condivisione.
 *
 * @param strings Context nella lingua dell'app
 * @param onLeaving avvisa che si sta per uscire verso un'altra app
 */
class PdfSender(
    private val activity: Activity,
    private val strings: () -> Context,
    private val onLeaving: () -> Unit,
) {

    /**
     * "Apri con…": apre il PDF in sola lettura in un'altra app, nel task di
     * quell'app, così il blocco di DocScan non la copre.
     */
    fun open(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val showNoApp = {
            Toast.makeText(activity, strings().getString(R.string.msg_no_pdf_app), Toast.LENGTH_SHORT).show()
        }
        if (intent.resolveActivity(activity.packageManager) == null) {
            showNoApp()
            return
        }
        try {
            activity.startActivity(Intent.createChooser(intent, strings().getString(R.string.open_with)))
            // Si segnala solo a selettore aperto, altrimenti l'uscita successiva avrebbe il margine lungo.
            onLeaving()
        } catch (e: ActivityNotFoundException) {
            showNoApp()
        } catch (e: Exception) {
            logProblem("open with failed", e)
            Toast.makeText(activity, strings().getString(R.string.msg_open_failed), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Apre il selettore di sistema per mandare uno o più PDF a un'altra app.
     * DocScan non compare fra le scelte, perché i documenti li ha già.
     */
    fun share(uris: List<Uri>) {
        val single = uris.singleOrNull()
        val intent = Intent(if (single != null) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/pdf"
            if (single != null) putExtra(Intent.EXTRA_STREAM, single)
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val ownReceiver = arrayOf(ComponentName(activity, ImportActivity::class.java))
        val title = strings().getString(R.string.share_document)
        onLeaving()
        runCatching {
            activity.startActivity(
                Intent.createChooser(intent, title).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ownReceiver),
            )
        }
            .onFailure {
                Toast.makeText(activity, strings().getString(R.string.msg_no_app), Toast.LENGTH_SHORT).show()
            }
    }
}
