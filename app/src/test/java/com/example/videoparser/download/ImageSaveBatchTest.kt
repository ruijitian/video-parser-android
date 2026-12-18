package com.example.videoparser.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ImageSaveBatchTest {
    @Test fun keepsSuccessesAndContinuesAfterFailureWithoutDuplicatingSelections() = runBlocking {
        val saved = mutableListOf<Int>()
        val progress = mutableListOf<Int>()
        val result = runImageSaveBatch(listOf(0, 1, 1, 2),
            save = { if (it == 1) error("HTTP 403") else Result.success("uri:$it") },
            onSaved = { index, _ -> saved += index },
            onProgress = { position, total -> assertEquals(3, total); progress += position })
        assertEquals(listOf(0, 2), saved)
        assertEquals(2, result.saved)
        assertEquals(mapOf(1 to "HTTP 403"), result.failures)
        assertEquals(listOf(0, 1, 2), progress)
    }

    @Test fun cancellationPreservesEarlierSuccessAndStopsLaterImages() {
        val saved = mutableListOf<Int>()
        assertThrows(CancellationException::class.java) {
            runBlocking {
                runImageSaveBatch(listOf(0, 1, 2),
                    save = { if (it == 1) Result.failure(CancellationException("stop")) else Result.success(it) },
                    onSaved = { index, _ -> saved += index })
            }
        }
        assertEquals(listOf(0), saved)
    }
}
