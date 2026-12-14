package com.example.videoparser.download

import org.junit.Assert.assertEquals
import org.junit.Test

class TextDocumentTest {
    @Test fun savedPixivNovelUsesUtf8AndPreservesParagraphs() {
        val text = "天地自从容\n\n# 第二章\n\n落花入梦"

        assertEquals(text, encodeTextDocument(text).toString(Charsets.UTF_8))
    }

    @Test fun refusesTextDocumentsLargerThanFiveMiB() {
        val error = runCatching { encodeTextDocument("a".repeat(5 * 1024 * 1024 + 1)) }.exceptionOrNull()

        assertEquals("文本文档超过 5 MiB 限制", error?.message)
    }
}
