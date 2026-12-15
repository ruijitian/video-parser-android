package com.example.videoparser.parser

import okhttp3.ResponseBody
import java.io.IOException

/** Bound decoded input before allocating an unbounded String or JSON tree. */
internal fun ResponseBody.readParserText(): String {
    val limit = 5 * 1024 * 1024
    val length = contentLength()
    if (length > limit) throw IOException("页面内容超过 5 MiB 限制")
    source().use { source ->
        if (source.request(limit + 1L)) throw IOException("页面内容超过 5 MiB 限制")
        return source.readString(Charsets.UTF_8)
    }
}

internal fun isRetryableHttpStatus(status: Int): Boolean =
    status == 408 || status == 425 || status == 429 || status in 500..599
