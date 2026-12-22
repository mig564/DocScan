package it.example.docscan.data

import kotlin.coroutines.cancellation.CancellationException

/**
 * Come `runCatching`, ma lascia passare l'annullamento delle coroutine. Va usata
 * quando il blocco chiama funzioni sospese: con `runCatching` una coroutine
 * annullata proseguirebbe come se niente fosse.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
