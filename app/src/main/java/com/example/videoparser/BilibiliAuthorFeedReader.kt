package com.example.videoparser

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.videoparser.auth.BilibiliCookies
import com.example.videoparser.auth.BilibiliFingerprint
import com.example.videoparser.auth.BilibiliFingerprintProvider
import com.example.videoparser.auth.BilibiliSessionStore
import com.example.videoparser.core.RustCore
import com.example.videoparser.model.AuthorPage
import com.example.videoparser.model.AuthorPost
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class BilibiliFeedResponse(val status: Int, val url: String, val path: String, val body: String)
internal data class BilibiliAuthorFeedRequestResult(val page: AuthorPage?, val error: String?)

private data class BilibiliFeedEndpoint(val path: String, val seriesQuery: Boolean)
private data class BilibiliFeedAttempt(
    val page: AuthorPage? = null,
    val error: String? = null,
    val retryable: Boolean = false
)

internal fun decodeBilibiliFeedMessage(message: String, mid: String): BilibiliFeedResponse? = runCatching {
    if (message.length > 12 * 1024 * 1024 || !mid.matches(Regex("[0-9]{1,20}"))) return null
    val root = JsonParser.parseString(message).asJsonObject
    val url = root.get("url")?.asString ?: return null
    val parsedUrl = url.toHttpUrlOrNull() ?: return null
    if (parsedUrl.scheme != "https" || parsedUrl.port != 443 || parsedUrl.host != "api.bilibili.com" ||
        parsedUrl.encodedPath !in BILIBILI_FEED_PATHS ||
        parsedUrl.queryParameterValues("mid") != listOf(mid) ||
        parsedUrl.queryParameterValues("pn").size != 1 || parsedUrl.queryParameterValues("ps").size != 1 ||
        parsedUrl.queryParameterValues("w_rid").size > 1
    ) return null
    if (parsedUrl.encodedPath == BILIBILI_FALLBACK_PATH &&
        (parsedUrl.queryParameterValues("keywords").size != 1 ||
            parsedUrl.queryParameterValues("orderby").size != 1)
    ) return null
    val status = root.get("status")?.asInt ?: return null
    val body = root.get("body")?.asString ?: return null
    if ((status !in 100..599 && status != 0) || body.length > 5 * 1024 * 1024) return null
    BilibiliFeedResponse(status, url, parsedUrl.encodedPath, body)
}.getOrNull()

internal fun decodeBilibiliAuthorPage(json: String, expectedMid: String): AuthorPage? = runCatching {
    val root = JsonParser.parseString(json).asJsonObject
    val code = root.intValue("code") ?: return null
    if (code != 0) {
        val error = when (code) {
            -101 -> "哔哩哔哩主页需要登录，请完成账号登录后重试。"
            -352, -401, -412, -799 -> "哔哩哔哩暂时限制了主页读取，请稍后重试或在官方页面完成验证（状态 $code）。"
            else -> "哔哩哔哩暂未返回公开视频列表（状态 $code）。"
        }
        return AuthorPage(emptyList(), false, "0", error)
    }
    val data = root.getAsJsonObject("data") ?: return null
    val listing = data.getAsJsonObject("list")
    val videoList = listing?.getAsJsonArray("vlist")
        ?: data.getAsJsonArray("archives")
        ?: listing?.getAsJsonArray("archives")
        ?: return null
    val page = data.getAsJsonObject("page")
    val pageNumber = (page?.intValue("pn") ?: page?.intValue("num"))?.takeIf { it > 0 } ?: 1
    val pageSize = (page?.intValue("ps") ?: page?.intValue("size"))?.takeIf { it > 0 }
        ?: videoList.size().coerceAtLeast(1)
    val total = (page?.intValue("count") ?: page?.intValue("total"))?.coerceAtLeast(0) ?: 0
    val explicitMore = data.booleanLike("has_more") ?: listing?.booleanLike("has_more")
    val hasMore = explicitMore ?: (total > pageNumber * pageSize)
    val posts = videoList.mapNotNull { element ->
        val item = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
        val ownerMid = item.stringValue("mid") ?: item.getAsJsonObject("owner")?.stringValue("mid")
        if (ownerMid != null && ownerMid != expectedMid) return@mapNotNull null
        val bvid = item.stringValue("bvid")?.takeIf { it.matches(Regex("BV[0-9A-Za-z]{10,}")) }
            ?: return@mapNotNull null
        val title = item.stringValue("title")?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        val author = (item.stringValue("author") ?: item.getAsJsonObject("owner")?.stringValue("name"))
            ?.trim().orEmpty()
        val cover = item.stringValue("pic")?.let(::safeBilibiliCover)
        AuthorPost(
            id = bvid,
            title = title,
            author = author,
            coverUrl = cover,
            kind = "视频",
            imageCount = 0,
            url = "https://www.bilibili.com/video/$bvid/"
        )
    }.distinctBy(AuthorPost::id)
    if (hasMore && posts.isEmpty()) {
        AuthorPage(emptyList(), false, pageNumber.toString(), "哔哩哔哩返回空页面但仍报告有下一页，已停止读取。")
    } else {
        AuthorPage(posts, hasMore, pageNumber.toString(), null)
    }
}.getOrNull()

