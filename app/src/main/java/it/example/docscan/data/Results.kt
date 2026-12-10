package it.example.docscan.data

import kotlin.coroutines.cancellation.CancellationException

/**
 * Come `runCatching`, ma lascia passare l'annullamento delle coroutine.
 *
 * `runCatching` cattura anche `CancellationException`: dentro una coroutine
 * annullata il lavoro proseguirebbe come se niente fosse. Va usata al posto di
 * `runCatching` ogni volta che il blocco chiama funzioni sospese.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
