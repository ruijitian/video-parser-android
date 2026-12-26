package com.example.videoparser.parser.bilibili

import com.example.videoparser.core.BiliPlay
import com.example.videoparser.core.BiliView
import com.example.videoparser.core.RustCore
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.*
import com.example.videoparser.parser.VideoParser
import com.example.videoparser.parser.readParserText
import com.example.videoparser.parser.isRetryableHttpStatus
import com.example.videoparser.parser.PayloadTooLargeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI

class BilibiliParser(private val client: OkHttpClient, private val cookieHeader: String? = null): VideoParser {
    private val redirectClient by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    override suspend fun parse(link: VideoLink): ParseResult = withContext(Dispatchers.IO) {
        try {
            val resolved = if (link.kind == "USER" || link.id != null) link else resolveLink(link.uri)
                ?: return@withContext failure(ParseFailure.INVALID_LINK)
            if (resolved.kind == "USER") {
                val mid = resolved.id?.takeIf { it.matches(Regex("[0-9]{1,20}")) }
                    ?: return@withContext failure(ParseFailure.INVALID_LINK)
                return@withContext ParseResult.Profile(VideoPlatform.BILIBILI, mid)
            }
            val bvid = resolved.id?.takeIf { it.matches(Regex("BV[0-9A-Za-z]{10,}")) }
                ?: return@withContext failure(ParseFailure.INVALID_LINK)
            val view = request("https://api.bilibili.com/x/web-interface/view?bvid=$bvid", "biliView", BiliView::class.java)
                ?: return@withContext failure(ParseFailure.NETWORK)
            view.error?.let { return@withContext failure(ParseFailure.valueOf(it)) }
            val context = RustCore.json(mapOf("bvid" to bvid))
            val initial = request(playUrl(bvid, view.cid, DEFAULT_QUALITY), "biliPlay", BiliPlay::class.java, context)
                ?: return@withContext failure(ParseFailure.NETWORK)
            initial.error?.let { return@withContext failure(ParseFailure.valueOf(it)) }
            val variants = linkedMapOf<String, MediaVariant>()
            initial.variants.forEach { variants[it.id] = it }
            // A DASH response commonly includes every actual quality: reuse all tracks.
            for (quality in (initial.accepted + initial.quality).distinct()) {
                if ("bilibili-$bvid-$quality" in variants || quality == initial.quality || quality == DEFAULT_QUALITY) continue
                val supplemental = request(playUrl(bvid, view.cid, quality), "biliPlay", BiliPlay::class.java, context) ?: continue
                if (supplemental.error == null) supplemental.variants.forEach { variants.putIfAbsent(it.id, it) }
            }
            if (variants.isEmpty()) return@withContext failure(ParseFailure.NO_MEDIA)
            val order = initial.accepted.withIndex().associate { "bilibili-$bvid-" + it.value to it.index }
            val ordered = variants.values.sortedBy { order[it.id] ?: Int.MAX_VALUE }
            ParseResult.Success(VideoInfo(VideoPlatform.BILIBILI, bvid, view.title, view.author, view.coverUrl, ordered))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure(ParseFailure.NETWORK)
        }
    }

    private suspend fun <T> request(url: String, operation: String, type: Class<T>, context: String = ""): T? {
        val builder = Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Referer", "https://www.bilibili.com/")
        cookieHeader?.takeIf(String::isNotBlank)?.let { builder.header("Cookie", it) }
        val request = builder.build()
        repeat(MAX_REQUEST_ATTEMPTS) { attempt ->
            try {
                client.newCall(request).execute().use { response ->
                    if (!isRetryableHttpStatus(response.code)) {
                        if (!response.isSuccessful) return null
                        return response.body?.readParserText()?.let {
                            RustCore.decode(operation, it, type, context)
                        }
                    }
                }
            } catch (_: PayloadTooLargeException) {
                return null
            } catch (_: IOException) { /* Retry transient transport failures. */ }
            if (attempt + 1 < MAX_REQUEST_ATTEMPTS) delay(RETRY_DELAY_MS * (attempt + 1))
        }
        return null
    }

    private fun playUrl(bvid: String, cid: Long, quality: Int): String =
        "https://api.bilibili.com/x/player/playurl?bvid=$bvid&cid=$cid&qn=$quality&fnval=4048&fourk=1"

    private suspend fun resolveLink(start: URI): VideoLink? {
        var uri = start
        repeat(6) {
            val link = VideoLink.parse(uri.toString()).getOrNull()?.takeIf { it.platform == VideoPlatform.BILIBILI } ?: return null
            if (link.kind == "USER" || link.id != null) return link
            val request = Request.Builder().url(uri.toString()).header("User-Agent", USER_AGENT).build()
            var location: String? = null
            for (attempt in 0 until MAX_REQUEST_ATTEMPTS) {
                try {
                    redirectClient.newCall(request).execute().use { response ->
                        if (!isRetryableHttpStatus(response.code)) {
                            if (response.code !in 300..399) return null
                            location = response.header("Location") ?: return null
                        }
                    }
                } catch (_: IOException) { /* Retry transient transport failures. */ }
                if (location != null) break
                if (attempt + 1 < MAX_REQUEST_ATTEMPTS) delay(RETRY_DELAY_MS * (attempt + 1))
            }
            uri = uri.resolve(location ?: return null)
        }
        return VideoLink.parse(uri.toString()).getOrNull()?.takeIf { it.platform == VideoPlatform.BILIBILI }
    }

    private fun failure(reason: ParseFailure) = ParseResult.Failure(reason)
    private companion object {
        const val DEFAULT_QUALITY = 32
        const val MAX_REQUEST_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 250L
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36"
    }
}
