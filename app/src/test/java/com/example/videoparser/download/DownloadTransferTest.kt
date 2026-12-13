package com.example.videoparser.download

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class DownloadTransferTest {
    @Test fun copiesExactBytesAndThrottlesProgressWithFinalCompletion() {
        val bytes = ByteArray(COPY_BUFFER_BYTES * 10) { (it % 251).toByte() }
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        var clock = 0L
        val total = copyDownload(ByteArrayInputStream(bytes), output, bytes.size.toLong(), bytes.size.toLong(),
            { current, _ -> progress += current }, {}, { clock.also { clock += 50_000_000L } })
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(bytes.size.toLong(), total)
        assertEquals(5, progress.size)
        assertEquals(bytes.size.toLong(), progress.last())
    }
    @Test fun rejectsTruncatedResponse() {
        assertThrows(IOException::class.java) {
            copyDownload(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), 2, 100, { _, _ -> }, {})
        }
    }
    @Test fun neverWritesBeyondLimitEvenWithoutContentLength() {
        val output = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            copyDownload(ByteArrayInputStream(ByteArray(65)), output, -1, 64, { _, _ -> }, {})
        }
        assertEquals(0, output.size())
    }
    @Test fun cancellationStopsBeforeWriting() {
        val output = ByteArrayOutputStream()
        assertThrows(CancellationException::class.java) {
            copyDownload(ByteArrayInputStream(ByteArray(64)), output, 64, 64, { _, _ -> }, { throw CancellationException() })
        }
        assertEquals(0, output.size())
    }
}
