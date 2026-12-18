package com.example.videoparser

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.example.videoparser.core.RustCore
import com.example.videoparser.model.AuthorPage
import com.example.videoparser.parser.douyin.decodeAuthorFeedMessage
import com.example.videoparser.parser.douyin.decodeAuthorPage
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Reads only the selected author's official feed in an invisible, attached WebView. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun AuthorFeedReader(
    secUid: String,
    count: Int,
    sessionRevision: Int,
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
    var lastReceived by remember(secUid) { mutableLongStateOf(System.nanoTime()) }
    var autoScroll by remember(secUid) { mutableStateOf(supported) }
    val active = remember(secUid) { AtomicBoolean(true) }
    val webView = remember(secUid) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            isFocusable = false
            isFocusableInTouchMode = false
            val chrome = Regex("Chrome/[0-9.]+").find(settings.userAgentString)?.value ?: "Chrome/131.0.0.0"
            settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
            CookieManager.getInstance().setAcceptCookie(true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty().lowercase()
                    return request.url.scheme != "https" ||
                        !(host == "douyin.com" || host.endsWith(".douyin.com") || host == "iesdouyin.com" || host.endsWith(".iesdouyin.com"))
                }
            }
            if (supported) {
                val origins = setOf("https://www.douyin.com")
                WebViewCompat.addWebMessageListener(this, "vpAuthorFeed", origins) { _, payload, origin, mainFrame, _ ->
                    if (active.get() && mainFrame && origin.scheme == "https" && origin.host == "www.douyin.com" && origin.port in setOf(-1, 443)) {
                        val data = runCatching { payload.data }.getOrNull()
                        if (data != null && data.length <= 12 * 1024 * 1024) scope.launch {
                            val result = withContext(Dispatchers.Default) {
                                decodeAuthorFeedMessage(data, secUid)?.let { response ->
                                    val page = if (response.status in 200..299) {
                                        runCatching { decodeAuthorPage(response.body, secUid) }.getOrNull()
                                    } else null
                                    page to authorFeedFailure(response.status, response.body)
                                }
                            } ?: return@launch
                            if (!active.get()) return@launch
                            val page = result.first
                            if (page != null && page.error == null) {
                                lastReceived = System.nanoTime()
                                autoScroll = page.hasMore
                                pageCallback(page)
                            } else {
                                autoScroll = false
                                statusCallback(result.second)
                            }
                        }
                    }
                }
                val script = context.assets.open("douyin-author-feed.js").bufferedReader().use { it.readText() }
                    .replace("__VP_AUTHOR_SEC_UID__", RustCore.json(secUid))
                WebViewCompat.addDocumentStartJavaScript(this, script, origins)
                loadUrl("https://www.douyin.com/user/$secUid")
            } else {
                loadUrl("https://www.douyin.com/user/$secUid")
            }
        }
    }

    androidx.compose.runtime.DisposableEffect(webView, active) {
        onDispose {
            active.set(false)
            webView.stopLoading()
            webView.clearCache(true)
            webView.destroy()
        }
    }
    LaunchedEffect(webView, autoScroll) {
        while (autoScroll) {
            delay(1800)
            if (System.nanoTime() - lastReceived > 30_000_000_000L) {
                autoScroll = false
                statusCallback("暂未收到新页面，已保留 ${currentCount} 条作品。请返回解析页选择抖音登录，完成后重新解析主页链接。")
            } else {
                webView.evaluateJavascript("""(function(){
                    window.scrollTo(0,document.documentElement.scrollHeight);
                    var list=document.querySelector('[data-e2e="user-post-list"]');
                    for(var node=list;node;node=node.parentElement){if(node.scrollHeight>node.clientHeight)node.scrollTop=node.scrollHeight;}
                })()""", null)
            }
        }
    }
    LaunchedEffect(webView, sessionRevision) {
        if (sessionRevision > 0) {
            statusCallback("账号会话已更新，正在自动重试作者主页…")
            lastReceived = System.nanoTime()
            autoScroll = supported
            webView.loadUrl("https://www.douyin.com/user/$secUid")
        }
    }
    LaunchedEffect(webView, supported) {
        if (!supported) statusCallback("系统 WebView 版本过旧，请更新 Android System WebView。")
    }

    AndroidView(factory = { webView }, modifier = modifier, update = {})
}

/** Only show status/schema diagnostics; never surface cookies, signed URLs or response contents. */
internal fun authorFeedFailure(status: Int, text: String): String {
    if (status !in 200..299) return "作品列表请求被拒绝（HTTP $status）。请完成官方登录或验证后继续读取。"
    if (text.isBlank()) return "平台返回了空响应。请完成官方登录或验证后继续读取。"
    val root = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
        ?: return "平台未返回作品数据。请在官方页面完成验证后继续读取。"
    val code = runCatching { root.get("status_code")?.asInt }.getOrNull()
    if (code != null && code != 0) return "平台暂未开放作品列表（状态 $code）。请登录或完成验证后继续读取。"
    if (!root.has("has_more")) return "平台未返回翻页信息。请在官方页面登录后继续读取，当前列表会保留。"
    return "作品列表数据格式暂不兼容，已保留导入内容。请重试并反馈此提示。"
}
