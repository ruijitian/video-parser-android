package com.example.videoparser.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class ImageSaveResult(val saved: Int, val failures: Map<Int, String>)

/** A failed image does not stop later images; publish each success immediately. */
internal suspend fun <T> runImageSaveBatch(
    indices: List<Int>,
    save: suspend (Int) -> Result<T>,
    onSaved: (Int, T) -> Unit,
    onProgress: (Int, Int) -> Unit = { _, _ -> }
): ImageSaveResult {
    val failures = linkedMapOf<Int, String>()
    var saved = 0
    val queue = indices.distinct()
    for ((position, index) in queue.withIndex()) {
        currentCoroutineContext().ensureActive()
        onProgress(position, queue.size)
        val result = try { save(index) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Result.failure(error) }
        result.fold(
            onSuccess = { onSaved(index, it); saved++ },
            onFailure = {
                if (it is CancellationException) throw it
                failures[index] = it.message ?: "未知错误"
            }
        )
    }
    return ImageSaveResult(saved, failures)
}
