package com.example.videoparser

import android.content.Intent
import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.animateDpAsState
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.example.videoparser.download.DownloadHistoryStore
import com.example.videoparser.download.progressPercentIfChanged
import com.example.videoparser.download.DownloadRecord
import com.example.videoparser.download.MediaDownloadRepository
import com.example.videoparser.auth.BilibiliCookies
import com.example.videoparser.auth.BilibiliSessionStore
import com.example.videoparser.auth.PixivSessionStore
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.MediaVariant
import com.example.videoparser.model.ParseFailure
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.VideoInfo
import com.example.videoparser.model.VideoPlatform
import com.example.videoparser.parser.bilibili.BilibiliParser
import com.example.videoparser.parser.douyin.DouyinParser
import com.example.videoparser.parser.x.XParser
import com.example.videoparser.parser.pixiv.PixivParser
import com.example.videoparser.parser.pixiv.PixivLoginAction
import com.example.videoparser.parser.pixiv.pixivCookieForExplicitSubmission
import com.example.videoparser.parser.pixiv.pixivCookieFromOfficialOrigins
import com.example.videoparser.parser.pixiv.pixivNovelPreview
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ListPopup
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

internal data class AppPalette(
    val accent: Color,
    val canvas: Color,
    val cardSurface: Color,
    val mainText: Color,
    val bodyText: Color,
    val mutedText: Color,
    val border: Color,
    val accentSurface: Color,
    val subtleSurface: Color,
    val badgeSurface: Color,
    val busySurface: Color,
    val busyText: Color
)

private val LightAppPalette = AppPalette(
    accent = Color(0xFF315EFB),
    canvas = Color(0xFFF4F6F8),
    cardSurface = Color.White,
    mainText = Color(0xFF172033),
    bodyText = Color(0xFF354052),
    mutedText = Color(0xFF707887),
    border = Color(0xFFE6EAF2),
    accentSurface = Color(0xFFEAF0FF),
    subtleSurface = Color(0xFFF8F9FC),
    badgeSurface = Color(0xFFF0F2F7),
    busySurface = Color(0xFFFFF2D9),
    busyText = Color(0xFF946000)
)

private val DarkAppPalette = AppPalette(
    accent = Color(0xFFA8BAFF),
    canvas = Color(0xFF111318),
    cardSurface = Color(0xFF1B2028),
    mainText = Color(0xFFF1F3F8),
    bodyText = Color(0xFFD1D6E0),
    mutedText = Color(0xFFA0A8B5),
    border = Color(0xFF343B47),
    accentSurface = Color(0xFF29334B),
    subtleSurface = Color(0xFF222730),
    badgeSurface = Color(0xFF292F39),
    busySurface = Color(0xFF3A321F),
    busyText = Color(0xFFFFD786)
)

internal val LocalAppPalette = staticCompositionLocalOf { LightAppPalette }

private enum class LoginPlatformTab { BILIBILI, PIXIV }

private object UiCopy {
    const val LOGIN_CHECKING = "正在检查登录状态…"
    const val SESSION_SAVED = "登录会话已加密保存"
    const val NOT_LOGGED_IN = "未登录"
    const val LOGIN_EXPIRED = "登录已失效，请重新登录"
    const val SESSION_HELP = "密码由平台官方页面处理；登录会话在本机加密保存。"
    const val SESSION_SAVED_HELP = "登录会话已加密保存，请重新解析内容。"
    const val SESSION_REMOVED = "登录会话已从本机删除。"
    const val LOGIN_REQUIRED = "当前内容需要登录或年龄确认，请在平台官方页面完成验证后重试。"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySystemBarColors()
        val shared = intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)
        setContent { VideoParserScreen(shared.orEmpty()) }
    }

    @Suppress("DEPRECATION")
    private fun applySystemBarColors() {
        val canvas = getColor(R.color.app_canvas)
        val darkMode = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        window.statusBarColor = canvas
        window.navigationBarColor = canvas

        var systemUiVisibility = window.decorView.systemUiVisibility
        systemUiVisibility = if (darkMode) {
            systemUiVisibility and android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        } else {
            systemUiVisibility or android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            systemUiVisibility = if (darkMode) {
                systemUiVisibility and android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            } else {
                systemUiVisibility or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
        }
        window.decorView.systemUiVisibility = systemUiVisibility

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }
}

