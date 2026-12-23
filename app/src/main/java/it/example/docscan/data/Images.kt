package it.example.docscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodifica le immagini riducendole a una larghezza obiettivo.
 *
 * Una scansione a piena risoluzione occupa decine di MB, e con dieci pagine
 * più le miniature si finisce presto in OutOfMemory.
 */
object Images {

    // Misure massime di una foto importata: circa 300 dpi su A4.
    private const val IMPORT_SHORT_SIDE = 2480
    private const val IMPORT_LONG_SIDE = 3508

    /**
     * Decodifica [uri] a circa [reqWidth] pixel di larghezza, mai sotto. Un primo
     * passaggio legge solo le dimensioni, il secondo decodifica già ridotto. Null
     * se l'immagine non è leggibile.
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
     * Come la funzione sopra, da byte in memoria. `inSampleSize` accetta solo
     * potenze di due e l'immagine può restare larga il doppio: se supera
     * l'obiettivo di più di un quarto, si riduce alla misura esatta.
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
        sampled.scale(reqWidth, height).also {
            if (it !== sampled) sampled.recycle()
        }
    }.getOrNull()

    /**
     * Converte un'immagine di un'altra app in un JPEG adatto all'archivio: la
     * raddrizza, mette il bianco dietro le parti trasparenti e riduce le foto molto
     * grandi.
     *
     * Ricomprime sempre, perché così spariscono i dati nascosti nella foto, come il
     * luogo dello scatto, che altrimenti finirebbero nel PDF condiviso.
     */
    fun importJpeg(bytes: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = if (bounds.outWidth > bounds.outHeight) IMPORT_LONG_SIDE else IMPORT_SHORT_SIDE
        val source = decodeSampled(bytes, width) ?: throw IllegalArgumentException("not an image")
        val matrix = uprightMatrix(JpegInfo.read(bytes)?.orientation ?: 1)
        val upright = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (upright !== source) source.recycle()
        val opaque = if (upright.hasAlpha()) {
            createBitmap(upright.width, upright.height).also {
                it.eraseColor(Color.WHITE)
                Canvas(it).drawBitmap(upright, 0f, 0f, null)
                upright.recycle()
            }
        } else {
            upright
        }
        return try {
            toJpeg(opaque)
        } finally {
            opaque.recycle()
        }
    }

    fun toJpeg(bitmap: Bitmap, quality: Int = 92): ByteArray = ByteArrayOutputStream().use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) { "JPEG not written" }
        out.toByteArray()
    }

    /** La trasformazione che raddrizza un'immagine con orientamento EXIF [orientation], da 1 a 8. */
    private fun uprightMatrix(orientation: Int) = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
    }

    /**
     * Di quanto ridurre la decodifica: la più grande potenza di due che non scende
     * sotto [reqWidth]. Da 4000 pixel con obiettivo 1200 restituisce 2.
     */
    fun sampleSizeFor(sourceWidth: Int, reqWidth: Int): Int {
        var sample = 1
        while (reqWidth > 0 && sourceWidth / (sample * 2) >= reqWidth) {
            sample *= 2
        }
        return sample
    }

    /**
     * Il JPEG ruotato di [quarterTurns] quarti di giro in senso orario; -1 e 3
     * danno lo stesso risultato.
     */
    fun rotateJpeg(bytes: ByteArray, quarterTurns: Int, quality: Int = 92): ByteArray {
        val turns = Math.floorMod(quarterTurns, 4)
        if (turns == 0) return bytes
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalArgumentException("not an image")
        val matrix = Matrix().apply { postRotate(90f * turns) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) source.recycle()
        return try {
            toJpeg(rotated, quality)
        } finally {
            rotated.recycle()
        }
    }
}
