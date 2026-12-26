package com.example.videoparser.download

import com.example.videoparser.core.RustCore
import com.example.videoparser.model.MediaImage
import com.example.videoparser.parser.isRetryableHttpStatus
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URI

internal fun downloadImageToFile(
    image: MediaImage, temp: File, client: OkHttpClient,
    ensureActive: () -> Unit = {}, onProgress: (Long, Long) -> Unit = { _, _ -> }
): String = firstSuccessfulCandidate((listOf(image.url) + image.fallbackUrls).distinct()) { candidate ->
    retryTransientCandidate {
    ensureActive()
    client.executeMediaRequest(candidate, "图片地址",
        { URI(requireNotNull(RustCore.url(it, "image")) { "图片地址不在安全平台允许列表中" }) },
        { uri -> Request.Builder().url(uri.toString())
            .header("Referer", when (uri.host) {
                "pbs.twimg.com" -> "https://x.com/"
                "i.pximg.net" -> "https://www.pixiv.net/"
                else -> "https://www.douyin.com/"
            })
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .build() }, ensureActive).use { response ->
        if (isRetryableHttpStatus(response.code)) throw IOException("图片请求暂时失败：HTTP ${response.code}")
        check(response.isSuccessful) { "图片请求失败：HTTP ${response.code}" }
        val body = response.body ?: error("图片内容为空")
        val mime = body.contentType()?.let { "${it.type}/${it.subtype}" }?.lowercase() ?: "image/jpeg"
        require(mime in setOf("image/jpeg", "image/png", "image/webp", "image/avif", "image/gif")) { "响应不是受支持的图片格式" }
        val length = body.contentLength()
        require(length <= MAX_IMAGE_BYTES) { "图片超过 30 MiB 限制" }
        onProgress(0, length)
        body.byteStream().use { input -> temp.outputStream().buffered(COPY_BUFFER_BYTES).use { output ->
            copyDownload(input, output, length, MAX_IMAGE_BYTES, onProgress, ensureActive)
        } }
        if (temp.length() == 0L) throw IOException("图片内容为空")
        val gifHeader = temp.inputStream().use { input ->
            val head = ByteArray(6)
            input.read(head) == 6 && head.toString(Charsets.US_ASCII) in setOf("GIF87a", "GIF89a")
        }
        require(mime != "image/gif" || gifHeader) { "GIF 文件头无效" }
        if (gifHeader) "image/gif" else mime
    }
    }
}

private const val MAX_IMAGE_BYTES = 30L * 1024 * 1024