@Composable
private fun VideoParserScreen(initial: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val darkMode = isSystemInDarkTheme()
    val palette = if (darkMode) DarkAppPalette else LightAppPalette
    val miuixColors = remember(darkMode) {
        if (darkMode) darkColorScheme() else lightColorScheme()
    }
    val historyStore = remember(context) { DownloadHistoryStore(context.applicationContext) }
    val history = remember(context) { mutableStateListOf<DownloadRecord>().apply { addAll(historyStore.list()) } }
    val bilibiliSession = remember(context) { BilibiliSessionStore(context.applicationContext) }
    val pixivSessionStore = remember(context) { PixivSessionStore(context.applicationContext) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val client = remember { OkHttpClient() }
    val coverClient = remember(client) {
        client.newBuilder().callTimeout(12, java.util.concurrent.TimeUnit.SECONDS).build()
    }
    val downloadRepository = remember(context, client) {
        MediaDownloadRepository(context.applicationContext, client)
    }
    val douyinParser = remember(client) { DouyinParser(client) }
    val xParser = remember(client) { XParser(client) }
    val pixivParser = remember(client) { PixivParser(client) }
    val scope = rememberCoroutineScope()
    val screenScrollState = rememberScrollState()

    var link by remember { mutableStateOf(initial) }
    var status by remember { mutableStateOf("等待输入分享链接") }
    var video by remember { mutableStateOf<VideoInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableStateOf<Int?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var loginOpen by remember { mutableStateOf(false) }
    var loginVerifying by remember { mutableStateOf(false) }
    var biliLoggedIn by remember { mutableStateOf(false) }
    var accountStatus by remember { mutableStateOf(UiCopy.LOGIN_CHECKING) }
    var loginMessage by remember { mutableStateOf(UiCopy.SESSION_HELP) }
    var loginPlatformTab by remember { mutableStateOf(LoginPlatformTab.BILIBILI) }
    var pixivLoginOpen by remember { mutableStateOf(false) }
    var pixivSessionCookie by remember { mutableStateOf<String?>(null) }
    var pixivSessionChecking by remember { mutableStateOf(true) }
    var pixivLoginMessage by remember { mutableStateOf(UiCopy.SESSION_HELP) }
    var pixivNovelDocument by remember { mutableStateOf<String?>(null) }
    var pixivNovelTitle by remember { mutableStateOf<String?>(null) }
    val pixivDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val text = pixivNovelDocument
        val title = pixivNovelTitle
        pixivNovelDocument = null
        pixivNovelTitle = null
        if (uri == null || text == null || title == null) {
            status = "已取消保存小说文档"
        } else {
            scope.launch {
                downloading = true
                status = "正在保存小说 TXT…"
                val result = downloadRepository.saveTextDocument(uri, text)
                downloading = false
                result.fold(
                    onSuccess = { savedUri ->
                        historyStore.add(title, savedUri)
                        history.clear()
                        history.addAll(historyStore.list())
                        status = "已保存小说 TXT"
                    },
                    onFailure = { error -> status = "保存失败：${error.message ?: "未知错误"}" }
                )
            }
        }
    }

    LaunchedEffect(bilibiliSession, client) {
        val savedCookie = withContext(Dispatchers.IO) { bilibiliSession.cookieHeader() }
        if (savedCookie == null) {
            withContext(Dispatchers.IO) { bilibiliSession.clear() }
            biliLoggedIn = false
            accountStatus = UiCopy.NOT_LOGGED_IN
        } else {
            val valid = withContext(Dispatchers.IO) { BilibiliSessionStore.isValid(savedCookie, client) }
            if (valid) {
                biliLoggedIn = true
                accountStatus = UiCopy.SESSION_SAVED
            } else {
                withContext(Dispatchers.IO) { bilibiliSession.clear() }
                biliLoggedIn = false
                accountStatus = UiCopy.LOGIN_EXPIRED
            }
        }
    }

    LaunchedEffect(pixivSessionStore) {
        val savedCookie = withContext(Dispatchers.IO) { pixivSessionStore.cookieHeader() }
        pixivSessionCookie = savedCookie
        pixivSessionChecking = false
        pixivLoginMessage = UiCopy.SESSION_HELP
    }

    CompositionLocalProvider(LocalAppPalette provides palette) {
        MiuixTheme(colors = miuixColors) {
        Scaffold(
            containerColor = palette.canvas,
            content = { scaffoldPadding ->
                Box(
                    Modifier.fillMaxSize().padding(scaffoldPadding).background(palette.canvas),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        Modifier.fillMaxWidth().widthIn(max = 620.dp).verticalScroll(screenScrollState)
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                AppHeader()

                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("账号登录", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                        LoginPlatformSlider(
                            selected = loginPlatformTab,
                            onSelected = { loginPlatformTab = it }
                        )
                        when (loginPlatformTab) {
                            LoginPlatformTab.BILIBILI -> {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("哔哩哔哩账号", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                        Text(accountStatus, fontSize = 12.sp, color = if (biliLoggedIn) palette.accent else palette.mutedText)
                                    }
                                    StatusBadge(
                                        text = when {
                                            loginVerifying || accountStatus == UiCopy.LOGIN_CHECKING -> "检查中"
                                            biliLoggedIn -> "已保存"
                                            else -> UiCopy.NOT_LOGGED_IN
                                        },
                                        busy = loginVerifying || accountStatus == UiCopy.LOGIN_CHECKING
                                    )
                                }
                                Text(
                                    loginMessage,
                                    Modifier.fillMaxWidth(), fontSize = 12.sp, color = palette.mutedText, lineHeight = 18.sp
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            loginMessage = "请在哔哩哔哩官方页面完成账号密码登录。"
                                            loginOpen = true
                                        },
                                        enabled = !loginVerifying,
                                        modifier = Modifier.weight(1f)
                                    ) { Text(if (biliLoggedIn) "重新登录" else "账号密码登录", fontSize = 13.sp) }
                                    if (biliLoggedIn) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) { bilibiliSession.clear() }
                                                    biliLoggedIn = false
                                                    accountStatus = UiCopy.NOT_LOGGED_IN
                                                    loginMessage = UiCopy.SESSION_REMOVED
                                                }
                                            },
                                            enabled = !loginVerifying,
                                            modifier = Modifier.weight(1f)
                                        ) { Text("退出登录", fontSize = 13.sp) }
                                    }
                                }
                            }

                            LoginPlatformTab.PIXIV -> {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Pixiv 账号", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                        Text(
                                            when {
                                                pixivSessionChecking -> UiCopy.LOGIN_CHECKING
                                                pixivSessionCookie != null -> UiCopy.SESSION_SAVED
                                                else -> UiCopy.NOT_LOGGED_IN
                                            },
                                            fontSize = 12.sp,
                                            color = if (pixivSessionCookie != null) palette.accent else palette.mutedText
                                        )
                                    }
                                    StatusBadge(
                                        text = when {
                                            pixivSessionChecking -> "检查中"
                                            pixivSessionCookie != null -> "已保存"
                                            else -> UiCopy.NOT_LOGGED_IN
                                        },
                                        busy = pixivSessionChecking
                                    )
                                }
                                Text(
                                    pixivLoginMessage,
                                    Modifier.fillMaxWidth(),
                                    fontSize = 12.sp,
                                    color = palette.mutedText,
                                    lineHeight = 18.sp
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            pixivLoginMessage = "请在 Pixiv 官方页面完成登录后，点击“我已登录，继续”。"
                                            pixivLoginOpen = true
                                        },
                                        enabled = !pixivSessionChecking && !busy && !downloading,
                                        modifier = Modifier.weight(1f)
                                    ) { Text(if (pixivSessionCookie == null) "账号密码登录" else "重新登录", fontSize = 13.sp) }
                                    if (pixivSessionCookie != null) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) { pixivSessionStore.clear() }
                                                    clearWebCookiesForOrigins(CookieManager.getInstance(), PIXIV_COOKIE_ORIGINS)
                                                    pixivSessionCookie = null
                                                    pixivLoginMessage = UiCopy.SESSION_REMOVED
                                                }
                                            },
                                            enabled = !pixivSessionChecking,
                                            modifier = Modifier.weight(1f)
                                        ) { Text("退出登录", fontSize = 13.sp) }
                                    }
                                }
                            }
                        }
                    }
                }

                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("解析分享内容", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                Text("粘贴分享链接，查看内容和可用清晰度", fontSize = 12.sp, color = palette.mutedText)
                            }
                            SmallBadge("单条链接")
                        }
                        TextField(
                            value = link,
                            onValueChange = { link = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = "粘贴或输入分享链接",
                            useLabelAsPlaceholder = true
                        )
                        Text(
                            "X 优先使用官方公开接口；必要时会将帖子编号发送至 FxTwitter 获取公开媒体信息，不会发送登录 Cookie。",
                            Modifier.fillMaxWidth(), fontSize = 12.sp, color = palette.mutedText, lineHeight = 18.sp
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    video = null
                                    status = "正在解析分享内容…"
                                    var parsingBilibili = false
                                    var parsingPixiv = false
                                    val result = runCatching {
                                        VideoLink.parse(link).fold(
                                            onSuccess = { parsed ->
                                                parsingBilibili = parsed.platform == VideoPlatform.BILIBILI
                                                parsingPixiv = parsed.platform == VideoPlatform.PIXIV
                                                when (parsed.platform) {
                                                    VideoPlatform.BILIBILI -> {
                                                        val cookie = withContext(Dispatchers.IO) { bilibiliSession.cookieHeader() }
                                                        BilibiliParser(client, cookie).parse(parsed)
                                                    }
                                                    VideoPlatform.DOUYIN -> douyinParser.parse(parsed)
                                                    VideoPlatform.X -> xParser.parse(parsed)
                                                    VideoPlatform.PIXIV -> pixivParser.parse(parsed, pixivSessionCookie)
                                                }
                                            },
                                            onFailure = { ParseResult.Failure(ParseFailure.INVALID_LINK) }
                                        )
                                    }.getOrElse { ParseResult.Failure(ParseFailure.NETWORK) }
                                    busy = false
                                    when (result) {
                                        is ParseResult.Success -> {
                                            video = result.video
                                            status = if (result.video.images.isNotEmpty() && result.video.variants.isNotEmpty()) {
                                                "解析完成 · ${result.video.images.size} 张图片 · ${result.video.variants.size} 个视频选项"
                                            } else if (result.video.images.isNotEmpty()) {
                                                "解析完成 · ${result.video.images.size} 张图片"
                                            } else if (result.video.novelText != null) {
                                                "解析完成 · 小说可预览并保存为 TXT"
                                            } else {
                                                "解析完成 · ${result.video.variants.size} 档清晰度可选"
                                            }
                                        }
                                        is ParseResult.Failure -> {
                                            status = if (parsingPixiv && result.reason == ParseFailure.LOGIN_REQUIRED) {
                                                UiCopy.LOGIN_REQUIRED
                                            } else {
                                                failureText(result.reason)
                                            }
                                            if (parsingPixiv && result.reason == ParseFailure.LOGIN_REQUIRED) {
                                                pixivLoginMessage = UiCopy.LOGIN_REQUIRED
                                                loginPlatformTab = LoginPlatformTab.PIXIV
                                                screenScrollState.animateScrollTo(0)
                                            }
                                            if (parsingBilibili && result.reason == ParseFailure.LOGIN_REQUIRED) {
                                                withContext(Dispatchers.IO) { bilibiliSession.clear() }
                                                biliLoggedIn = false
                                                accountStatus = UiCopy.LOGIN_EXPIRED
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !busy && link.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (busy) "正在解析…" else "开始解析", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { clipboard.getText()?.text?.let { link = it.trim() } },
                                modifier = Modifier.weight(1f)
                            ) { Text("粘贴", fontSize = 13.sp) }
                            Button(onClick = {
                                link = ""
                                video = null
                                if (!downloading) downloadPercent = null
                                status = "等待输入分享链接"
                            }, modifier = Modifier.weight(1f)) { Text("清空", fontSize = 13.sp) }
                        }
                    }
                }

                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusBadge(
                                text = when {
                                    busy -> "解析中"
                                    downloading -> "保存中"
                                    video != null -> "已就绪"
                                    else -> "待解析"
                                },
                                busy = busy || downloading
                            )
                            Text("任务状态", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                        }
                        Text(status, Modifier.fillMaxWidth(), fontSize = 13.sp, color = palette.bodyText, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        when {
                            busy -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = palette.accent))
                            downloadPercent != null -> {
                                val percent = downloadPercent!!.coerceIn(0, 100)
                                LinearProgressIndicator(progress = percent / 100f, modifier = Modifier.fillMaxWidth(), colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = palette.accent))
                                Text("保存进度 · $percent%", fontSize = 11.sp, color = palette.mutedText)
                            }
                        }
                    }
                }

                video?.let { info ->
                    val standaloneVariants = remember(info) {
                        val motionUrls = info.images.asSequence().flatMap { it.motionVariants.asSequence() }
                            .map { it.videoUrl }.toSet()
                        info.variants.filterNot { it.videoUrl in motionUrls }
                    }
                    var selectedVariantId by remember(info.id, standaloneVariants) {
                        mutableStateOf(standaloneVariants.firstOrNull()?.id)
                    }
                    val selectedVariant = standaloneVariants.firstOrNull { it.id == selectedVariantId }
                        ?: standaloneVariants.firstOrNull()
                    val selectedMotionVariants = remember(info) { mutableStateMapOf<String, MediaVariant>() }
                    val motionCount = remember(info) { info.images.count { it.motionVariants.isNotEmpty() } }

                    fun saveVideoVariant(variant: MediaVariant, displayName: String, historyTitle: String) {
                        scope.launch {
                            downloading = true
                            downloadPercent = 0
                            status = "正在保存视频 · ${variant.label}…"
                            var lastPostedPercent = 0
                            val result = downloadRepository.download(
                                variant,
                                displayName,
                                info.platform
                            ) { done, total ->
                                progressPercentIfChanged(lastPostedPercent, done, total)?.let { percent ->
                                    lastPostedPercent = percent
                                    mainHandler.post { downloadPercent = percent }
                                }
                            }
                            downloading = false
                            result.fold(
                                onSuccess = { uri ->
                                    historyStore.add(historyTitle, uri)
                                    history.clear()
                                    history.addAll(historyStore.list())
                                    downloadPercent = 100
                                    status = "已保存视频至 Movies/VideoParser · ${variant.label}"
                                },
                                onFailure = { error -> status = "保存失败：${error.message ?: "未知错误"}" }
                            )
                        }
                    }

                    SectionCard {
                        Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("解析结果", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                PlatformBadge(when (info.platform) {
                                    VideoPlatform.BILIBILI -> "哔哩哔哩"
                                    VideoPlatform.DOUYIN -> "抖音 · 无水印"
                                    VideoPlatform.X -> "X"
                                    VideoPlatform.PIXIV -> "Pixiv"
                                })
                            }
                            if (standaloneVariants.isNotEmpty()) {
                                VideoCoverPreview(
                                    coverUrl = info.coverUrl,
                                    platform = info.platform,
                                    client = coverClient,
                                    contentDescription = info.title
                                )
                            }
                            if (info.images.isNotEmpty()) {
                                Text(
                                    if (motionCount > 0) "图文内容 · ${info.images.size - motionCount} 张图片 · $motionCount 张实况" else "图文内容 · ${info.images.size} 张图片",
                                    fontSize = 13.sp,
                                    color = palette.mutedText
                                )
                                info.images.forEachIndexed { index, image ->
                                    val motionVariants = image.motionVariants
                                    val motionKey = "${info.id}:$index:${image.id}"
                                    val selectedMotionVariant = selectedMotionVariants[motionKey] ?: motionVariants.firstOrNull()
                                    val imageTitle = if (motionVariants.isNotEmpty()) {
                                        "${info.title} - 实况封面 ${index + 1}"
                                    } else {
                                        "${info.title} - 图片 ${index + 1}"
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        VideoCoverPreview(
                                            image.previewUrl ?: image.url,
                                            info.platform,
                                            coverClient,
                                            "${info.title} 第 ${index + 1} 张${if (motionVariants.isNotEmpty()) "实况封面" else "图片"}"
                                        )
                                        if (image.width > 0 && image.height > 0) {
                                            Text("${image.width}×${image.height}", fontSize = 11.sp, color = palette.mutedText)
                                        }
                                        if (selectedMotionVariant != null) {
                                            Text("实况照片 · JPG 内保留动态画面", fontSize = 12.sp, color = palette.mutedText)
                                            if (motionVariants.size > 1) {
                                                ResolutionSelector(
                                                    variants = motionVariants,
                                                    selected = selectedMotionVariant,
                                                    onSelected = { selectedMotionVariants[motionKey] = it }
                                                )
                                            }
                                        }
                                        if (selectedMotionVariant != null) {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        downloading = true
                                                        status = "正在保存实况 JPG…"
                                                        val title = "${info.title} - 实况照片 ${index + 1}"
                                                        val result = downloadRepository.downloadMotionPhoto(image, selectedMotionVariant, title, info.platform)
                                                        downloading = false
                                                        result.fold(
                                                            onSuccess = { uri ->
                                                                historyStore.add(title, uri)
                                                                history.clear(); history.addAll(historyStore.list())
                                                                status = "已保存实况 JPG 至 Pictures/VideoParser"
                                                            },
                                                            onFailure = { error -> status = "保存失败：${error.message ?: "未知错误"}" }
                                                        )
                                                    }
                                                },
                                                enabled = !downloading,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    if (downloading) "正在保存…" else "保存实况 JPG · ${selectedMotionVariant.label}",
                                                    fontSize = 14.sp
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    downloading = true
                                                    status = if (motionVariants.isNotEmpty()) {
                                                        "正在保存第 ${index + 1} 张封面图片…"
                                                    } else {
                                                        "正在保存第 ${index + 1} 张图片…"
                                                    }
                                                    val result = downloadRepository.downloadImage(image, imageTitle)
                                                    downloading = false
                                                    result.fold(
                                                        onSuccess = { uri ->
                                                            historyStore.add(imageTitle, uri)
                                                            history.clear(); history.addAll(historyStore.list())
                                                            status = "已保存${if (motionVariants.isNotEmpty()) "封面图片" else "图片"}至 Pictures/VideoParser"
                                                        },
                                                    onFailure = { error -> status = "保存失败：${error.message ?: "未知错误"}" }
                                                    )
                                                }
                                            },
                                            enabled = !downloading,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (downloading) "正在保存…" else if (motionVariants.isNotEmpty()) "保存封面图片" else "保存第 ${index + 1} 张图片",
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                                if (motionCount > 0) {
                                    Text("实况保存为含动态画面的 JPG；相册是否显示实况标记取决于相册支持情况。", fontSize = 12.sp, color = palette.mutedText)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            downloading = true
                                            var failed = 0
                                            val savedMedia = mutableListOf<Pair<String, Uri>>()
                                            val total = info.images.size
                                            info.images.forEachIndexed { index, image ->
                                                val motionKey = "${info.id}:$index:${image.id}"
                                                val motion = selectedMotionVariants[motionKey] ?: image.motionVariants.firstOrNull()
                                                val imageType = if (motion != null) "实况照片" else "图片"
                                                val imageTitle = "${info.title} - $imageType ${index + 1}"
                                                status = "正在保存第 ${index + 1}/$total 项 · $imageType…"
                                                val result = if (motion != null) {
                                                    downloadRepository.downloadMotionPhoto(image, motion, imageTitle, info.platform)
                                                } else downloadRepository.downloadImage(image, imageTitle)
                                                result.fold(
                                                    onSuccess = { uri ->
                                                        savedMedia += imageTitle to uri
                                                    },
                                                    onFailure = { failed++ }
                                                )
                                            }
                                            historyStore.addAll(savedMedia)
                                            downloading = false
                                            history.clear(); history.addAll(historyStore.list())
                                            val saved = savedMedia.size
                                            status = if (failed == 0) {
                                                if (motionCount > 0) "已保存 $saved 张图片与实况 JPG 至 Pictures/VideoParser"
                                                else "已保存 $saved 张图片至 Pictures/VideoParser"
                                            } else "已保存 $saved 项内容 · $failed 项保存失败"
                                        }
                                    },
                                    enabled = !downloading,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (downloading) "正在保存…" else if (motionCount > 0) "保存全部图片与实况" else "保存全部 ${info.images.size} 张图片",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            info.novelText?.let { novelText ->
                                val novelPreview = remember(novelText) { pixivNovelPreview(novelText) }
                                Text("小说预览", fontSize = 13.sp, color = palette.mutedText)
                                SelectionContainer {
                                    Text(
                                        novelPreview,
                                        Modifier.fillMaxWidth(),
                                        fontSize = 14.sp,
                                        lineHeight = 22.sp,
                                        color = palette.bodyText,
                                        maxLines = 12,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        pixivNovelDocument = novelText
                                        pixivNovelTitle = "${info.title}.txt"
                                        val safeName = info.title.replace(
                                            Regex("[/\\\\:*?\"<>|]"),
                                            "_"
                                        ).take(80).ifBlank { "Pixiv 小说" } + ".txt"
                                        pixivDocumentLauncher.launch(safeName)
                                    },
                                    enabled = !downloading,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (downloading) "正在保存…" else "保存小说为 TXT", fontSize = 14.sp) }
                            }
                            Text(
                                info.title,
                                Modifier.fillMaxWidth(),
                                fontSize = 17.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.mainText,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            InfoField("作者", info.author.ifBlank { "未知作者" })
                            InfoField(
                                when {
                                    info.novelText != null -> "小说编号"
                                    info.images.isEmpty() -> "视频编号"
                                    else -> "作品编号"
                                },
                                info.id,
                                selectable = true
                            )
                            DividerLine()
                            if (selectedVariant != null) {
                                ResolutionSelector(
                                    variants = standaloneVariants,
                                    selected = selectedVariant,
                                    onSelected = { selectedVariantId = it.id }
                                )
                                Button(
                                    onClick = {
                                        selectedVariant?.let { variant ->
                                            saveVideoVariant(variant, "${info.title} - ${variant.label}", info.title)
                                        }
                                    },
                                    enabled = !downloading,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (downloading) "正在保存…" else "保存所选视频", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else if (info.images.isEmpty() && info.novelText.isNullOrBlank()) {
                                Text("暂无可用清晰度", fontSize = 13.sp, color = palette.mutedText)
                            }
                        }
                    }
                }

                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("保存记录", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                            SmallBadge("本机保存")
                        }
                        if (history.isEmpty()) {
                            Text("完成保存后，作品会显示在这里。移除记录不会删除已保存文件。", fontSize = 12.sp, color = palette.mutedText, lineHeight = 18.sp)
                        } else {
                            history.forEach { record ->
                                HistoryItem(record) {
                                    historyStore.remove(record.id)
                                    history.remove(record)
                                }
                            }
                        }
                    }
                }

                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("支持范围", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                        Text(
                            "支持抖音、哔哩哔哩和 X 视频，以及抖音、X、Pixiv 图文与 Pixiv 小说。需登录或年龄确认的内容请在官方页面完成验证；付费解锁、DRM、直播和私密内容不支持。",
                            Modifier.fillMaxWidth(),
                            fontSize = 12.sp,
                            color = palette.mutedText,
                            lineHeight = 18.sp
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (loginOpen) {
            BilibiliLoginDialog(
                message = loginMessage,
                verifying = loginVerifying,
                onCookieCandidate = { cookie ->
                    if (!loginVerifying) {
                        scope.launch {
                            loginVerifying = true
                            loginMessage = "正在验证登录会话…"
                            val saved = withContext(Dispatchers.IO) {
                                runCatching { bilibiliSession.validateAndSave(cookie, client) }.getOrDefault(false)
                            }
                            loginVerifying = false
                            if (saved) {
                                biliLoggedIn = true
                                accountStatus = UiCopy.SESSION_SAVED
                                loginMessage = UiCopy.SESSION_SAVED_HELP
                                loginOpen = false
                            } else {
                                accountStatus = UiCopy.NOT_LOGGED_IN
                                loginMessage = "未检测到有效登录会话，请在官方页面完成登录后重试。"
                            }
                        }
                    }
                },
                onRefreshMessage = { loginMessage = it },
                onClose = { loginOpen = false }
            )
        }
        if (pixivLoginOpen) {
            PixivLoginDialog(
                onSessionSubmitted = { cookie, onSaveResult ->
                    pixivLoginMessage = "正在加密保存登录会话…"
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { pixivSessionStore.save(cookie) }
                        if (saved) {
                            pixivSessionCookie = cookie
                            pixivLoginMessage = UiCopy.SESSION_SAVED_HELP
                            pixivLoginOpen = false
                            status = UiCopy.SESSION_SAVED_HELP
                            onSaveResult(true)
                        } else {
                            pixivLoginMessage = "无法加密保存登录会话，请重试。"
                            onSaveResult(false)
                        }
                    }
                },
                onMessage = { pixivLoginMessage = it },
                onClose = { pixivLoginOpen = false }
            )
        }
        }
        )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PixivLoginDialog(
    onSessionSubmitted: (String, (Boolean) -> Unit) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalAppPalette.current
    val cookieManager = remember { CookieManager.getInstance() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var message by remember {
        mutableStateOf("请在 Pixiv 官方页面完成登录或年龄确认，然后点击“我已登录，继续”。")
    }
    var sessionSubmitting by remember { mutableStateOf(false) }

    fun captureSession() {
        cookieManager.flush()
        val cookie = pixivCookieFromOfficialOrigins(
            homeCookie = cookieManager.getCookie(PIXIV_HOME),
            accountCookie = cookieManager.getCookie(PIXIV_ACCOUNT_ORIGIN)
        )
        val confirmedCookie = pixivCookieForExplicitSubmission(
            rawCookie = cookie,
            action = PixivLoginAction.USER_CONFIRMED
        )
        if (confirmedCookie == null) {
            message = "未读取到登录会话。请在 Pixiv 官方页面完成登录后，再点击“我已登录，继续”。"
            onMessage(message)
        } else if (!sessionSubmitting) {
            sessionSubmitting = true
            onSessionSubmitted(confirmedCookie) { saved ->
                sessionSubmitting = false
                if (!saved) {
                    message = "登录会话保存失败，请重试或返回。"
                    onMessage(message)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { page ->
                page.stopLoading()
                page.destroy()
            }
            cookieManager.flush()
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false
        )
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(12.dp)
                .clip(RoundedCornerShape(16.dp)).background(palette.cardSurface)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Pixiv 官方登录", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                TextButton(text = "关闭", onClick = onClose)
            }
            Text(
                message,
                Modifier.fillMaxWidth(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = palette.mutedText,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        webView = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.textZoom = 100
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cookieManager.setAcceptCookie(true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame) return false
                                return request.url.scheme != "https" || !isPixivHost(request.url.host)
                            }
                        }
                        loadUrl(PIXIV_LOGIN_URL)
                    }
                },
                update = {}
            )
            Text(
                "登录会话只发送至 Pixiv 官方接口，并在本机加密保存。关闭此窗口不会退出登录。",
                Modifier.fillMaxWidth(),
                fontSize = 11.sp,
                color = palette.mutedText,
                lineHeight = 16.sp
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = ::captureSession,
                    enabled = !sessionSubmitting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (sessionSubmitting) "正在保存…" else "我已登录，继续", fontSize = 13.sp)
                }
                Button(onClick = onClose, modifier = Modifier.weight(1f)) {
                    Text("返回", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun LoginPlatformSlider(
    selected: LoginPlatformTab,
    onSelected: (LoginPlatformTab) -> Unit
) {
    val palette = LocalAppPalette.current
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.subtleSurface)
            .padding(3.dp)
    ) {
        val tabWidth = maxWidth / 2
        val selectedOffset by animateDpAsState(
            targetValue = if (selected == LoginPlatformTab.PIXIV) tabWidth else 0.dp
        )
        Box(
            Modifier.offset(x = selectedOffset)
                .width(tabWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(9.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.border, RoundedCornerShape(9.dp))
        )
        Row(Modifier.fillMaxSize()) {
            listOf(LoginPlatformTab.BILIBILI, LoginPlatformTab.PIXIV).forEach { tab ->
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelected(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (tab == LoginPlatformTab.BILIBILI) "哔哩哔哩" else "Pixiv",
                        fontSize = 13.sp,
                        fontWeight = if (selected == tab) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected == tab) palette.accent else palette.mutedText
                    )
                }
            }
        }
    }
}

