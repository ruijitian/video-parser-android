package com.example.videoparser.parser

import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.ResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class HttpPayloadTest {
    @Test fun readsUtf8WithoutChangingContent() {
        val content = "视频标题与作者"
        assertEquals(content, content.toResponseBody().readParserText())
    }
    @Test fun rejectsOversizeResponseBeforeParsing() {
        assertThrows(IOException::class.java) { ByteArray(5 * 1024 * 1024 + 1).toResponseBody().readParserText() }
    }

    @Test fun readsExactlyTheLimitWhenLengthIsUnknown() {
        val content = "x".repeat(5 * 1024 * 1024)
        assertEquals(content, unknownLength(content).readParserText())
    }

    @Test fun rejectsOversizeChunkedResponse() {
        assertThrows(IOException::class.java) { unknownLength("x".repeat(5 * 1024 * 1024 + 1)).readParserText() }
    }

    @Test fun retriesOnlyTransientHttpStatuses() {
        for (status in 100..599) {
            assertEquals("HTTP $status", status in setOf(408, 425, 429) || status >= 500, isRetryableHttpStatus(status))
        }
    }

    @Test fun identifiesOversizedBodiesAsIoButNonTransientFailures() {
        val error = try {
            ByteArray(5 * 1024 * 1024 + 1).toResponseBody().readParserText()
            error("expected oversized payload rejection")
        } catch (expected: PayloadTooLargeException) {
            expected
        }

        assertEquals("页面内容超过 5 MiB 限制", error.message)
        assertTrue(IOException::class.java.isAssignableFrom(error::class.java))
    }

    private fun unknownLength(content: String): ResponseBody = object : ResponseBody() {
        private val buffer = Buffer().writeUtf8(content)
        override fun contentType() = null
        override fun contentLength() = -1L
        override fun source() = buffer
    }
}
