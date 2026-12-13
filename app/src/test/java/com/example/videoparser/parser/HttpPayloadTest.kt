package com.example.videoparser.parser

import okhttp3.ResponseBody.Companion.toResponseBody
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
}
