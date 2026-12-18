package com.example.videoparser.parser.pixiv

import com.example.videoparser.core.PixivMedia
import com.example.videoparser.core.RustCore
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseFailure
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.VideoInfo
import com.example.videoparser.model.VideoPlatform
import com.example.videoparser.parser.VideoParser
import com.example.videoparser.parser.readParserText
import com.example.videoparser.parser.isRetryableHttpStatus
import com.example.videoparser.parser.PayloadTooLargeException
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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

class PixivParser(client: OkHttpClient) : VideoParser {
    private val publicClient = client.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .authenticator(Authenticator.NONE)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun parse(link: VideoLink): ParseResult = parse(link, null)

    suspend fun parse(link: VideoLink, rawSessionCookie: String?): ParseResult = withContext(Dispatchers.IO) {
        val canonical = VideoLink.parse(link.uri.toString()).getOrNull()
        val id = canonical?.takeIf { it.platform == VideoPlatform.PIXIV }?.id
            ?.takeIf { it.isNotBlank() && it.length <= 20 && it.all(Char::isDigit) }
            ?: return@withContext ParseResult.Failure(ParseFailure.INVALID_LINK)
        val kind = canonical.kind?.takeIf { it == "ILLUST" || it == "NOVEL" }
            ?: return@withContext ParseResult.Failure(ParseFailure.INVALID_LINK)
        val cookie = sanitizePixivCookie(rawSessionCookie)

        val metadata = when (val result = request(metadataUrl(kind, id), cookie)) {
            is RequestResult.Body -> JsonParser.parseString(result.value)
                .takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: return@withContext ParseResult.Failure(ParseFailure.MALFORMED)
            is RequestResult.Error -> return@withContext ParseResult.Failure(result.reason)
        }
        val apiError = metadata.get("error")?.asBoolean == true
        val pages = if (kind == "ILLUST" && !apiError) {
            when (val result = request("$PIXIV_API/illust/$id/pages?lang=zh", cookie)) {
                is RequestResult.Body -> {
                    val response = runCatching { JsonParser.parseString(result.value) }.getOrNull()
                    val envelope = response?.takeIf { it.isJsonObject }?.asJsonObject
                    if (envelope?.get("error")?.asBoolean == true) {
                        val message = runCatching { envelope.get("message")?.asString.orEmpty() }
                            .getOrDefault("")
                            .lowercase()
                        val reason = if (message.contains("login") || message.contains("restrict")) {
                            ParseFailure.LOGIN_REQUIRED
                        } else {
                            ParseFailure.PLATFORM_BLOCKED
                        }
                        return@withContext ParseResult.Failure(reason)
                    }
                    when {
                        response?.isJsonArray == true -> response.asJsonArray
                        envelope?.get("body")?.isJsonArray == true -> envelope.getAsJsonArray("body")
                        else -> null
                    } ?: return@withContext ParseResult.Failure(ParseFailure.MALFORMED)
                }
                is RequestResult.Error -> return@withContext ParseResult.Failure(result.reason)
            }
        } else null

        val payload = JsonObject().apply {
            add("metadata", metadata)
            pages?.let { add("pages", it) }
        }
        val media = runCatching {
            RustCore.decode(
                "pixivMedia",
                payload.toString(),
                PixivMedia::class.java,
                RustCore.json(mapOf("id" to id, "kind" to kind, "session" to (cookie != null)))
            )
        }.getOrNull() ?: return@withContext ParseResult.Failure(ParseFailure.MALFORMED)
        if (media.error != null) {
            return@withContext ParseResult.Failure(
                ParseFailure.entries.firstOrNull { it.name == media.error } ?: ParseFailure.MALFORMED
            )
        }
        if (media.images.isEmpty() && media.novelText.isNullOrBlank()) {
            return@withContext ParseResult.Failure(ParseFailure.NO_MEDIA)
        }
        ParseResult.Success(
            VideoInfo(
                platform = VideoPlatform.PIXIV,
                id = media.id,
                title = media.title,
                author = media.author,
                coverUrl = media.coverUrl,
                variants = emptyList(),
                images = media.images,
                novelText = media.novelText
            )
        )
    }

