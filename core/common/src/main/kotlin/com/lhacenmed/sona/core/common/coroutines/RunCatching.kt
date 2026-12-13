package com.lhacenmed.sona.core.common.coroutines

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching] for code that suspends: any failure becomes the result, but a cancellation is let through - caught, it
 * would leave a coroutine asked to stop running on.
 */
inline fun <R> runSuspendCatching(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
