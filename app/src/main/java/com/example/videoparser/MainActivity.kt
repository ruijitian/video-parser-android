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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.example.videoparser.parser.pixiv.sanitizePixivCookie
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
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val client = remember { OkHttpClient() }
    val downloadRepository = remember(context, client) {
        MediaDownloadRepository(context.applicationContext, client)
    }
    val douyinParser = remember(client) { DouyinParser(client) }
    val xParser = remember(client) { XParser(client) }
    val pixivParser = remember(client) { PixivParser(client) }
    val scope = rememberCoroutineScope()

    var link by remember { mutableStateOf(initial) }
    var status by remember { mutableStateOf("粘贴抖音、哔哩哔哩、X 或 Pixiv 链接") }
    var video by remember { mutableStateOf<VideoInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableStateOf<Int?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var loginOpen by remember { mutableStateOf(false) }
    var loginVerifying by remember { mutableStateOf(false) }
    var biliLoggedIn by remember { mutableStateOf(false) }
    var accountStatus by remember { mutableStateOf("正在检查登录状态…") }
    var loginMessage by remember { mutableStateOf("正在打开哔哩哔哩官方账号密码登录方式。") }
    var pixivLoginOpen by remember { mutableStateOf(false) }
    var pixivLoginRequired by remember { mutableStateOf(false) }
    var pixivSessionCookie by remember { mutableStateOf<String?>(null) }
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
                status = "正在写入 UTF-8 TXT 文档…"
                val result = downloadRepository.saveTextDocument(uri, text)
                downloading = false
                result.fold(
                    onSuccess = { savedUri ->
                        historyStore.add(title, savedUri)
                        history.clear()
                        history.addAll(historyStore.list())
                        status = "小说 TXT 已保存"
                    },
                    onFailure = { error -> status = "小说保存失败：${error.message ?: "未知错误"}" }
                )
            }
        }
    }

    LaunchedEffect(bilibiliSession, client) {
        val savedCookie = withContext(Dispatchers.IO) { bilibiliSession.cookieHeader() }
        if (savedCookie == null) {
            withContext(Dispatchers.IO) { bilibiliSession.clear() }
            biliLoggedIn = false
            accountStatus = "未登录"
        } else {
            val valid = withContext(Dispatchers.IO) { BilibiliSessionStore.isValid(savedCookie, client) }
            if (valid) {
                biliLoggedIn = true
                accountStatus = "已登录"
            } else {
                withContext(Dispatchers.IO) { bilibiliSession.clear() }
                biliLoggedIn = false
                accountStatus = "登录已失效，请重新登录"
            }
        }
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
                        Modifier.fillMaxWidth().widthIn(max = 620.dp).verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                AppHeader()

                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("哔哩哔哩账号", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                Text(accountStatus, fontSize = 12.sp, color = if (biliLoggedIn) palette.accent else palette.mutedText)
                            }
                            StatusBadge(if (loginVerifying) "验证中" else if (biliLoggedIn) "已登录" else "未登录", busy = loginVerifying)
                        }
                        Text(
                            "使用官方登录页完成账号密码验证。密码仅由哔哩哔哩页面处理；本应用只加密保存必要的登录会话。",
                            Modifier.fillMaxWidth(), fontSize = 12.sp, color = palette.mutedText, lineHeight = 18.sp
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    loginMessage = "正在打开哔哩哔哩官方账号密码登录方式。"
                                    loginOpen = true
                                },
                                enabled = !loginVerifying,
                                modifier = Modifier.weight(1f)
                            ) { Text(if (biliLoggedIn) "切换账号" else "账号密码登录", fontSize = 13.sp) }
                            if (biliLoggedIn) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { bilibiliSession.clear() }
                                            biliLoggedIn = false
                                            accountStatus = "未登录"
                                            loginMessage = "登录会话已从本机删除。"
                                        }
                                    },
                                    enabled = !loginVerifying,
                                    modifier = Modifier.weight(1f)
                                ) { Text("退出登录", fontSize = 13.sp) }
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
                                Text("解析公开视频", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                Text("粘贴分享链接，查看可用画质", fontSize = 12.sp, color = palette.mutedText)
                            }
                            SmallBadge("单条链接")
                        }
                        TextField(
                            value = link,
                            onValueChange = { link = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = "粘贴或输入作品链接",
                            useLabelAsPlaceholder = true
                        )
                        Text(
                            "X 优先使用官方公开接口，必要时向 FxTwitter 发送帖子编号获取公开媒体信息，不发送登录 Cookie。",
                            Modifier.fillMaxWidth(), fontSize = 12.sp, color = palette.mutedText, lineHeight = 18.sp
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    video = null
                                    status = "正在读取公开视频信息…"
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
                                                "解析完成 · " + result.video.images.size + " 张图片 · " + result.video.variants.size + " 个视频选项"
                                            } else if (result.video.images.isNotEmpty()) {
                                                "图文解析完成 · ${result.video.images.size} 张图片"
                                            } else if (result.video.novelText != null) {
                                                "小说解析完成 · ${result.video.novelText.length} 字"
                                            } else {
                                                "解析完成 · 可用 ${result.video.variants.size} 档清晰度"
                                            }
                                            pixivLoginRequired = false
                                        }
                                        is ParseResult.Failure -> {
                                            status = failureText(result.reason)
                                            if (parsingBilibili && result.reason == ParseFailure.LOGIN_REQUIRED) {
                                                withContext(Dispatchers.IO) { bilibiliSession.clear() }
                                                biliLoggedIn = false
                                                accountStatus = "登录已失效，请重新登录"
                                            }
                                            pixivLoginRequired =
                                                parsingPixiv && result.reason == ParseFailure.LOGIN_REQUIRED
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
                                status = "粘贴抖音、哔哩哔哩、X 或 Pixiv 作品链接"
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
                                    downloading -> "下载中"
                                    video != null -> "已就绪"
                                    else -> "待操作"
                                },
                                busy = busy || downloading
                            )
                            Text("任务状态", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                        }
                        Text(status, Modifier.fillMaxWidth(), fontSize = 13.sp, color = palette.bodyText, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (pixivLoginRequired) {
                            Text(
                                "Pixiv 要求登录或年龄确认。只会在 Pixiv 官方页面登录，密码不会交给解析器。",
                                Modifier.fillMaxWidth(), fontSize = 12.sp, color = palette.mutedText, lineHeight = 18.sp
                            )
                            Button(
                                onClick = { pixivLoginOpen = true },
                                enabled = !busy && !downloading,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("打开 Pixiv 官方登录", fontSize = 13.sp) }
                        } else if (pixivSessionCookie != null) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Pixiv 登录仅保存在本次运行内存", Modifier.weight(1f), fontSize = 11.sp, color = palette.mutedText)
                                TextButton(text = "退出", onClick = { pixivSessionCookie = null })
                            }
                        }
                        when {
                            busy -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = palette.accent))
                            downloadPercent != null -> {
                                val percent = downloadPercent!!.coerceIn(0, 100)
                                LinearProgressIndicator(progress = percent / 100f, modifier = Modifier.fillMaxWidth(), colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = palette.accent))
                                Text("下载进度  $percent%", fontSize = 11.sp, color = palette.mutedText)
                            }
                        }
                    }
                }

                video?.let { info ->
                    var selectedVariantId by remember(info.id, info.variants) {
                        mutableStateOf(info.variants.firstOrNull()?.id)
                    }
                    val selectedVariant = info.variants.firstOrNull { it.id == selectedVariantId }
                        ?: info.variants.firstOrNull()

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
                            if (info.variants.isNotEmpty()) {
                                VideoCoverPreview(
                                    coverUrl = info.coverUrl,
                                    platform = info.platform,
                                    client = client,
                                    contentDescription = info.title
                                )
                            }
                            if (info.images.isNotEmpty()) {
                                Text("图文内容 · ${info.images.size} 张图片", fontSize = 13.sp, color = palette.mutedText)
                                info.images.forEachIndexed { index, image ->
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        VideoCoverPreview(image.previewUrl ?: image.url, info.platform, client, "${info.title} 第 ${index + 1} 张图片")
                                        if (image.width > 0 && image.height > 0) {
                                            Text("${image.width}×${image.height}", fontSize = 11.sp, color = palette.mutedText)
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    downloading = true
                                                    status = "正在保存第 ${index + 1} 张图片…"
                                                    val result = downloadRepository.downloadImage(image, "${info.title} - 图片 ${index + 1}")
                                                    downloading = false
                                                    result.fold(
                                                        onSuccess = { uri ->
                                                            historyStore.add("${info.title} - 图片 ${index + 1}", uri)
                                                            history.clear(); history.addAll(historyStore.list())
                                                            status = "图片已保存到 Pictures/VideoParser"
                                                        },
                                                        onFailure = { error -> status = "图片保存失败：${error.message ?: "未知错误"}" }
                                                    )
                                                }
                                            },
                                            enabled = !downloading,
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text(if (downloading) "正在保存…" else "保存第 ${index + 1} 张", fontSize = 14.sp) }
                                    }
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            downloading = true
                                            var saved = 0
                                            var failed = 0
                                            val savedImages = mutableListOf<Pair<String, Uri>>()
                                            info.images.forEachIndexed { index, image ->
                                                status = "正在保存图片 ${index + 1}/${info.images.size}…"
                                                val title = "${info.title} - 图片 ${index + 1}"
                                                val result = downloadRepository.downloadImage(image, title)
                                                result.fold(
                                                    onSuccess = { uri ->
                                                        saved++
                                                        savedImages += title to uri
                                                    },
                                                    onFailure = { failed++ }
                                                )
                                            }
                                            historyStore.addAll(savedImages)
                                            downloading = false
                                            history.clear(); history.addAll(historyStore.list())
                                            status = if (failed == 0) "已保存全部 $saved 张图片到 Pictures/VideoParser" else "已保存 $saved 张，$failed 张失败"
                                        }
                                    },
                                    enabled = !downloading,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (downloading) "正在保存图片…" else "保存全部 ${info.images.size} 张图片", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                            }
                            info.novelText?.let { novelText ->
                                Text("小说正文", fontSize = 13.sp, color = palette.mutedText)
                                SelectionContainer {
                                    Text(
                                        novelText,
                                        Modifier.fillMaxWidth(),
                                        fontSize = 14.sp,
                                        lineHeight = 22.sp,
                                        color = palette.bodyText
                                    )
                                }
                                Button(
                                    onClick = {
                                        pixivNovelDocument = novelText
                                        pixivNovelTitle = "${info.title}.txt"
                                        val safeName = info.title.replace(
                                            Regex("[/\\\\:*?\"<>|]"),
                                            "_"
                                        ).take(80).ifBlank { "Pixiv小说" } + ".txt"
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
                            InfoField("作者", info.author.ifBlank { "未知" })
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
                                    variants = info.variants,
                                    selected = selectedVariant,
                                    onSelected = { selectedVariantId = it.id }
                                )
                                Button(
                                    onClick = {
                                        selectedVariant?.let { variant ->
                                            scope.launch {
                                                downloading = true
                                                downloadPercent = 0
                                                status = "正在保存 ${variant.label}…"
                                                var lastPostedPercent = 0
                                                val result = downloadRepository.download(
                                                    variant,
                                                    "${info.title} - ${variant.label}",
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
                                                        historyStore.add(info.title, uri)
                                                        history.clear()
                                                        history.addAll(historyStore.list())
                                                        downloadPercent = 100
                                                        status = "已保存到 Movies/VideoParser · ${variant.label}"
                                                    },
                                                    onFailure = { error -> status = "下载失败：${error.message ?: "未知错误"}" }
                                                )
                                            }
                                        }
                                    },
                                    enabled = !downloading,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (downloading) "正在保存…" else "保存所选清晰度", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else if (info.images.isEmpty() && info.novelText.isNullOrBlank()) {
                                Text("没有可下载的清晰度", fontSize = 13.sp, color = palette.mutedText)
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
                            Text("下载记录", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.mainText)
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
                            "支持抖音、哔哩哔哩、X 公开视频，X / Pixiv 图文及 Pixiv 小说；登录或年龄受限内容遵循平台权限。付费解锁、DRM、直播和私密内容不支持。",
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
                            loginMessage = "正在验证登录状态…"
                            val saved = withContext(Dispatchers.IO) {
                                runCatching { bilibiliSession.validateAndSave(cookie, client) }.getOrDefault(false)
                            }
                            loginVerifying = false
                            if (saved) {
                                biliLoggedIn = true
                                accountStatus = "已登录"
                                loginMessage = "登录成功，会话已加密保存在本机。"
                                loginOpen = false
                            } else {
                                accountStatus = "未登录"
                                loginMessage = "未检测到有效登录状态。请完成密码登录后刷新页面，或关闭后重试。"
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
                onSessionAvailable = { cookie ->
                    pixivSessionCookie = cookie
                    pixivLoginRequired = false
                    pixivLoginOpen = false
                    status = "已接入本次 Pixiv 登录状态，请重新解析作品"
                },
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
    onSessionAvailable: (String) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalAppPalette.current
    val cookieManager = remember { CookieManager.getInstance() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var message by remember { mutableStateOf("请在 Pixiv 官方页面完成账号登录和年龄确认。") }
    var sessionSent by remember { mutableStateOf(false) }

    fun captureSession() {
        val cookie = sanitizePixivCookie(cookieManager.getCookie(PIXIV_HOME))
        if (cookie == null) {
            message = "尚未检测到有效 Pixiv 登录状态，请完成登录后再试。"
        } else if (!sessionSent) {
            sessionSent = true
            onSessionAvailable(cookie)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { page ->
                page.stopLoading()
                page.destroy()
            }
            cookieManager.removeAllCookies { cookieManager.flush() }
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

                            override fun onPageFinished(view: WebView, url: String) {
                                super.onPageFinished(view, url)
                                if (!isPixivHost(Uri.parse(url).host) || sessionSent) return
                                if (sanitizePixivCookie(cookieManager.getCookie(PIXIV_HOME)) != null) {
                                    message = "已检测到 Pixiv 登录状态，正在接入本次解析会话。"
                                    captureSession()
                                }
                            }
                        }
                        cookieManager.removeAllCookies {
                            loadUrl(PIXIV_LOGIN_URL)
                        }
                    }
                },
                update = {}
            )
            Text(
                "密码仅由 Pixiv 官方页面处理；登录 Cookie 仅用于本次解析，不写入应用存储。关闭窗口后清除 WebView Cookie。",
                Modifier.fillMaxWidth(),
                fontSize = 11.sp,
                color = palette.mutedText,
                lineHeight = 16.sp
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = ::captureSession, modifier = Modifier.weight(1f)) {
                    Text("我已登录，继续", fontSize = 13.sp)
                }
                Button(onClick = onClose, modifier = Modifier.weight(1f)) {
                    Text("返回", fontSize = 13.sp)
                }
            }
        }
    }
}

private fun isPixivHost(host: String?): Boolean = host?.lowercase()?.let {
    it == "pixiv.net" || it.endsWith(".pixiv.net")
} == true

private const val PIXIV_HOME = "https://www.pixiv.net/"
private const val PIXIV_LOGIN_URL = "https://accounts.pixiv.net/login?return_to=https%3A%2F%2Fwww.pixiv.net%2F"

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
            cookieManager.removeAllCookies(null)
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
                        cookieManager.removeAllCookies {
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
            Text("公开分享 · 清晰度选择 · 本地保存", fontSize = 12.sp, color = palette.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                Text("下载清晰度", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.mainText)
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
        TextButton(text = "移除", onClick = onRemove)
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
    ParseFailure.INVALID_LINK -> "链接无效或平台不受支持"
    ParseFailure.NETWORK -> "网络请求失败，请稍后重试"
    ParseFailure.LOGIN_REQUIRED -> "该视频需要登录，暂不支持"
    ParseFailure.NO_MEDIA -> "没有可用媒体流"
    ParseFailure.MALFORMED -> "平台返回数据格式异常"
    ParseFailure.PLATFORM_BLOCKED -> "平台拒绝了公开解析请求"
}