private fun clearWebCookiesForOrigins(
    cookieManager: CookieManager,
    origins: List<String>,
    onComplete: () -> Unit = {}
) {
    val expirations = origins.flatMap { origin ->
        val host = Uri.parse(origin).host ?: return@flatMap emptyList()
        val parentDomain = host.substringAfter('.', "")
            .takeIf { it.contains('.') }
            ?.let { ".$it" }
        cookieManager.getCookie(origin).orEmpty()
            .split(';')
            .mapNotNull { part ->
                part.substringBefore('=').trim().takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
            }
            .distinct()
            .flatMap { name ->
                buildList {
                    add(origin to "$name=; Max-Age=0; Path=/; Secure")
                    parentDomain?.let { domain ->
                        add(origin to "$name=; Max-Age=0; Path=/; Domain=$domain; Secure")
                    }
                }
            }
    }.distinct()

    if (expirations.isEmpty()) {
        cookieManager.flush()
        onComplete()
        return
    }

    var remaining = expirations.size
    expirations.forEach { (origin, expiredCookie) ->
        cookieManager.setCookie(origin, expiredCookie) {
            remaining -= 1
            if (remaining == 0) {
                cookieManager.flush()
                onComplete()
            }
        }
    }
}

private fun isPixivHost(host: String?): Boolean = host?.lowercase()?.let {
    it == "pixiv.net" || it.endsWith(".pixiv.net")
} == true

