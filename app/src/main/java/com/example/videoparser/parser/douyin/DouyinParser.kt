package com.example.videoparser.parser.douyin

import com.example.videoparser.core.DouyinMedia
import com.example.videoparser.core.MergedVariants
import com.example.videoparser.core.RustCore
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.*
import com.example.videoparser.parser.VideoParser
import com.example.videoparser.parser.readParserText
import com.example.videoparser.parser.isRetryableHttpStatus
import com.example.videoparser.parser.PayloadTooLargeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.LinkedHashMap

class DouyinParser(
    private val client: OkHttpClient,
    private val anonymousCookieJar: CookieJar = InMemoryDouyinCookieJar()
): VideoParser {
    private val anonymousSessionClient by lazy {
        client.newBuilder().cookieJar(anonymousCookieJar).followRedirects(false).followSslRedirects(false).build()
    }
    private val successfulParses = ExpiringLruCache<String, ParseResult.Success>(32, 60_000_000_000L)
    private val shareAliases = ExpiringLruCache<String, String>(32, 60_000_000_000L)

    override suspend fun parse(link: VideoLink): ParseResult {
        val cacheKey = successfulParseCacheKey(link)
        successfulParses[shareAliases[cacheKey] ?: cacheKey]?.let { return it }
        return parseUncached(link, cacheKey)
    }

    private fun successfulParseCacheKey(link: VideoLink): String {
        val id = link.id?.takeIf(String::isNotBlank)
            ?: return "${link.platform}:${link.uri.normalize()}"
        val kind = link.kind ?: if (
            link.uri.path.contains("/note/") || link.uri.path.contains("/share/slides/") ||
            link.uri.path.contains("/share/note/")
        ) "NOTE" else "VIDEO"
        return "${link.platform}:$kind:$id"
    }

    private suspend fun parseUncached(link: VideoLink, inputKey: String): ParseResult = withContext(Dispatchers.IO) {
        try {
            val session = anonymousSessionClient
            val uri = resolveVideoUri(link.uri, session) ?: return@withContext failure(ParseFailure.INVALID_LINK)
            val resolved = VideoLink.parse(uri.toString()).getOrNull() ?: return@withContext failure(ParseFailure.INVALID_LINK)
            val id = resolved.id ?: return@withContext failure(ParseFailure.INVALID_LINK)
            if (resolved.kind == "USER") return@withContext ParseResult.Profile(VideoPlatform.DOUYIN, id)
            val canonical = successfulParseCacheKey(resolved)
            if (inputKey != canonical) shareAliases.put(inputKey, canonical)
            successfulParses[canonical]?.let { return@withContext it }
            parseResolved(uri, id, session).also { if (it is ParseResult.Success) successfulParses.put(canonical, it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure(ParseFailure.NETWORK)
        }
    }

    private suspend fun parseResolved(uri: URI, id: String, session: OkHttpClient): ParseResult {
        val isNote = uri.path.contains("/note/") || uri.path.contains("/share/slides/")
        val referer = URI(uri.scheme, uri.authority, uri.path, null, null).toString()
        val context = RustCore.json(mapOf("id" to id, "referer" to referer, "note" to isNote))
        val request = Request.Builder().url(uri.toString()).header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8").header("Referer", "https://www.iesdouyin.com/").build()
        val page = requestMedia(request, 4, context, session)
        var detail = if (isNote) {
            if (page == null) fetchNote(id, uri, context, session) else null
        } else fetchVideo(id, uri, context, session)
        var media = page ?: detail
        if (isNote && media?.images?.isNotEmpty() == true &&
            (media.variants.isNotEmpty() || media.images.any { it.motionVariants.isNotEmpty() })) {
            val images = probeMotionImageVariants(media.images, id, referer, session)
            return ParseResult.Success(VideoInfo(
                VideoPlatform.DOUYIN, id, media.title, media.author, media.coverUrl,
                media.variants, images
            ))
        }
        if (isNote) {
            val videoContext = RustCore.json(mapOf("id" to id, "referer" to referer, "note" to false))
            detail = fetchVideo(id, uri, videoContext, session)
            val hasMotionVideo = media?.variants?.isNotEmpty() == true || detail?.variants?.isNotEmpty() == true ||
                media?.images.orEmpty().any { it.motionVariants.isNotEmpty() } ||
                detail?.images.orEmpty().any { it.motionVariants.isNotEmpty() }
            if (!hasMotionVideo) {
                val images = mergeImages(media?.images.orEmpty(), detail?.images.orEmpty())
                if (images.isNotEmpty()) {
                    val imageMedia = media?.takeIf { it.images.isNotEmpty() } ?: detail!!
                    return ParseResult.Success(VideoInfo(
                        VideoPlatform.DOUYIN, id, imageMedia.title, imageMedia.author,
                        imageMedia.coverUrl ?: images.firstOrNull()?.url, emptyList(), images
                    ))
                }
                if (detail == null) {
                    return failure(if (media == null) ParseFailure.PLATFORM_BLOCKED else ParseFailure.NO_MEDIA)
                }
                return failure(ParseFailure.NO_MEDIA)
            }
            if (media == null) media = detail
        }
        val resolvedMedia = media ?: return failure(ParseFailure.PLATFORM_BLOCKED)
        val available = if (detail == null || detail === resolvedMedia) MergedVariants(resolvedMedia.variants, resolvedMedia.maxEdge)
            else merge(detail.variants + resolvedMedia.variants)
        val playback = detail?.takeIf { it.mediaId != null } ?: resolvedMedia
        val verified = probeDouyinPlaybackVariants(
            playback.mediaId, playback.sourceEdge, id, referer, session, USER_AGENT, available.maxEdge
        )
        val variants = if (verified.isEmpty()) available.variants else merge(verified + available.variants).variants
        val usable = variants.ifEmpty { listOfNotNull(detail?.fallbackVariant ?: resolvedMedia.fallbackVariant) }
        val images = probeMotionImageVariants(
            mergeImages(resolvedMedia.images, detail?.images.orEmpty()), id, referer, session
        )
        if (usable.isEmpty() && images.isEmpty()) return failure(ParseFailure.NO_MEDIA)
        return ParseResult.Success(VideoInfo(
            VideoPlatform.DOUYIN, id, resolvedMedia.title, resolvedMedia.author,
            resolvedMedia.coverUrl ?: detail?.coverUrl ?: images.firstOrNull()?.url,
            usable, images
        ))
    }

    private fun merge(variants: List<MediaVariant>): MergedVariants =
        requireNotNull(RustCore.decode("merge", RustCore.json(variants), MergedVariants::class.java))

    private fun mergeImages(first: List<MediaImage>, second: List<MediaImage>): List<MediaImage> {
        if (first.isEmpty()) return second
        if (second.isEmpty() || first === second) return first
        val images = first.toMutableList()
        // Only match across sources, never by position, filename, or the generated image-N ID.
        val byAsset = first.indices.filter { first[it].id.startsWith("asset:") }.groupBy { first[it].id }
        val byUrl = first.indices.associateBy { first[it].url }
        val matched = BooleanArray(first.size)
        for (image in second) {
            val index = byUrl[image.url]?.takeUnless { i ->
                matched[i] || (first[i].id.startsWith("asset:") && image.id.startsWith("asset:") && first[i].id != image.id)
            } ?: byAsset[image.id]?.firstOrNull { !matched[it] }
            if (index == null) {
                images.add(image)
                continue
            }
            matched[index] = true
            val previous = first[index]
            val mirrors = (previous.fallbackUrls + image.url + image.fallbackUrls).distinct().filterNot { it == previous.url }
            images[index] = previous.copy(
                fallbackUrls = mirrors,
                motionVariants = when {
                    image.motionVariants.isEmpty() -> previous.motionVariants
                    previous.motionVariants.isEmpty() -> image.motionVariants
                    else -> merge(previous.motionVariants + image.motionVariants).variants
                },
                motionMediaId = previous.motionMediaId ?: image.motionMediaId,
                motionSourceEdge = maxOf(previous.motionSourceEdge, image.motionSourceEdge)
            )
        }
        return images
    }

    private suspend fun probeMotionImageVariants(
        images: List<MediaImage>, videoId: String, referer: String, session: OkHttpClient
    ): List<MediaImage> {
        if (images.none { it.motionMediaId != null }) return images
        return coroutineScope {
            val probeSlots = Semaphore(2)
            images.map { image -> async {
                val mediaId = image.motionMediaId ?: return@async image
                val existingEdge = image.motionVariants.maxOfOrNull { variant ->
                    when (variant.label.substringBefore(" · ").uppercase()) {
                        "8K" -> 4320
                        "4K" -> 2160
                        "2K" -> 1440
                        else -> variant.label.substringBefore(" · ").removeSuffix("P").toIntOrNull() ?: 0
                    }
                } ?: 0
                val verified = probeSlots.withPermit {
                    probeDouyinPlaybackVariants(
                        mediaId, image.motionSourceEdge, videoId, referer, session, USER_AGENT, existingEdge
                    )
                }
                if (verified.isEmpty()) image else image.copy(
                    motionVariants = merge(verified + image.motionVariants).variants
                )
            } }.awaitAll()
        }
    }

    private suspend fun requestMedia(request: Request, attempts: Int, context: String, session: OkHttpClient, retryEmpty: Boolean = true): DouyinMedia? {
        repeat(attempts) { attempt ->
            try {
                session.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        response.body?.readParserText()?.let { RustCore.decode("douyin", it, DouyinMedia::class.java, context) }?.let { return it }
                        if (!retryEmpty) return null
                    } else if (!isRetryableHttpStatus(response.code)) return null
                }
            } catch (_: PayloadTooLargeException) {
                return null
            } catch (_: IOException) { /* Retry transient transport failures within one user action. */ }
            if (attempt + 1 < attempts) delay(RETRY_DELAY_MS * (attempt + 1))
        }
        return null
    }

    private suspend fun fetchNote(id: String, uri: URI, context: String, session: OkHttpClient): DouyinMedia? {
        for ((path, parameter) in listOf("web/api/v2/aweme/slidesinfo/" to "aweme_ids", "web/api/v2/aweme/iteminfo/" to "item_ids")) {
            val url = HttpUrl.Builder().scheme("https").host("www.douyin.com").addPathSegments(path)
                .addQueryParameter(parameter, id).addQueryParameter("aid", "6383").build()
            requestMedia(apiRequest(url, uri), 2, context, session)?.let { return it }
        }
        return null
    }

    private suspend fun fetchVideo(id: String, uri: URI, context: String, session: OkHttpClient): DouyinMedia? {
        val url = HttpUrl.Builder().scheme("https").host("api.amemv.com").addPathSegments("aweme/v1/aweme/detail/")
            .addQueryParameter("aweme_id", id).addQueryParameter("aid", "6383").addQueryParameter("device_platform", "web")
            .addQueryParameter("version_code", "190500").addQueryParameter("version_name", "19.5.0").build()
        return requestMedia(apiRequest(url, uri), 2, context, session, retryEmpty = false)
    }

    private fun apiRequest(url: HttpUrl, uri: URI) = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        .header("Accept", "application/json, text/plain, */*").header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .header("Referer", uri.toString()).build()

    private suspend fun resolveVideoUri(start: URI, session: OkHttpClient): URI? {
        var uri = start
        repeat(6) {
            val parsed = VideoLink.parse(uri.toString()).getOrNull()?.takeIf { it.platform == VideoPlatform.DOUYIN } ?: return null
            parsed.id?.let { id ->
                if (parsed.kind == "USER") return parsed.uri
                return if (uri.path.contains("/note/") || uri.path.contains("/share/slides/") || uri.host.equals("www.iesdouyin.com", true) && uri.path.startsWith("/share/video/")) uri
                else URI("https://www.iesdouyin.com/share/video/$id/")
            }
            val request = Request.Builder().url(uri.toString()).header("User-Agent", USER_AGENT).build()
            var location: String? = null
            for (attempt in 0 until 2) {
                try {
                    session.newCall(request).execute().use { response ->
                        if (!isRetryableHttpStatus(response.code)) {
                            if (response.code !in 300..399) return null
                            location = response.header("Location") ?: return null
                        }
                    }
                } catch (_: IOException) { /* Retry transient redirects. */ }
                if (location != null) break
                if (attempt == 0) delay(RETRY_DELAY_MS)
            }
            uri = uri.resolve(location ?: return null)
        }
        return null
    }

    private fun failure(reason: ParseFailure) = ParseResult.Failure(reason)
    private companion object {
        const val RETRY_DELAY_MS = 250L
        const val USER_AGENT = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
    }
}

