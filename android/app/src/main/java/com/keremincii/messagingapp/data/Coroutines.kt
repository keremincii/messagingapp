package com.keremincii.messagingapp.data

import kotlin.coroutines.cancellation.CancellationException

// runCatching gibi ama coroutine iptalini yutmaz
inline fun <T> runSuspendCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