private const val PIXIV_HOME = "https://www.pixiv.net/"
private const val PIXIV_ACCOUNT_ORIGIN = "https://accounts.pixiv.net/"
private val PIXIV_COOKIE_ORIGINS = listOf(PIXIV_HOME, PIXIV_ACCOUNT_ORIGIN)
private const val PIXIV_LOGIN_URL = "https://accounts.pixiv.net/login?return_to=https%3A%2F%2Fwww.pixiv.net%2F"
private val BILIBILI_COOKIE_ORIGINS = listOf("https://passport.bilibili.com/", "https://www.bilibili.com/")

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BilibiliLoginDialog(
    message: String,
    verifying: Boolean,
    onCookieCandidate: (String) -> Unit,
    onRefreshMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalAppPalette.current
    val cookieManager = remember { CookieManager.getInstance() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var candidateSent by remember { mutableStateOf(false) }
    var passwordLoginAttempted by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            webView?.let { page ->
                page.stopLoading()
                page.destroy()
            }
            clearWebCookiesForOrigins(cookieManager, BILIBILI_COOKIE_ORIGINS)
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(12.dp)
                .clip(RoundedCornerShape(16.dp)).background(palette.cardSurface)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "哔哩哔哩官方登录",
                    Modifier.weight(1f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.mainText
                )
                TextButton(text = "关闭", onClick = onClose)
            }
            Text(
                message,
                Modifier.fillMaxWidth(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = palette.mutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (verifying) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = palette.accent))
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        webView = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = false
                        settings.loadWithOverviewMode = false
                        settings.textZoom = 100
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cookieManager.setAcceptCookie(true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame) return false
                                val uri = request.url
                                return uri.scheme != "https" || !isBilibiliHost(uri.host)
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                super.onPageFinished(view, url)
                                val pageHost = Uri.parse(url).host
                                if (!isBilibiliHost(pageHost)) return
                                view.postDelayed({ view.repairBilibiliLoginOverlap() }, 250L)
                                if (!candidateSent && !verifying &&
                                    pageHost.equals("passport.bilibili.com", ignoreCase = true) &&
                                    !passwordLoginAttempted
                                ) {
                                    passwordLoginAttempted = true
                                    view.openBilibiliPasswordLogin(
                                        onReady = {
                                            view.postDelayed({ view.repairBilibiliLoginOverlap() }, 250L)
                                            onRefreshMessage("账号密码登录已打开，请在哔哩哔哩官方页面完成登录。")
                                        },
                                        onUnavailable = { onRefreshMessage("请在官方登录页选择“账号密码登录”。") }
                                    )
                                }
                                if (candidateSent || verifying) return
                                val rawCookie = cookieManager.getCookie("https://www.bilibili.com/") ?: return
                                if (BilibiliCookies.sanitize(rawCookie) != null) {
                                    candidateSent = true
                                    onCookieCandidate(rawCookie)
                                }
                            }
                        }
                        clearWebCookiesForOrigins(cookieManager, BILIBILI_COOKIE_ORIGINS) {
                            loadUrl(BILIBILI_LOGIN_URL)
                        }
                    }
                },
                update = {}
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        candidateSent = false
                        passwordLoginAttempted = false
                        onRefreshMessage("正在重新打开官方账号密码登录页…")
                        webView?.loadUrl(BILIBILI_LOGIN_URL)
                    },
                    enabled = !verifying,
                    modifier = Modifier.weight(1f)
                ) { Text("刷新登录页", fontSize = 13.sp) }
                Button(onClick = onClose, modifier = Modifier.weight(1f)) { Text("返回", fontSize = 13.sp) }
            }
        }
    }
}

