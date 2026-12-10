package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodifica le immagini riducendole a una larghezza obiettivo.
 *
 * Una scansione a piena risoluzione occupa decine di MB: con dieci pagine e un
 * nastro di miniature si arriva presto a OutOfMemory. Due passaggi: prima solo i
 * bordi con inJustDecodeBounds, poi la decodifica già ridotta.
 */
object Images {

    /**
     * Decodifica l'immagine puntata da [uri] riducendola a circa [reqWidth]
     * pixel di larghezza.
     *
     * Due passaggi: il primo legge solo le dimensioni senza allocare i pixel, il
     * secondo decodifica già in scala ridotta. `inSampleSize` accetta solo
     * potenze di due, quindi la larghezza finale non è esatta, ma non scende mai
     * sotto l'obiettivo.
     *
     * @return null se l'immagine non è leggibile
     */
    suspend fun decodeSampled(context: Context, uri: Uri, reqWidth: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0) return@runCatching null

                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSizeFor(bounds.outWidth, reqWidth)
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }.getOrNull()
        }

    /**
     * Come l'altra forma, ma da byte già in memoria: le pagine dell'archivio
     * arrivano decifrate in un ByteArray, mai da un file in chiaro.
     *
     * `inSampleSize` lavora per potenze di due, quindi da solo può lasciare
     * un'immagine larga fino al doppio dell'obiettivo. Per lo schermo è troppo:
     * se avanza più di un quarto, si riduce alla misura esatta.
     *
     * @return null se i byte non sono un'immagine leggibile
     */
    fun decodeSampled(bytes: ByteArray, reqWidth: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return@runCatching null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, reqWidth)
        }
        val sampled = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: return@runCatching null
        if (reqWidth <= 0 || sampled.width <= reqWidth * 5 / 4) return@runCatching sampled

        val height = (sampled.height.toLong() * reqWidth / sampled.width).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(sampled, reqWidth, height, true).also {
            if (it !== sampled) sampled.recycle()
        }
    }.getOrNull()

    /** La potenza di due più grande che tiene la larghezza sopra l'obiettivo. */
    fun sampleSizeFor(sourceWidth: Int, reqWidth: Int): Int {
        var sample = 1
        while (reqWidth > 0 && sourceWidth / (sample * 2) >= reqWidth) {
            sample *= 2
        }
        return sample
    }
}
