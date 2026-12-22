package it.example.docscan.ui

import it.example.docscan.data.Images
import it.example.docscan.data.runCatchingCancellable
import it.example.docscan.ocr.Ocr
import it.example.docscan.ocr.PageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Larghezza a cui si rilegge una pagina salvata: sufficiente per l'OCR e leggera in memoria. */
private const val OCR_WIDTH = 2000

/** Null se l'immagine non si decodifica o la lettura fallisce. */
internal suspend fun readJpegText(ocr: Ocr, bytes: ByteArray): PageText? {
    val bitmap = withContext(Dispatchers.Default) { Images.decodeSampled(bytes, OCR_WIDTH) } ?: return null
    return try {
        runCatchingCancellable { ocr.readPage(bitmap) }.getOrNull()
    } finally {
        bitmap.recycle()
    }
}
