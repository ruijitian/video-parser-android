package com.example.videoparser.download

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal const val COPY_BUFFER_BYTES = 64 * 1024

/** Bounded streaming with cancellation checks and at most ten UI updates per second. */
internal fun copyDownload(
    input: InputStream, output: OutputStream, length: Long, limit: Long,
    onProgress: (Long, Long) -> Unit, checkActive: () -> Unit, nowNanos: () -> Long = System::nanoTime
): Long {
    if (length > limit) throw IOException("下载内容超过大小限制")
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var total = 0L
    var reported = -1L
    var lastUpdate = nowNanos()
    while (true) {
        checkActive()
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) throw IOException("下载读取停滞")
        if (count > limit - total) throw IOException("下载内容超过大小限制")
        output.write(buffer, 0, count)
        total += count
        val now = nowNanos()
        if (now - lastUpdate >= 100_000_000L) {
            onProgress(total, length)
            reported = total
            lastUpdate = now
        }
    }
    if (length >= 0 && total != length) throw IOException("下载内容长度不完整")
    if (reported != total) onProgress(total, length)
    return total
}