private fun JsonObject.stringValue(key: String): String? =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asString }.getOrNull()

private fun JsonObject.intValue(key: String): Int? =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull()

private fun JsonObject.booleanLike(key: String): Boolean? = runCatching {
    get(key)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.let { value ->
        when {
            value.isBoolean -> value.asBoolean
            value.isNumber -> value.asInt != 0
            value.isString -> value.asString == "1" || value.asString.equals("true", ignoreCase = true)
            else -> null
        }
    }
}.getOrNull()

internal fun safeBilibiliCover(raw: String): String? {
    val value = when {
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("http://") -> "https://${raw.removePrefix("http://")}"
        else -> raw
    }
    val url = value.toHttpUrlOrNull() ?: return null
    return value.takeIf {
        url.scheme == "https" && url.port == 443 &&
            (url.host == "hdslb.com" || url.host.endsWith(".hdslb.com") ||
                url.host == "biliimg.com" || url.host.endsWith(".biliimg.com"))
    }
}

internal suspend fun requestBilibiliAuthorFeedPage(
    client: OkHttpClient,
    mid: String,
    pageNumber: Int,
    userAgent: String,
    fingerprint: BilibiliFingerprint?,
    rawCookie: String?
): BilibiliAuthorFeedRequestResult = withContext(Dispatchers.IO) {
    if (!mid.matches(Regex("[0-9]{1,20}")) || pageNumber !in 1..10_000) {
        return@withContext BilibiliAuthorFeedRequestResult(null, "哔哩哔哩主页编号或页码无效。")
    }
    val safeUserAgent = userAgent.takeIf { it.isNotBlank() && it.length <= 512 && it.none(Char::isISOControl) }
        ?: return@withContext BilibiliAuthorFeedRequestResult(null, "无法读取系统 WebView 的 User-Agent。")
    val cookies = buildList {
        fingerprint?.let {
            add("buvid3=${it.buvid3}")
            it.buvid4?.let { buvid4 -> add("buvid4=$buvid4") }
        }
        BilibiliCookies.sanitize(rawCookie.orEmpty())?.let { add(it) }
    }.joinToString("; ")
    val safeClient = client.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .authenticator(Authenticator.NONE)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    val endpoints = listOf(
        BilibiliFeedEndpoint(BILIBILI_FALLBACK_PATH, seriesQuery = true),
        BilibiliFeedEndpoint("/x/space/arc/search", seriesQuery = false)
    )
    var lastError = "哔哩哔哩官方列表接口未返回有效数据。"

    for (endpoint in endpoints) {
        val urlBuilder = "https://api.bilibili.com${endpoint.path}".toHttpUrlOrNull()?.newBuilder()
            ?: continue
        urlBuilder.addQueryParameter("mid", mid)
            .addQueryParameter("pn", pageNumber.toString())
            .addQueryParameter("ps", "30")
        if (endpoint.seriesQuery) {
            urlBuilder.addQueryParameter("keywords", "")
                .addQueryParameter("orderby", "pubdate")
        }
        val requestBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://space.bilibili.com/$mid/video")
            .header("User-Agent", safeUserAgent)
            .get()
        if (cookies.isNotEmpty()) requestBuilder.header("Cookie", cookies)
        val request = requestBuilder.build()

        for (attempt in 0..1) {
            val result = try {
                safeClient.newCall(request).execute().use { response ->
                    val bodySource = response.body?.source()
                    bodySource?.let { source ->
                        source.request(MAX_BILIBILI_FEED_BODY_BYTES + 1)
                    }
                    val bodyTooLarge = bodySource?.buffer?.size?.let { it > MAX_BILIBILI_FEED_BODY_BYTES } == true
                    val body = if (bodyTooLarge) "" else bodySource?.readUtf8().orEmpty()
                    when {
                        bodyTooLarge -> BilibiliFeedAttempt(
                            error = "哔哩哔哩官方列表响应超过大小限制。"
                        )
                        !response.isSuccessful -> BilibiliFeedAttempt(
                            error = "哔哩哔哩官方列表接口返回 HTTP ${response.code}（${endpoint.path}）。",
                            retryable = response.code in RETRYABLE_BILIBILI_HTTP_CODES
                        )
                        else -> {
                            val page = decodeBilibiliAuthorPage(body, mid)
                            when {
                                page == null -> BilibiliFeedAttempt(
                                    error = "哔哩哔哩官方列表响应格式无效（${endpoint.path}）。"
                                )
                                page.error != null -> BilibiliFeedAttempt(error = page.error)
                                else -> BilibiliFeedAttempt(page = page)
                            }
                        }
                    }
                }
            } catch (failure: java.io.IOException) {
                BilibiliFeedAttempt(
                    error = "哔哩哔哩官方列表请求失败：${failure.message ?: "网络错误"}。",
                    retryable = true
                )
            }
            result.page?.let { return@withContext BilibiliAuthorFeedRequestResult(it, null) }
            lastError = result.error ?: lastError
            if (!result.retryable || attempt == 1) break
            delay(BILIBILI_FEED_RETRY_DELAY_MS)
        }
    }
    BilibiliAuthorFeedRequestResult(null, lastError)
}

