package it.example.docscan.ui

import android.graphics.Bitmap
import android.util.LruCache
import it.example.docscan.data.DocumentRecord
import it.example.docscan.data.DocumentRepository
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Miniature della prima pagina dei documenti. Restano solo in memoria, perché su
 * disco sarebbero copie in chiaro di pagine cifrate.
 */
class Thumbnails(private val repo: DocumentRepository) {

    // La chiave è il nome del file della pagina, che cambia a ogni modifica: una
    // miniatura vecchia non può ricomparire.
    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    // Una pagina intera decifrata pesa qualche megabyte, quindi poche alla volta.
    private val decoding = Semaphore(2)

    /** Null se la pagina non si legge. */
    suspend fun load(record: DocumentRecord): Bitmap? {
        val file = record.pageFiles.firstOrNull() ?: return null
        cache.get(file)?.let { return it }
        return decoding.withPermit {
            cache.get(file) ?: repo.pageBitmap(record, 0, WIDTH)?.also { cache.put(file, it) }
        }
    }

    /** La miniatura solo se è già pronta, senza leggerla dal disco. */
    fun ready(record: DocumentRecord): Bitmap? = record.pageFiles.firstOrNull()?.let(cache::get)

    fun clear() = cache.evictAll()

    private companion object {
        const val WIDTH = 200
        const val CACHE_BYTES = 16 * 1024 * 1024
    }
}