private fun WebView.repairBilibiliLoginOverlap() {
    evaluateJavascript(BILIBILI_LOGIN_OVERLAP_FIX_SCRIPT, null)
}

private fun WebView.openBilibiliPasswordLogin(
    attempt: Int = 0,
    onReady: () -> Unit,
    onUnavailable: () -> Unit
) {
    if (attempt >= PASSWORD_LOGIN_ATTEMPTS) {
        onUnavailable()
        return
    }
    postDelayed({
        evaluateJavascript(SELECT_BILIBILI_PASSWORD_LOGIN_SCRIPT) { result ->
            when (result?.trim('"')) {
                "already", "selected" -> onReady()
                else -> openBilibiliPasswordLogin(attempt + 1, onReady, onUnavailable)
            }
        }
    }, if (attempt == 0) 900L else 700L)
}

private const val PASSWORD_LOGIN_ATTEMPTS = 20
private val BILIBILI_LOGIN_OVERLAP_FIX_SCRIPT = """
    (function() {
        function visible(element) {
            return !!element && element.getClientRects().length > 0 &&
                getComputedStyle(element).visibility !== 'hidden';
        }
        function textOf(element) {
            return (element.innerText || element.textContent || '').replace(/\s+/g, ' ').trim();
        }
        function actionOf(label) {
            return label.closest('button,[role="button"],a,[class*="btn"],[class*="button"]') || label.parentElement || label;
        }
        function shiftFor(action) {
            return Number(action.getAttribute('data-videoparser-overlap-shift') || 0);
        }
        requestAnimationFrame(function() {
            var elements = Array.prototype.slice.call(document.querySelectorAll('body *'));
            var agreements = elements.filter(function(element) {
                var text = textOf(element);
                return visible(element) && text.length > 0 && text.length < 180 &&
                    /我已阅读|用户协议/.test(text) && /隐私政策/.test(text);
            }).sort(function(a, b) { return textOf(a).length - textOf(b).length; });
            var loginLabels = elements.filter(function(element) {
                return visible(element) && /^(登录|立即登录)$/.test(textOf(element));
            }).sort(function(a, b) {
                var ar = a.getBoundingClientRect();
                var br = b.getBoundingClientRect();
                return (ar.width * ar.height) - (br.width * br.height);
            });
            var smsLabels = elements.filter(function(element) {
                return visible(element) && /^(手机)?短信登录$/.test(textOf(element));
            }).sort(function(a, b) {
                var ar = a.getBoundingClientRect();
                var br = b.getBoundingClientRect();
                return (ar.width * ar.height) - (br.width * br.height);
            });

            var loginAction = loginLabels.length ? actionOf(loginLabels[0]) : null;
            if (loginAction && agreements.length) {
                var agreementRect = agreements[0].getBoundingClientRect();
                var loginRect = loginAction.getBoundingClientRect();
                var oldLoginShift = shiftFor(loginAction);
                var originalLoginTop = loginRect.top - oldLoginShift;
                if (originalLoginTop - agreementRect.bottom < 8) {
                    var nextLoginShift = Math.ceil(agreementRect.bottom - originalLoginTop + 16);
                    if (nextLoginShift > oldLoginShift && nextLoginShift <= 180) {
                        loginAction.style.setProperty('translate', '0 ' + nextLoginShift + 'px', 'important');
                        loginAction.style.setProperty('z-index', '2', 'important');
                        loginAction.setAttribute('data-videoparser-overlap-shift', String(nextLoginShift));
                    }
                }
            }

            var maxShift = loginAction ? shiftFor(loginAction) : 0;
            if (loginAction && smsLabels.length) {
                var smsAction = actionOf(smsLabels[0]);
                var smsRect = smsAction.getBoundingClientRect();
                var loginRect = loginAction.getBoundingClientRect();
                var oldSmsShift = shiftFor(smsAction);
                var originalSmsTop = smsRect.top - oldSmsShift;
                var requiredSmsTop = loginRect.bottom + 12;
                if (originalSmsTop < requiredSmsTop) {
                    var nextSmsShift = Math.ceil(requiredSmsTop - originalSmsTop);
                    if (nextSmsShift > oldSmsShift && nextSmsShift <= 240) {
                        smsAction.style.setProperty('translate', '0 ' + nextSmsShift + 'px', 'important');
                        smsAction.style.setProperty('z-index', '2', 'important');
                        smsAction.setAttribute('data-videoparser-overlap-shift', String(nextSmsShift));
                    }
                }
                maxShift = Math.max(maxShift, shiftFor(smsAction));
            }

            if (maxShift > 0) {
                document.body.style.setProperty('padding-bottom', 'calc(' + maxShift + 'px + 16px)', 'important');
            }
        });
    })();
""".trimIndent()
private val SELECT_BILIBILI_PASSWORD_LOGIN_SCRIPT = """
    (function() {
        function visible(element) {
            return !!element && element.getClientRects().length > 0 &&
                getComputedStyle(element).visibility !== 'hidden';
        }
        function passwordFormReady() {
            return Array.prototype.some.call(document.querySelectorAll('input'), function(input) {
                return visible(input) && (input.type === 'password' || /密码/.test(input.placeholder || ''));
            });
        }
        var tabs = Array.prototype.slice.call(document.querySelectorAll('.tabs_wp > div, a,button,[role="button"],div,span'));
        var label = tabs.find(function(element) {
            return visible(element) && /^(账号)?密码登录$/.test((element.textContent || '').trim());
        });
        if (!label) return 'missing';
        if (passwordFormReady() || label.classList.contains('tab_active') || label.getAttribute('aria-selected') === 'true') return 'already';
        // The official login page binds its Vue click handler to the tab itself.
        // Clicking its parent only bubbles upward and never activates this tab.
        label.click();
        return passwordFormReady() ? 'selected' : 'pending';
    })();
""".trimIndent()