internal class ExpiringLruCache<K, V>(
    private val maxEntries: Int,
    private val ttlNanos: Long,
    private val nowNanos: () -> Long = System::nanoTime
) {
    private data class Entry<V>(val createdAtNanos: Long, val value: V)

    private val entries = LinkedHashMap<K, Entry<V>>(maxEntries.coerceAtLeast(1), 0.75f, true)

    init {
        require(maxEntries > 0) { "缓存容量必须大于 0" }
        require(ttlNanos > 0) { "缓存有效期必须大于 0" }
    }

    @Synchronized
    operator fun get(key: K): V? {
        val entry = entries[key] ?: return null
        if (nowNanos() - entry.createdAtNanos >= ttlNanos) {
            entries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V) {
        entries[key] = Entry(nowNanos(), value)
        while (entries.size > maxEntries) {
            val iterator = entries.entries.iterator()
            iterator.next()
            iterator.remove()
        }
    }

    @Synchronized
    fun size(): Int = entries.size
}

internal class InMemoryDouyinCookieJar : CookieJar {
    private val sessionCookies = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(sessionCookies) {
            sessionCookies.removeAll { old -> cookies.any { it.name == old.name && it.domain == old.domain && it.path == old.path } }
            sessionCookies.addAll(cookies)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(sessionCookies) {
        sessionCookies.removeAll { it.expiresAt < System.currentTimeMillis() }
        sessionCookies.filter { it.matches(url) }
    }
}
