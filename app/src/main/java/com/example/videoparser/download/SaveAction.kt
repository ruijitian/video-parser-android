package com.example.videoparser.download

import kotlinx.coroutines.CancellationException

/** Keeps save controls usable when a repository call throws before returning its Result. */
internal suspend fun <T> runSaveAction(
    setBusy: (Boolean) -> Unit,
    action: suspend () -> Result<T>,
    onResult: (Result<T>) -> Unit
) {
    try {
        setBusy(true)
        val result = try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
        onResult(result)
    } finally {
        setBusy(false)
    }
}
