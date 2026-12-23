package it.example.docscan.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import it.example.docscan.ocr.PageText
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * I PDF che escono dall'archivio: salvati dove vuole l'utente, oppure copiati in
 * chiaro nella cache per condividerli o aprirli con un'altra app.
 */
class PdfExporter(private val context: Context, private val files: ArchiveFiles) {

    private companion object {
        /** Cartella nella cache con le copie in chiaro. */
        const val SHARE_DIR = "condivisi"
    }

    /**
     * Scrive il PDF decifrato nel file scelto dall'utente.
     *
     * Il PDF si decifra prima di aprire la destinazione, così se non si legge un
     * file da sovrascrivere resta com'era. Se la scrittura si interrompe il file si
     * cancella, perché un PDF rotto sembrerebbe un'esportazione riuscita.
     */
    suspend fun exportTo(record: DocumentRecord, destination: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val bytes = record.pdfFile?.let { name -> runCatching { files.store.read(name) }.getOrNull() }
            val stream = bytes?.let { runCatching { openTruncating(destination) }.getOrNull() }
            if (bytes == null || stream == null) {
                discardIfEmpty(destination)
                return@withContext false
            }
            val ok = runCatching { stream.use { it.write(bytes) } }.isSuccess
            if (!ok) runCatching { DocumentsContract.deleteDocument(context.contentResolver, destination) }
            ok
        }

    sealed interface TreeExport {
        data class Written(val uri: Uri) : TreeExport

        /** La cartella non è più raggiungibile perché il permesso è stato revocato o la cartella eliminata. */
        data object FolderLost : TreeExport

        data object Failed : TreeExport
    }

    /**
     * Scrive il PDF nella cartella predefinita [treeUri]. Si decifra prima di
     * creare il file, così se non si legge nella cartella non compare niente.
     */
    suspend fun exportToTree(
        record: DocumentRecord,
        treeUri: Uri,
        fileName: String,
    ): TreeExport = withContext(Dispatchers.IO) {
        val bytes = record.pdfFile?.let { name -> runCatching { files.store.read(name) }.getOrNull() }
            ?: return@withContext TreeExport.Failed
        val target = try {
            val dirUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
            DocumentsContract.createDocument(context.contentResolver, dirUri, "application/pdf", fileName)
                ?: return@withContext TreeExport.Failed
        } catch (e: SecurityException) {
            return@withContext TreeExport.FolderLost
        } catch (e: FileNotFoundException) {
            return@withContext TreeExport.FolderLost
        } catch (e: Exception) {
            return@withContext TreeExport.Failed
        }

        val written = runCatching { openTruncating(target)?.use { it.write(bytes); true } ?: false }
            .getOrDefault(false)
        if (written) {
            TreeExport.Written(target)
        } else {
            // Il file è stato creato ma non scritto. Un PDF vuoto con il nome
            // giusto sembrerebbe un'esportazione riuscita, quindi si cancella.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            TreeExport.Failed
        }
    }

    /**
     * Cancella [uri] se è vuoto, come il file che il selettore di sistema crea
     * prima che l'app ci scriva. Un file con del contenuto è dell'utente e resta.
     */
    suspend fun discardIfEmpty(uri: Uri) {
        withContext(Dispatchers.IO) {
            val size = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                }
            }.getOrNull()
            if (size == 0L) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }
    }

    /**
     * Apre [uri] in scrittura, svuotandolo. Null se il provider non lo apre.
     *
     * Usa "wt" al posto del predefinito "w" perché alcuni provider con "w" non
     * troncano: sovrascrivendo un file più lungo, la sua coda resterebbe in
     * fondo al PDF.
     */
    private fun openTruncating(uri: Uri): OutputStream? = context.contentResolver.openOutputStream(uri, "wt")

    /**
     * PDF di una scansione non ancora salvata, da condividere. La copia in chiaro
     * va in cacheDir/condivisi e la cancella [clearShareCache].
     */
    suspend fun forSharing(
        pageUris: List<Uri>,
        scanMode: ScanMode,
        fitMode: FitMode,
        fileName: String,
        pageText: List<PageText?>? = null,
    ): Uri? = withContext(Dispatchers.IO) {
        val bytes = files.buildPdf(pageUris, scanMode, fitMode, pageText, fileName)
            ?: return@withContext null
        runCatching { writeShareCopy(fileName, bytes) }
            .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /**
     * PDF di un documento in archivio, decifrato nella stessa cartella. Null se
     * manca o non si legge.
     */
    suspend fun forSharing(record: DocumentRecord): Uri? = withContext(Dispatchers.IO) {
        val pdfName = record.pdfFile ?: return@withContext null
        runCatching { writeShareCopy(record.title, files.store.read(pdfName)) }
            .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
    }

    /**
     * I PDF di più documenti. Due con lo stesso nome ricevono file diversi,
     * altrimenti il secondo sostituirebbe il primo.
     */
    suspend fun allForSharing(records: List<DocumentRecord>): List<Uri> = withContext(Dispatchers.IO) {
        val taken = mutableSetOf<String>()
        records.mapNotNull { record ->
            val pdfName = record.pdfFile ?: return@mapNotNull null
            val title = ArchiveRules.uniqueTitle(files.fileTitle(record.title), taken)
            taken += title.lowercase()
            runCatching { writeShareCopy(title, files.store.read(pdfName)) }
                .onFailure { logProblem("plain PDF copy not prepared", it) }.getOrNull()
        }
    }

    private fun writeShareCopy(title: String, bytes: ByteArray): Uri {
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        val out = File(dir, "${files.fileTitle(title)}.pdf")
        out.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
    }

    /** Cancella i PDF in chiaro preparati per altre app. */
    fun clearShareCache() {
        File(context.cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() }
    }
}
