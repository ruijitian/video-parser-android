package com.example.videoparser.parser.x

import com.example.videoparser.core.RustCore
import com.example.videoparser.core.XMedia
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseFailure
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.VideoInfo
import com.example.videoparser.model.VideoPlatform
import com.example.videoparser.parser.VideoParser
import com.example.videoparser.parser.readParserText
import com.example.videoparser.parser.isRetryableHttpStatus
import com.example.videoparser.parser.PayloadTooLargeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class XParser(client: OkHttpClient) : VideoParser {
    // Metadata endpoints never receive the user's platform session or follow redirects.
    private val publicClient = client.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES).authenticator(Authenticator.NONE)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS).build()

    override suspend fun parse(link: VideoLink): ParseResult = withContext(Dispatchers.IO) {
        val canonical = VideoLink.parse(link.uri.toString()).getOrNull()
        val id = canonical?.takeIf { it.platform == VideoPlatform.X }?.id
            ?: return@withContext ParseResult.Failure(ParseFailure.INVALID_LINK)
        val urls = listOf(
            "https://cdn.syndication.twimg.com/tweet-result?id=$id&lang=en&token=0",
            "https://api.fxtwitter.com/status/$id"
        )
        var failure = ParseFailure.NO_MEDIA
        for ((index, url) in urls.withIndex()) {
            when (val result = request(url, id, retryMissing = index == 1)) {
                is ParseResult.Success -> return@withContext result
                is ParseResult.Profile -> return@withContext ParseResult.Failure(ParseFailure.MALFORMED)
                is ParseResult.Failure -> {
                    failure = result.reason
                    if (failure == ParseFailure.LOGIN_REQUIRED) return@withContext result
                }
            }
        }
        ParseResult.Failure(failure)
    }

    private suspend fun request(url: String, id: String, retryMissing: Boolean): ParseResult {
        val request = Request.Builder().url(url)
            .header("User-Agent", "VideoParser/0.12.0")
            .header("Cache-Control", "no-cache")
            .header("Accept", "application/json").build()
        var failure = ParseFailure.NETWORK
        repeat(2) { attempt ->
            try {
                publicClient.newCall(request).execute().use { response ->
                    if (!isRetryableHttpStatus(response.code)) {
                        if (!response.isSuccessful) {
                            failure = when (response.code) {
                                401 -> ParseFailure.LOGIN_REQUIRED
                                404 -> ParseFailure.NO_MEDIA
                                else -> ParseFailure.PLATFORM_BLOCKED
                            }
                        } else {
                            val media = response.body?.readParserText()?.let {
                                RustCore.decode("xMedia", it, XMedia::class.java, RustCore.json(mapOf("id" to id)))
                            } ?: return ParseResult.Failure(ParseFailure.MALFORMED)
                            if (media.error == null) {
                                return ParseResult.Success(VideoInfo(VideoPlatform.X, media.id, media.title, media.author,
                                    media.coverUrl, media.variants, media.images))
                            }
                            failure = ParseFailure.entries.firstOrNull { it.name == media.error } ?: ParseFailure.MALFORMED
                        }
                        // The fallback can briefly report no metadata while its upstream fills.
                        if (!retryMissing || failure != ParseFailure.NO_MEDIA) return ParseResult.Failure(failure)
                    } else failure = ParseFailure.NETWORK
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: PayloadTooLargeException) {
                return ParseResult.Failure(ParseFailure.MALFORMED)
            } catch (_: IOException) {
                failure = ParseFailure.NETWORK
                // Bounded retry happens inside this parse; the user need not submit again.
            } catch (_: IllegalArgumentException) {
                return ParseResult.Failure(ParseFailure.MALFORMED)
            }
            if (attempt == 0) delay(250)
        }
        return ParseResult.Failure(failure)
    }
}