private const val BILIBILI_FALLBACK_PATH = "/x/series/recArchivesByKeywords"
private const val MAX_BILIBILI_FEED_BODY_BYTES = 5L * 1024 * 1024
private const val BILIBILI_FEED_RETRY_DELAY_MS = 250L
private val RETRYABLE_BILIBILI_HTTP_CODES = setOf(408, 425, 429, 500, 502, 503, 504)
private val BILIBILI_FEED_PATHS = setOf(
    "/x/space/wbi/arc/search",
    "/x/space/arc/search",
    BILIBILI_FALLBACK_PATH
)
@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
@Composable
internal fun BilibiliAuthorFeedReader(
    mid: String,
    count: Int,
    client: OkHttpClient,
    modifier: Modifier = Modifier,
    onPage: (AuthorPage) -> Unit,
    onStatus: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageCallback by rememberUpdatedState(onPage)
    val statusCallback by rememberUpdatedState(onStatus)
    val currentCount by rememberUpdatedState(count)
    val supported = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    }
    var receivedPageCount by remember(mid) { mutableIntStateOf(0) }
    var hasReceivedPage by remember(mid) { mutableStateOf(false) }
    var nextPage by remember(mid) { mutableStateOf<String?>(null) }
    var pendingPage by remember(mid) { mutableStateOf<Int?>(1) }
    var lastRequestedPage by remember(mid) { mutableStateOf<Int?>(null) }
    var autoRead by remember(mid) { mutableStateOf(supported) }
    var observerReady by remember(mid) { mutableStateOf(false) }
    var feedHttpFailure by remember(mid) { mutableStateOf<String?>(null) }
    var fingerprintInstalled by remember(mid) { mutableStateOf(false) }
    var deviceFingerprint by remember(mid) { mutableStateOf<BilibiliFingerprint?>(null) }
    var directRequestError by remember(mid) { mutableStateOf<String?>(null) }
    val fallbackPages = remember(mid) { mutableSetOf<Int>() }
    val acceptedPages = remember(mid) { mutableSetOf<Int>() }
    val active = remember(mid) { AtomicBoolean(true) }
    val cookieManager = remember { CookieManager.getInstance() }

    fun acceptPage(page: AuthorPage, expectedPage: Int): Boolean {
        val actualPage = page.cursor.toIntOrNull() ?: 1
        if (actualPage != expectedPage) {
            pendingPage = null
            autoRead = false
            statusCallback("哔哩哔哩返回了第 $actualPage 页数据，预期第 $expectedPage 页，已停止读取。")
            return false
        }
        if (!acceptedPages.add(actualPage)) return true

        pendingPage = null
        receivedPageCount++
        hasReceivedPage = true
        nextPage = page.cursor.takeIf { page.hasMore }
        lastRequestedPage = null
        autoRead = page.hasMore
        pageCallback(page)
        statusCallback(if (page.hasMore) {
            "正在自动读取哔哩哔哩视频…已导入 ${currentCount + page.posts.size} 条"
        } else {
            "哔哩哔哩主页读取完成 · 已导入 ${currentCount + page.posts.size} 条视频"
        })
        return true
    }

    val webView = remember(mid) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = true
            settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            isFocusable = false
            isFocusableInTouchMode = false
            cookieManager.setAcceptCookie(true)
            webViewClient = object : WebViewClient() {
                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    errorResponse: android.webkit.WebResourceResponse
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    val url = request.url
                    if (url.host == "api.bilibili.com" && url.encodedPath in BILIBILI_FEED_PATHS &&
                        url.getQueryParameter("mid") == mid
                    ) {
                        feedHttpFailure = "哔哩哔哩作品列表接口返回 HTTP ${errorResponse.statusCode}（${url.encodedPath}）。"
                        statusCallback(feedHttpFailure.orEmpty())
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty().lowercase()
                    return request.url.scheme != "https" ||
                        !(host == "bilibili.com" || host.endsWith(".bilibili.com"))
                }
            }
            if (supported) {
                val feedView = this
                val origins = setOf("https://space.bilibili.com")
                WebViewCompat.addWebMessageListener(feedView, "vpBiliFeed", origins) { _, payload, origin, mainFrame, _ ->
                    if (active.get() && mainFrame && origin.scheme == "https" &&
                        origin.host == "space.bilibili.com" && origin.port in setOf(-1, 443)
                    ) {
                        val data = runCatching { payload.data }.getOrNull()
                        if (data == BILIBILI_OBSERVER_READY) {
                            observerReady = true
                            if (feedHttpFailure == null) statusCallback("已连接哔哩哔哩官方主页，正在等待作品列表响应…")
                            return@addWebMessageListener
                        }
                        if (data != null && data.length <= 12 * 1024 * 1024) scope.launch {
                            val decoded = withContext(Dispatchers.Default) {
                                val response = decodeBilibiliFeedMessage(data, mid) ?: return@withContext null
                                val page = if (response.status in 200..299) {
                                    decodeBilibiliAuthorPage(response.body, mid)
                                } else null
                                response to page
                            } ?: return@launch
                            if (!active.get()) return@launch

                            val response = decoded.first
                            val page = decoded.second
                            val error = bilibiliFeedResponseFailure(response.status, response.body, page)
                            if (page == null || page.error != null) {
                                val expected = pendingPage ?: 1
                                if (fallbackPages.add(expected)) {
                                    statusCallback("正在通过哔哩哔哩官方页面会话重试第 $expected 页…")
                                    feedView.evaluateJavascript("window.__vpBiliFallbackPage($expected)", null)
                                } else {
                                    pendingPage = null
                                    autoRead = false
                                    statusCallback(error)
                                }
                                return@launch
                            }

                            val expectedPage = pendingPage
                            if (!acceptPage(page, expectedPage ?: page.cursor.toIntOrNull() ?: 1)) return@launch
                        }
                    }
                }
                val script = context.assets.open("bilibili-author-feed.js").bufferedReader().use { it.readText() }
                    .replace("__VP_AUTHOR_MID__", RustCore.json(mid))
                WebViewCompat.addDocumentStartJavaScript(this, script, origins)
            }
        }
    }

    DisposableEffect(webView, active) {
        onDispose {
            active.set(false)
            webView.stopLoading()
            webView.clearCache(true)
            webView.clearHistory()
            webView.destroy()
        }
    }

    LaunchedEffect(webView, mid) {
        statusCallback("正在读取哔哩哔哩官方主页…")
        val userAgent = WebSettings.getDefaultUserAgent(context)
        val fingerprint = withContext(Dispatchers.IO) {
            BilibiliFingerprintProvider.fetch(client, userAgent)
        }
        deviceFingerprint = fingerprint
        fingerprintInstalled = fingerprint != null && restoreBilibiliFingerprintCookies(cookieManager, fingerprint)
        if (!fingerprintInstalled) {
            statusCallback("哔哩哔哩设备标识初始化失败，正在继续尝试主页读取。")
        }
        val savedCookie = withContext(Dispatchers.IO) {
            BilibiliSessionStore(context.applicationContext).cookieHeader()
        }
        val restored = restoreBilibiliWebViewCookies(cookieManager, savedCookie)
        if (savedCookie != null && !restored) {
            statusCallback("已保存的哔哩哔哩会话同步失败，正在尝试读取公开视频…")
        }
        cookieManager.flush()
        if (active.get()) webView.loadUrl("https://space.bilibili.com/$mid/video")
        delay(INITIAL_FEED_WAIT_MS)
        if (!active.get() || hasReceivedPage) return@LaunchedEffect
        statusCallback("官方主页暂未返回作品，正在通过哔哩哔哩官方接口读取…")
        val directResult = requestBilibiliAuthorFeedPage(
            client = client,
            mid = mid,
            pageNumber = 1,
            userAgent = userAgent,
            fingerprint = fingerprint,
            rawCookie = savedCookie
        )
        if (!active.get()) return@LaunchedEffect
        directRequestError = directResult.error
        directResult.page?.let { page ->
            if (1 !in acceptedPages) acceptPage(page, expectedPage = 1)
        }
        if (hasReceivedPage) return@LaunchedEffect
        if (!supported) {
            autoRead = false
            val diagnosis = directRequestError
                ?: "系统 WebView 版本过旧，无法继续读取哔哩哔哩主页。请更新 Android System WebView。"
            statusCallback("$diagnosis 已保留 $currentCount 条内容。")
            return@LaunchedEffect
        }
        if (active.get() && !hasReceivedPage && pendingPage == 1 && fallbackPages.add(1)) {
            statusCallback("官方主页尚未返回作品，正在自动尝试官方备用列表…")
            webView.evaluateJavascript("window.__vpBiliFallbackPage(1)", null)
        }
        delay(FALLBACK_WAIT_MS)
        if (active.get() && !hasReceivedPage && autoRead) {
            autoRead = false
            val diagnosis = when {
                feedHttpFailure != null -> feedHttpFailure.orEmpty()
                directRequestError != null -> "哔哩哔哩官方接口直连失败：${directRequestError}；" +
                    if (!observerReady) "官方页面读取脚本也未就绪。" else "官方页面没有返回可用作品列表。"
                !observerReady -> "官方页面读取脚本未就绪，可能是系统 WebView 版本或页面兼容问题。"
                !fingerprintInstalled -> "主页未返回列表，且设备标识初始化失败；请检查网络或稍后重试。"
                else -> "主页已连接但没有返回列表数据，请检查登录状态或稍后重试。"
            }
            statusCallback("$diagnosis 已保留 $currentCount 条内容。")
        }
    }

    LaunchedEffect(webView, autoRead, nextPage) {
        val currentPage = nextPage?.toIntOrNull() ?: return@LaunchedEffect
        if (!autoRead || lastRequestedPage == currentPage) return@LaunchedEffect
        delay(NEXT_PAGE_DELAY_MS)
        if (!active.get() || pendingPage != null || !autoRead) return@LaunchedEffect

        val targetPage = currentPage + 1
        pendingPage = targetPage
        lastRequestedPage = currentPage
        val responseCountBeforeRequest = receivedPageCount

        val savedCookie = withContext(Dispatchers.IO) {
            BilibiliSessionStore(context.applicationContext).cookieHeader()
        }
        val directResult = requestBilibiliAuthorFeedPage(
            client = client,
            mid = mid,
            pageNumber = targetPage,
            userAgent = WebSettings.getDefaultUserAgent(context),
            fingerprint = deviceFingerprint,
            rawCookie = savedCookie
        )
        if (!active.get()) return@LaunchedEffect
        directRequestError = directResult.error
        if (targetPage in acceptedPages) return@LaunchedEffect
        directResult.page?.let { page ->
            if (acceptPage(page, expectedPage = targetPage) || !autoRead) return@LaunchedEffect
        }
        if (!supported) {
            pendingPage = null
            autoRead = false
            statusCallback("${directResult.error ?: "哔哩哔哩官方接口未返回第 $targetPage 页。"} 已保留 $currentCount 条作品。")
            return@LaunchedEffect
        }

        webView.evaluateJavascript("window.__vpBiliNextPage($currentPage)", null)
        delay(NEXT_PAGE_WAIT_MS)
        if (!active.get() || !autoRead || receivedPageCount != responseCountBeforeRequest || pendingPage != targetPage) {
            return@LaunchedEffect
        }
        if (fallbackPages.add(targetPage)) {
            statusCallback("正在自动通过官方列表读取第 $targetPage 页…")
            webView.evaluateJavascript("window.__vpBiliFallbackPage($targetPage)", null)
            delay(FALLBACK_WAIT_MS)
            if (active.get() && autoRead && receivedPageCount == responseCountBeforeRequest && pendingPage == targetPage) {
                pendingPage = null
                autoRead = false
                statusCallback("哔哩哔哩第 $targetPage 页暂未返回，已保留 $currentCount 条作品。")
            }
        } else {
            pendingPage = null
            autoRead = false
            statusCallback("暂未收到哔哩哔哩第 $targetPage 页，已保留 $currentCount 条作品。")
        }
    }

    AndroidView(factory = { webView }, modifier = modifier, update = {})
}

