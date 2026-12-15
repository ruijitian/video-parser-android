package com.example.videoparser.parser.douyin

import com.example.videoparser.model.MediaVariant
import com.example.videoparser.core.RustCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

/** Public playback may expose renditions omitted by the detail API. Never trust the requested ratio. */
internal suspend fun probeDouyinPlaybackVariants(
    mediaId: String?, sourceEdge: Int, videoId: String, referer: String,
    client: OkHttpClient, userAgent: String, existingShortEdge: Int
): List<MediaVariant> = coroutineScope {
    val id = mediaId ?: return@coroutineScope emptyList()
    val ratios = RustCore.decode("ratios", id, Array<String>::class.java, sourceEdge.toString() + ":" + existingShortEdge)
        ?: return@coroutineScope emptyList()
    if (ratios.isEmpty()) return@coroutineScope emptyList()
    val probeClient = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    ratios.map { ratio -> async {
        try {
            val playUrl = HttpUrl.Builder().scheme("https").host("aweme.snssdk.com")
                .addPathSegments("aweme/v1/play/").addQueryParameter("video_id", id)
                .addQueryParameter("ratio", ratio).addQueryParameter("line", "0").build().toString()
            val verified = probeMp4(playUrl, probeClient, referer, userAgent) ?: return@async null
            val edge = minOf(verified.width, verified.height)
            val label = when { edge >= 2160 -> "4K"; edge >= 1400 -> "2K"; else -> "${edge}P" }
            MediaVariant("douyin-$videoId-verified-$ratio", label, verified.url, refererUrl = referer,
                fallbackVideoUrls = listOf(playUrl))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null // A failed supplemental request must not discard already usable media.
        }
    } }.awaitAll().filterNotNull()
}

private data class VerifiedPlayback(val width: Int, val height: Int, val url: String)
private data class ProbeChunk(val bytes: ByteArray, val url: String, val total: Long?)
private const val PROBE_BYTES = 128 * 1024
private val CONTENT_RANGE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+|[*])")

private fun probeMp4(url: String, client: OkHttpClient, referer: String, userAgent: String): VerifiedPlayback? {
    var offset = 0L
    var resolvedUrl = url
    repeat(3) {
        val chunk = readProbeRange(resolvedUrl, offset, client, referer, userAgent) ?: return null
        resolvedUrl = chunk.url
        if (offset == 0L && (chunk.bytes.size < 12 || String(chunk.bytes, 4, 4, Charsets.US_ASCII) != "ftyp")) return null
        val metadata = RustCore.inspectMp4(chunk.bytes, offset)
        if (metadata[0] > 0 && metadata[1] > 0) return VerifiedPlayback(metadata[0].toInt(), metadata[1].toInt(), resolvedUrl)
        val next = metadata[2]
        if (next <= offset || chunk.total?.let { next >= it } == true) return null
        offset = next
    }
    return null
}

private fun readProbeRange(url: String, offset: Long, client: OkHttpClient, referer: String, userAgent: String): ProbeChunk? {
    var uri = URI(url)
    repeat(6) {
        if (!isAllowedDouyinPlaybackUri(uri)) return null
        val request = Request.Builder().url(uri.toString()).header("User-Agent", userAgent)
            .header("Referer", referer).header("Accept-Encoding", "identity")
            .header("Range", "bytes=$offset-${offset + PROBE_BYTES - 1}").build()
        client.newCall(request).execute().use { response ->
            if (response.code in 300..399) {
                uri = uri.resolve(response.header("Location") ?: return null)
            } else {
                if (response.code != 200 && response.code != 206) return null
                if (offset > 0 && response.code != 206) return null
                val range = response.header("Content-Range")?.let {
                    CONTENT_RANGE.matchEntire(it)
                }
                if (response.code == 206 && range?.groupValues?.get(1)?.toLongOrNull() != offset) return null
                val body = response.body ?: return null
                val bytes = ByteArray(PROBE_BYTES)
                var used = 0
                body.byteStream().use { input ->
                    while (used < bytes.size) {
                        val read = input.read(bytes, used, bytes.size - used)
                        if (read < 0) break
                        if (read == 0) return null
                        used += read
                    }
                }
                return ProbeChunk(if (used == bytes.size) bytes else bytes.copyOf(used), uri.toString(), range?.groupValues?.get(3)?.toLongOrNull())
            }
        }
    }
    return null
}

internal fun isAllowedDouyinPlaybackUri(uri: URI?): Boolean =
    uri != null && RustCore.url(uri.toString(), "douyin") != null