private fun isBilibiliHost(host: String?): Boolean = host?.lowercase()?.let {
    it == "bilibili.com" || it.endsWith(".bilibili.com")
} == true

private const val BILIBILI_LOGIN_URL = "https://passport.bilibili.com/login?gourl=https%3A%2F%2Fwww.bilibili.com%2F"

@Composable
private fun AppHeader() {
    val palette = LocalAppPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.app_header_icon),
            contentDescription = null,
            modifier = Modifier.size(48.dp).clip(CircleShape)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("视频解析", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = palette.mainText)
            Text("分享内容解析 · 清晰度选择 · 本地保存", fontSize = 12.sp, color = palette.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(palette.cardSurface)
            .border(1.dp, palette.border, shape).padding(16.dp),
        content = content
    )
}

@Composable
private fun InfoField(label: String, value: String, selectable: Boolean = false) {
    val palette = LocalAppPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.mutedText)
        if (selectable) {
            SelectionContainer {
                Text(value, Modifier.fillMaxWidth(), fontSize = 13.sp, color = palette.bodyText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text(value, Modifier.fillMaxWidth(), fontSize = 13.sp, color = palette.bodyText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ResolutionSelector(
    variants: List<MediaVariant>,
    selected: MediaVariant,
    onSelected: (MediaVariant) -> Unit
) {
    val palette = LocalAppPalette.current
    val popupState = remember(variants.map { it.id }) { mutableStateOf(false) }
    val canChoose = variants.size > 1
    val selectedIndex = variants.indexOfFirst { it.id == selected.id }.coerceAtLeast(0)

    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(palette.cardSurface)
                .clickable(enabled = canChoose) { popupState.value = !popupState.value }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(palette.accentSurface), contentAlignment = Alignment.Center) {
                Text("HD", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("选择清晰度", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.mainText)
                Text("${selected.label} · ${variants.size} 档可选", fontSize = 12.sp, color = palette.bodyText)
            }
            Text(if (canChoose) "⌄" else "✓", fontSize = 18.sp, color = if (canChoose) palette.accent else palette.mutedText)
        }
        ListPopup(
            show = popupState,
            alignment = PopupPositionProvider.Align.Left,
            enableWindowDim = false,
            shadowElevation = 0.dp,
            onDismissRequest = { popupState.value = false },
            maxHeight = 320.dp
        ) {
            ListPopupColumn {
                variants.forEachIndexed { index, variant ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (index == selectedIndex) palette.accentSurface else Color.Transparent)
                            .clickable { onSelected(variant); popupState.value = false }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(variant.label, Modifier.weight(1f), fontSize = 14.sp, color = if (index == selectedIndex) palette.accent else palette.mainText)
                        if (index == selectedIndex) Text("✓", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryItem(record: DownloadRecord, onRemove: () -> Unit) {
    val palette = LocalAppPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(palette.subtleSurface).padding(11.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(30.dp).clip(RoundedCornerShape(9.dp)).background(palette.accentSurface),
            contentAlignment = Alignment.Center
        ) {
            Text("✓", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accent)
        }
        Column(Modifier.weight(1f).padding(top = 1.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(record.title, fontSize = 12.sp, color = palette.bodyText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(record.completedAt))} · 已保存",
                fontSize = 10.sp,
                color = palette.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(text = "移除记录", onClick = onRemove)
    }
}

@Composable
private fun DividerLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalAppPalette.current.border))
}

@Composable
private fun PlatformBadge(text: String) {
    val palette = LocalAppPalette.current
    Box(Modifier.clip(RoundedCornerShape(9.dp)).background(palette.accentSurface).padding(horizontal = 9.dp, vertical = 6.dp)) {
        Text(text, fontSize = 10.sp, color = palette.accent, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SmallBadge(text: String) {
    val palette = LocalAppPalette.current
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(palette.badgeSurface).padding(horizontal = 8.dp, vertical = 5.dp)) {
        Text(text, fontSize = 10.sp, color = palette.mutedText, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun StatusBadge(text: String, busy: Boolean) {
    val palette = LocalAppPalette.current
    val background = if (busy) palette.busySurface else palette.accentSurface
    val foreground = if (busy) palette.busyText else palette.accent
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(background).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(text, fontSize = 10.sp, color = foreground, fontWeight = FontWeight.SemiBold)
    }
}

private fun failureText(reason: ParseFailure): String = when (reason) {
    ParseFailure.INVALID_LINK -> "链接无效或平台暂不支持，请检查分享链接"
    ParseFailure.NETWORK -> "网络请求失败，请稍后重试"
    ParseFailure.LOGIN_REQUIRED -> UiCopy.LOGIN_REQUIRED
    ParseFailure.NO_MEDIA -> "未找到可保存的视频、图片或小说"
    ParseFailure.MALFORMED -> "平台返回的数据异常，请稍后重试"
    ParseFailure.PLATFORM_BLOCKED -> "平台暂时拒绝解析请求，请稍后重试"
}
