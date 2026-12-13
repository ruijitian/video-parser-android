package com.example.videoparser.parser

import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Bound decoded input before allocating an unbounded String or JSON tree. */
internal fun ResponseBody.readParserText(): String {
    val limit = 5 * 1024 * 1024
    val length = contentLength()
    if (length > limit) throw IOException("页面内容超过 5 MiB 限制")
    val output = ByteArrayOutputStream(if (length in 0..limit.toLong()) length.toInt() else 8192)
    byteStream().use { input ->
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) throw IOException("页面读取停滞")
            total += count
            if (total > limit) throw IOException("页面内容超过 5 MiB 限制")
            output.write(buffer, 0, count)
        }
    }
    return output.toString(Charsets.UTF_8.name())
}