    private suspend fun request(url: String, cookie: String?): RequestResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", PIXIV_REFERER)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .apply { cookie?.let { header("Cookie", it) } }
            .build()
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                publicClient.newCall(request).execute().use { response ->
                    if (isRetryableHttpStatus(response.code)) {
                        if (attempt + 1 < MAX_ATTEMPTS) {
                            delay(RETRY_DELAY_MS)
                            return@use
                        }
                        return RequestResult.Error(ParseFailure.NETWORK)
                    }
                    if (!response.isSuccessful) {
                        val reason = when (response.code) {
                            401 -> ParseFailure.LOGIN_REQUIRED
                            404 -> ParseFailure.NO_MEDIA
                            403 -> ParseFailure.PLATFORM_BLOCKED
                            else -> ParseFailure.NETWORK
                        }
                        return RequestResult.Error(reason)
                    }
                    val body = response.body ?: return RequestResult.Error(ParseFailure.MALFORMED)
                    return RequestResult.Body(body.readParserText())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: PayloadTooLargeException) {
                return RequestResult.Error(ParseFailure.MALFORMED)
            } catch (_: IOException) {
                if (attempt + 1 == MAX_ATTEMPTS) return RequestResult.Error(ParseFailure.NETWORK)
                delay(RETRY_DELAY_MS)
            } catch (_: IllegalArgumentException) {
                return RequestResult.Error(ParseFailure.MALFORMED)
            }
        }
        return RequestResult.Error(ParseFailure.NETWORK)
    }

    private fun metadataUrl(kind: String, id: String) = when (kind) {
        "ILLUST" -> "$PIXIV_API/illust/$id?lang=zh"
        else -> "$PIXIV_API/novel/$id?lang=zh"
    }

    private sealed interface RequestResult {
        data class Body(val value: String) : RequestResult
        data class Error(val reason: ParseFailure) : RequestResult
    }

    private companion object {
        const val PIXIV_API = "https://www.pixiv.net/ajax"
        const val PIXIV_REFERER = "https://www.pixiv.net/"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
        const val MAX_ATTEMPTS = 2
        const val RETRY_DELAY_MS = 250L
    }
}

internal fun sanitizePixivCookie(raw: String?): String? {
    if (raw.isNullOrBlank() || raw.length > MAX_COOKIE_CHARS ||
        raw.any { it.isISOControl() }
    ) return null
    val allowed = setOf("PHPSESSID", "device_token")
    val cookies = raw.split(';').mapNotNull { part ->
        val separator = part.indexOf('=')
        if (separator <= 0) return@mapNotNull null
        val name = part.substring(0, separator).trim()
        val value = part.substring(separator + 1).trim()
        if (name !in allowed || value.isEmpty() || value.length > 4096 ||
            value.any(Char::isWhitespace) ||
            value.any { it.code !in 0x21..0x7e || it == ';' }
        ) return@mapNotNull null
        name to value
    }.toMap()
    val session = cookies["PHPSESSID"] ?: return null
    return buildList {
        add("PHPSESSID=$session")
        cookies["device_token"]?.let { add("device_token=$it") }
    }.joinToString("; ")
}

internal fun pixivCookieFromOfficialOrigins(homeCookie: String?, accountCookie: String?): String? =
    sanitizePixivCookie(listOfNotNull(homeCookie, accountCookie).joinToString("; "))

internal enum class PixivLoginAction {
    PAGE_LOADED,
    USER_CONFIRMED
}

internal fun pixivCookieForExplicitSubmission(rawCookie: String?, action: PixivLoginAction): String? =
    if (action == PixivLoginAction.USER_CONFIRMED) sanitizePixivCookie(rawCookie) else null

internal const val PIXIV_NOVEL_PREVIEW_LIMIT = 320

internal fun pixivNovelPreview(text: String): String {
    val body = text.trim()
    val codePoints = body.codePointCount(0, body.length)
    if (codePoints <= PIXIV_NOVEL_PREVIEW_LIMIT) return body
    val end = body.offsetByCodePoints(0, PIXIV_NOVEL_PREVIEW_LIMIT)
    return body.substring(0, end).trimEnd() + "\n\n…预览已截断，完整内容可保存为 TXT。"
}

private const val MAX_COOKIE_CHARS = 8192