internal suspend fun restoreBilibiliWebViewCookies(cookieManager: CookieManager, rawCookie: String?): Boolean {
    if (rawCookie.isNullOrBlank()) return true
    val cookieHeaders = BilibiliCookies.webViewSetCookieHeaders(rawCookie)
    if (cookieHeaders.isEmpty()) return false
    return restoreBilibiliCookies(cookieManager, cookieHeaders)
}

internal suspend fun restoreBilibiliFingerprintCookies(
    cookieManager: CookieManager,
    fingerprint: BilibiliFingerprint
): Boolean = restoreBilibiliCookies(cookieManager, fingerprint.webViewSetCookieHeaders())

private suspend fun restoreBilibiliCookies(cookieManager: CookieManager, cookieHeaders: List<String>): Boolean {
    for (cookie in cookieHeaders) {
        val accepted = suspendCancellableCoroutine { continuation ->
            cookieManager.setCookie(BILIBILI_SPACE_ORIGIN, cookie) { result ->
                if (continuation.isActive) continuation.resume(result)
            }
        }
        if (!accepted) return false
    }
    return true
}

private fun bilibiliFeedResponseFailure(status: Int, body: String, page: AuthorPage?): String = when {
    page?.error != null -> page.error
    status == 412 || status == 403 -> "哔哩哔哩暂时限制了官方主页请求（HTTP $status），请稍后重试或完成官方验证。"
    status !in 200..299 -> "哔哩哔哩官方主页请求失败（HTTP $status），请检查网络后重试。"
    body.isBlank() -> "哔哩哔哩官方主页返回了空响应，请稍后重试。"
    else -> "哔哩哔哩官方主页数据格式暂不兼容，请重试并反馈。"
}

private const val BILIBILI_SPACE_ORIGIN = "https://space.bilibili.com/"
private const val BILIBILI_OBSERVER_READY = "__vp_bilibili_observer_ready__"
private const val INITIAL_FEED_WAIT_MS = 12_000L
private const val NEXT_PAGE_DELAY_MS = 2_000L
private const val NEXT_PAGE_WAIT_MS = 20_000L
private const val FALLBACK_WAIT_MS = 20_000L

