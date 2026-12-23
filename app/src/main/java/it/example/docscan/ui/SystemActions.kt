package it.example.docscan.ui

import android.net.Uri

/** Ciò che l'interfaccia chiede all'Activity, perché serve una schermata del sistema. */
interface SystemActions {

    /** Apre lo scanner per la scansione in revisione. */
    fun startScan()

    /** Apre lo scanner per aggiungere o rifare una pagina di un documento salvato. */
    fun startPageScan(request: PageScanRequest)

    /** Manda uno o più PDF a un'altra app. */
    fun sharePdfs(uris: List<Uri>)

    /** Apre un PDF in sola lettura in un'altra app. */
    fun openPdf(uri: Uri)

    /** Chiede dove salvare il PDF, proponendo [name]. */
    fun pickExportFile(name: String)

    /** Chiede la cartella predefinita per l'esportazione. */
    fun pickExportFolder()

    /** Chiede impronta, volto o PIN ed esegue [then] se l'identità è confermata. */
    fun confirmIdentity(then: () -> Unit)

    fun unlock()

    /** Nasconde o mostra il contenuto dell'app nelle schermate recenti e negli screenshot. */
    fun setHideScreens(hide: Boolean)
}
