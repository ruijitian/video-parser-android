package com.example.videoparser.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveActionTest {
    @Test
    fun releasesBusyStateAfterSuccessAndFailureResults() = runBlocking {
        val busy = mutableListOf<Boolean>()
        val results = mutableListOf<Result<String>>()

        runSaveAction({ busy += it }, { Result.success("saved") }, { results += it })
        runSaveAction({ busy += it }, { Result.failure(IllegalStateException("failed")) }, { results += it })

        assertEquals(listOf(true, false, true, false), busy)
        assertEquals("saved", results[0].getOrThrow())
        assertEquals("failed", results[1].exceptionOrNull()?.message)
    }

    @Test
    fun convertsThrownErrorsToFailureAndReleasesBusyState() = runBlocking {
        val busy = mutableListOf<Boolean>()
        var failure: Throwable? = null

        runSaveAction<String>(
            setBusy = { busy += it },
            action = { error("cache unavailable") },
            onResult = { failure = it.exceptionOrNull() }
        )

        assertEquals(listOf(true, false), busy)
        assertEquals("cache unavailable", failure?.message)
    }

    @Test
    fun releasesBusyStateIfResultHandlingThrows() = runBlocking {
        val busy = mutableListOf<Boolean>()
        var failure: IllegalStateException? = null
        try {
            runSaveAction({ busy += it }, { Result.success("saved") }) {
                error("history unavailable")
            }
        } catch (error: IllegalStateException) {
            failure = error
        }
        assertEquals("history unavailable", failure?.message)
        assertEquals(listOf(true, false), busy)
    }

    @Test
    fun cancellationPropagatesAndStillReleasesBusyState() = runBlocking {
        val busy = mutableListOf<Boolean>()
        var cancelled = false

        try {
            runSaveAction<String>(
                setBusy = { busy += it },
                action = { throw CancellationException("stopped") },
                onResult = { error("cancelled save must not report a result") }
            )
        } catch (_: CancellationException) {
            cancelled = true
        }

        assertTrue(cancelled)
        assertEquals(listOf(true, false), busy)
    }
}
