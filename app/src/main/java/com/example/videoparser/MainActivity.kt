package com.example.videoparser

import android.content.Intent
import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import com.haooz.nexioui.progressbar.ProgressBar
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.haooz.nexioui.scrolledge.scrollEdge
import com.haooz.nexioui.topappbar.SharedScrollBehavior
import com.haooz.nexioui.topappbar.rememberCollapsibleTopAppBarState
import com.haooz.softglass.SoftGlassTheme
import com.haooz.softglass.GlassMaterialLevel
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.material.NexioMaterialLevel
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.nexioui.indication.NexioIndication
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.videoparser.download.DownloadHistoryStore
import com.example.videoparser.download.progressPercentIfChanged
import com.example.videoparser.download.DownloadRecord
import com.example.videoparser.download.MediaDownloadRepository
import com.example.videoparser.download.runSaveAction
import com.example.videoparser.auth.BilibiliCookies
import com.example.videoparser.auth.BilibiliSessionStore
import com.example.videoparser.auth.SessionCheck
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.card.CardDefaults
import androidx.compose.material3.Icon
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.surface.Surface
import com.haooz.nexioui.text.NexioText as Text
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.basic.Check
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.nexioui.theme.NexioTextStyles
import com.haooz.nexioui.theme.NexioDarkColorScheme
import com.haooz.nexioui.theme.NexioLightColorScheme
import com.haooz.nexioui.theme.NexioColorScheme
import com.haooz.softglass.shape.ContinuousRoundedRectangle

internal data class AppPalette(
    val accent: Color,
    val canvas: Color,
    val mainText: Color,
    val bodyText: Color,
    val mutedText: Color,
    val accentSurface: Color,
    val subtleSurface: Color,
    val busySurface: Color,
    val busyText: Color
)

private fun NexioColorScheme.appPalette() = AppPalette(
    accent = primary,
    canvas = surface,
    mainText = onSurface,
    bodyText = onSurfaceSecondary,
    mutedText = onSurfaceVariantSummary,
    accentSurface = tertiaryContainer,
    subtleSurface = surfaceContainer,
    busySurface = secondaryVariant,
    busyText = onSecondaryVariant
)

internal val LocalAppPalette = staticCompositionLocalOf { NexioLightColorScheme.appPalette() }

private fun appTextStyle(size: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontSize = size.sp,
    lineHeight = 1.35.em,
    fontWeight = weight
)

private val AppTextStyles = NexioTextStyles(
    main = appTextStyle(14),
    paragraph = appTextStyle(14),
    body1 = appTextStyle(14),
    body2 = appTextStyle(13),
    button = appTextStyle(13, FontWeight.Medium),
    footnote1 = appTextStyle(12),
    footnote2 = appTextStyle(11),
    headline1 = appTextStyle(15, FontWeight.SemiBold),
    headline2 = appTextStyle(14, FontWeight.SemiBold),
    subtitle = appTextStyle(13, FontWeight.SemiBold),
    title1 = appTextStyle(26, FontWeight.Bold),
    title2 = appTextStyle(20, FontWeight.Bold),
    title3 = appTextStyle(17, FontWeight.SemiBold),
    title4 = appTextStyle(15, FontWeight.SemiBold)
)

internal object AppUi {
    val cardShape = ContinuousRoundedRectangle(CardDefaults.CornerRadius)
    val sectionTitle @Composable get() = NexioTheme.textStyles.headline1.fontSize
    val body @Composable get() = NexioTheme.textStyles.body1.fontSize
    val caption @Composable get() = NexioTheme.textStyles.footnote1.fontSize
    val spacing = 8.dp
}

private enum class LoginPlatform { BILIBILI, DOUYIN, PIXIV }

internal object UiCopy {
    const val SAVING = "保存中…"
    const val PARSING = "解析中…"
    const val PARSE = "解析"
    const val LOGIN = "登录"
    const val RELOGIN = "重新登录"
    const val LOGOUT = "退出登录"
    const val ACCOUNT = "账号"
    const val WAITING = "粘贴链接后开始解析"
    const val CONFIRM_LOGIN = "确认登录"
    const val LOGIN_CHECKING = "正在检查登录状态…"
    const val SESSION_SAVED = "登录会话已加密保存"
    const val NOT_LOGGED_IN = "未登录"
    const val LOGIN_EXPIRED = "登录已失效，请重新登录"
    const val SESSION_UNVERIFIED = "待验证"
    const val SESSION_HELP = "密码由平台官方页面处理；登录会话在本机加密保存。"
    const val SESSION_SAVED_HELP = "登录会话已加密保存，请重新解析内容。"
    const val SESSION_REMOVED = "登录会话已从本机删除。"
    const val LOGIN_REQUIRED = "当前内容需要登录或年龄确认，请在平台官方页面完成验证后重试。"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NexioMaterial.level = NexioMaterialLevel.Frosted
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
    val nexioColors = remember(darkMode) {
        if (darkMode) NexioDarkColorScheme else NexioLightColorScheme
    }
    val palette = remember(nexioColors) { nexioColors.appPalette() }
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
    val requireWriteAccess = rememberMediaWriteAccess()
    val screenScrollState = rememberScrollState()

    var link by remember { mutableStateOf(initial) }
    var status by remember { mutableStateOf(UiCopy.WAITING) }
    var video by remember { mutableStateOf<VideoInfo?>(null) }
    var authorSecUid by remember { mutableStateOf<String?>(null) }
    var authorPlatform by remember { mutableStateOf<VideoPlatform?>(null) }
    var detailOpen by remember { mutableStateOf(false) }
    val qualityChoices = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableStateOf<Int?>(null) }
    var downloading by remember { mutableStateOf(false) }
    LaunchedEffect(status, downloading) {
        if (!downloading && (status.startsWith("已保存") || status.startsWith("保存失败") ||
                status.startsWith("批量完成") || status.startsWith("批量保存失败"))) {
            Toast.makeText(context, status, Toast.LENGTH_LONG).show()
        }
    }
    var loginOpen by remember { mutableStateOf(false) }
    var loginVerifying by remember { mutableStateOf(false) }
    var biliLoggedIn by remember { mutableStateOf(false) }
    var loginPlatform by remember { mutableStateOf(LoginPlatform.DOUYIN) }
    var accountStatus by remember { mutableStateOf(UiCopy.LOGIN_CHECKING) }
    var loginMessage by remember { mutableStateOf(UiCopy.SESSION_HELP) }
    var douyinLoginOpen by remember { mutableStateOf(false) }
    var douyinLoginMessage by remember { mutableStateOf("请在抖音官方页面点击“登录”，并在官方登录窗口完成验证。") }
    var douyinLoggedIn by remember { mutableStateOf(false) }
    var douyinSessionRevision by remember { mutableIntStateOf(0) }
    var pixivLoginOpen by remember { mutableStateOf(false) }
    var pixivSessionCookie by remember { mutableStateOf<String?>(null) }
    var pixivSessionChecking by remember { mutableStateOf(true) }
    var pixivLoginMessage by remember { mutableStateOf(UiCopy.SESSION_HELP) }

    suspend fun parseMediaLink(parsed: VideoLink): ParseResult = when (parsed.platform) {
        VideoPlatform.BILIBILI -> {
            val cookie = withContext(Dispatchers.IO) { bilibiliSession.cookieHeader() }
            BilibiliParser(client, cookie).parse(parsed)
        }
        VideoPlatform.DOUYIN -> douyinParser.parse(parsed)
        VideoPlatform.X -> xParser.parse(parsed)
        VideoPlatform.PIXIV -> pixivParser.parse(parsed, pixivSessionCookie)
    }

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
                if (downloading) return@launch
                runSaveAction(
                    setBusy = { downloading = it; if (it) downloadPercent = null },
                    action = {
                        status = "正在保存小说 TXT…"
                        downloadRepository.saveTextDocument(uri, text)
                    },
                    onResult = { result ->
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
                )
            }
        }
    }
    val authorFeedState = remember(authorPlatform, authorSecUid) { AuthorFeedUiState() }
    BackHandler(enabled = authorSecUid != null && detailOpen) {
        detailOpen = false
        video = null
    }

    LaunchedEffect(bilibiliSession, client) {
        val savedCookie = withContext(Dispatchers.IO) { bilibiliSession.cookieHeader() }
        if (savedCookie == null) {
            biliLoggedIn = false
            accountStatus = UiCopy.NOT_LOGGED_IN
        } else {
            when (withContext(Dispatchers.IO) { BilibiliSessionStore.checkSession(savedCookie, client) }) {
                SessionCheck.VALID -> { biliLoggedIn = true; accountStatus = UiCopy.SESSION_SAVED }
                SessionCheck.EXPIRED -> {
                    withContext(Dispatchers.IO) { bilibiliSession.clear() }
                    biliLoggedIn = false
                    accountStatus = UiCopy.LOGIN_EXPIRED
                    loginMessage = UiCopy.LOGIN_EXPIRED
                }
                SessionCheck.UNAVAILABLE -> {
                    biliLoggedIn = true
                    accountStatus = UiCopy.SESSION_UNVERIFIED
                    loginMessage = "暂时无法验证，本机登录会话已保留。"
                }
            }
        }
    }

    LaunchedEffect(pixivSessionStore) {
        val savedCookie = withContext(Dispatchers.IO) { pixivSessionStore.cookieHeader() }
        pixivSessionCookie = savedCookie
        pixivSessionChecking = false
        pixivLoginMessage = UiCopy.SESSION_HELP
    }

    LaunchedEffect(Unit) {
        douyinLoggedIn = isDouyinSession(CookieManager.getInstance().getCookie(DOUYIN_HOME))
    }

    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val authorListVisible = pageIndex == 0 && authorSecUid != null && !detailOpen
    val authorGridState = key(authorPlatform, authorSecUid) { rememberLazyGridState() }
    val showPageTop by remember { derivedStateOf { screenScrollState.value > 0 } }
    val pageBackdrop = rememberLayerBackdrop()
    val topBarState = rememberCollapsibleTopAppBarState()
    val scrollBehavior = remember(topBarState) { SharedScrollBehavior(topBarState) }
    val indication = remember(palette.mainText) { NexioIndication(color = palette.mainText) }
    LaunchedEffect(pageIndex) {
        screenScrollState.scrollTo(0)
        scrollBehavior.expand()
    }
    LaunchedEffect(authorListVisible) {
        if (authorListVisible) {
            screenScrollState.scrollTo(0)
            scrollBehavior.expand()
        }
    }
    CompositionLocalProvider(LocalAppPalette provides palette, LocalPageBackdrop provides pageBackdrop) {
        SoftGlassTheme(isDark = darkMode, level = GlassMaterialLevel.FROSTED) {
        NexioTheme(isDark = darkMode, colorScheme = nexioColors, textStyles = AppTextStyles) {
        CompositionLocalProvider(LocalIndication provides indication) {
        Scaffold(
            modifier = if (authorListVisible) Modifier else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                AppTopBar(
                    listOf("视频解析", "已保存", UiCopy.ACCOUNT)[pageIndex],
                    scrollBehavior
                )
            },
            bottomBar = { AppBottomBar(pageIndex) { pageIndex = it } },
            containerColor = palette.canvas,
            contentWindowInsets = WindowInsets.safeDrawing,
            content = { scaffoldPadding ->
                AppBackdropContent(pageBackdrop, palette.canvas, Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    authorSecUid?.let { profileId ->
                        val feedModifier = Modifier.matchParentSize()
                            .offset(x = LocalConfiguration.current.screenWidthDp.dp)
                            .alpha(0f)
                        when (authorPlatform) {
                            VideoPlatform.DOUYIN -> AuthorFeedReader(
                                secUid = profileId,
                                count = authorFeedState.posts.size,
                                sessionRevision = douyinSessionRevision,
                                modifier = feedModifier,
                                onPage = { page ->
                                    authorFeedState.accept(page)
                                    status = authorFeedState.error ?: if (authorFeedState.complete) {
                                        "主页读取完成 · ${authorFeedState.posts.size} 条公开作品"
                                    } else {
                                        "正在自动读取 · 已导入 ${authorFeedState.posts.size} 条公开作品"
                                    }
                                },
                                onStatus = { status = it }
                            )
                            VideoPlatform.BILIBILI -> BilibiliAuthorFeedReader(
                                mid = profileId,
                                count = authorFeedState.posts.size,
                                client = client,
                                modifier = feedModifier,
                                onPage = { page ->
                                    authorFeedState.accept(page)
                                    status = authorFeedState.error ?: if (authorFeedState.complete) {
                                        "哔哩哔哩主页读取完成 · ${authorFeedState.posts.size} 条视频"
                                    } else {
                                        "正在自动读取哔哩哔哩视频 · 已导入 ${authorFeedState.posts.size} 条"
                                    }
                                },
                                onStatus = { status = it }
                            )
                            else -> Unit
                        }
                    }
                val videoResultContent: @Composable () -> Unit = {
                    video?.let { info ->
                    val standaloneVariants = remember(info) {
                        val motionUrls = info.images.asSequence().flatMap { it.motionVariants.asSequence() }
                            .map { it.videoUrl }.toSet()
                        info.variants.filterNot { it.videoUrl in motionUrls }
                    }
                    var selectedVariantId by remember(info.id, standaloneVariants) {
                        mutableStateOf((standaloneVariants.firstOrNull { it.label == qualityChoices["${info.id}:video"] }
                            ?: standaloneVariants.firstOrNull())?.id)
                    }
                    val selectedVariant = standaloneVariants.firstOrNull { it.id == selectedVariantId }
                        ?: standaloneVariants.firstOrNull()
                    val showStandaloneMediaDetails = shouldShowStandaloneMediaDetails(
                        info.platform, info.images.size, standaloneVariants.isNotEmpty()
                    )
                    fun saveVideoVariant(variant: MediaVariant, displayName: String, historyTitle: String) {
                        val gif = info.platform == VideoPlatform.X && variant.animatedGif
                        scope.launch {
                            if (downloading) return@launch
                            var lastPostedPercent = 0
                            runSaveAction(
                                setBusy = { downloading = it; if (it) downloadPercent = null },
                                action = {
                                    requireWriteAccess()
                                    downloadPercent = 0
                                    status = if (gif) "正在保存 GIF…" else "正在保存视频 · ${variant.label}…"
                                    downloadRepository.download(variant, displayName, info.platform) { done, total ->
                                        progressPercentIfChanged(lastPostedPercent, done, total)?.let { percent ->
                                            lastPostedPercent = percent
                                            mainHandler.post { downloadPercent = percent }
                                        }
                                    }
                                },
                                onResult = { result -> result.fold(
                                    onSuccess = { uri ->
                                        historyStore.add(historyTitle, uri)
                                        history.clear()
                                        history.addAll(historyStore.list())
                                        downloadPercent = 100
                                        status = if (gif) "已保存 GIF 至 Pictures/VideoParser" else "已保存视频至 Movies/VideoParser · ${variant.label}"
                                    },
                                    onFailure = { error ->
                                        downloadPercent = null
                                        status = "保存失败：${error.message ?: "未知错误"}"
                                    }
                                ) }
                            )
                        }
                    }

                    AppResultSurface(standalone = authorSecUid == null) {
                        Column(
                            Modifier.padding(if (authorSecUid == null) 16.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(AppUi.spacing)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("解析结果", Modifier.weight(1f), fontSize = NexioTheme.textStyles.headline1.fontSize, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                PlatformBadge(when (info.platform) {
                                    VideoPlatform.BILIBILI -> "哔哩哔哩"
                                    VideoPlatform.DOUYIN -> "抖音 · 无水印"
                                    VideoPlatform.X -> "X"
                                    VideoPlatform.PIXIV -> "Pixiv"
                                })
                            }
                            if (authorSecUid != null) {
                                Text(status, Modifier.fillMaxWidth(), fontSize = NexioTheme.textStyles.footnote1.fontSize,
                                    color = palette.bodyText)
                                if (downloading) ProgressBar(
                                    progress = downloadPercent?.coerceIn(0, 100)?.div(100f),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (showStandaloneMediaDetails && standaloneVariants.isNotEmpty()) {
                                VideoCoverPreview(
                                    coverUrl = info.coverUrl,
                                    platform = info.platform,
                                    client = coverClient,
                                    contentDescription = info.title
                                )
                            }
                            if (info.images.isNotEmpty()) {
                                ImageGalleryPanel(
                                    info = info, client = coverClient, downloader = downloadRepository,
                                    requireWriteAccess = requireWriteAccess,
                                    qualityChoices = qualityChoices, downloading = downloading,
                                    onBusy = { downloading = it; downloadPercent = null },
                                    onStatus = { status = it },
                                    onSaved = { title, uri ->
                                        historyStore.add(title, uri)
                                        history.clear(); history.addAll(historyStore.list())
                                    }
                                )
                            }
                            if (showStandaloneMediaDetails) info.novelText?.let { novelText ->
                                val novelPreview = remember(novelText) { pixivNovelPreview(novelText) }
                                Text("正文预览", fontSize = AppUi.body, color = palette.mutedText)
                                SelectionContainer {
                                    Text(
                                        novelPreview,
                                        Modifier.fillMaxWidth(),
                                        fontSize = AppUi.body,
                                        color = palette.bodyText,
                                        maxLines = 12,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AppButton(
                                    text = if (downloading) UiCopy.SAVING else "保存 TXT",
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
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
                                    colors = ButtonDefaults.buttonColorsPrimary()
                                )
                            }
                            if (showStandaloneMediaDetails) {
                                Text(
                                    info.title,
                                    Modifier.fillMaxWidth(),
                                    fontSize = NexioTheme.textStyles.headline1.fontSize,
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
                            }
                            if (showStandaloneMediaDetails && selectedVariant != null) {
                                ResolutionSelector(
                                    variants = standaloneVariants,
                                    selected = selectedVariant,
                                    onSelected = {
                                        selectedVariantId = it.id
                                        qualityChoices["${info.id}:video"] = it.label
                                    }
                                )
                                AppButton(
                                    text = if (downloading) UiCopy.SAVING else if (selectedVariant.animatedGif) "保存 GIF" else "保存视频",
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                    onClick = {
                                        saveVideoVariant(selectedVariant, "${info.title} - ${selectedVariant.label}", info.title)
                                    },
                                    enabled = !downloading,
                                    colors = ButtonDefaults.buttonColorsPrimary()
                                )
                            } else if (showStandaloneMediaDetails && info.images.isEmpty() && info.novelText.isNullOrBlank()) {
                                Text("暂无可用清晰度", fontSize = AppUi.body, color = palette.mutedText)
                            }
                        }
                    }
                }

                    }
                    Column(
                        Modifier.fillMaxSize()
                            .widthIn(max = 620.dp)
                            .then(if (authorListVisible) Modifier else Modifier
                                .scrollEdge(screenScrollState, scrollBehavior).verticalScroll(screenScrollState))
                            .padding(scaffoldPadding).consumeWindowInsets(scaffoldPadding)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                if (pageIndex == 2) SectionCard { AppHeader() }

                if (pageIndex == 2) Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                    val loginPlatforms = remember { listOf(LoginPlatform.DOUYIN, LoginPlatform.PIXIV, LoginPlatform.BILIBILI) }
                    val selectedLoggedIn = when (loginPlatform) {
                        LoginPlatform.BILIBILI -> biliLoggedIn
                        LoginPlatform.DOUYIN -> douyinLoggedIn
                        LoginPlatform.PIXIV -> pixivSessionCookie != null
                    }
                    val selectedChecking = when (loginPlatform) {
                        LoginPlatform.BILIBILI -> loginVerifying || accountStatus == UiCopy.LOGIN_CHECKING
                        LoginPlatform.DOUYIN -> false
                        LoginPlatform.PIXIV -> pixivSessionChecking
                    }
                    val selectedStatus = when {
                        selectedChecking -> "检查中"
                        loginPlatform == LoginPlatform.BILIBILI && accountStatus == UiCopy.SESSION_UNVERIFIED -> UiCopy.SESSION_UNVERIFIED
                        selectedLoggedIn -> "已登录"
                        else -> UiCopy.NOT_LOGGED_IN
                    }
                    val selectedMessage = when (loginPlatform) {
                        LoginPlatform.BILIBILI -> loginMessage
                        LoginPlatform.DOUYIN -> douyinLoginMessage
                        LoginPlatform.PIXIV -> pixivLoginMessage
                    }
                    AppAccountManager(
                        status = selectedStatus,
                        platforms = loginPlatforms.map(LoginPlatform::label),
                        selectedIndex = loginPlatforms.indexOf(loginPlatform).coerceAtLeast(0),
                        onPlatformSelected = { index -> loginPlatforms.getOrNull(index)?.let { loginPlatform = it } }
                    ) {
                        Text(
                            selectedMessage,
                            Modifier.fillMaxWidth(),
                            fontSize = NexioTheme.textStyles.footnote1.fontSize,
                            color = palette.mutedText
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                text = if (selectedLoggedIn) UiCopy.RELOGIN else UiCopy.LOGIN,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                onClick = {
                                    when (loginPlatform) {
                                        LoginPlatform.BILIBILI -> {
                                            loginMessage = "请在哔哩哔哩官方页面完成账号密码登录。"
                                            loginOpen = true
                                        }
                                        LoginPlatform.DOUYIN -> {
                                            douyinLoginMessage = "正在打开抖音官方登录页…"
                                            douyinLoginOpen = true
                                        }
                                        LoginPlatform.PIXIV -> {
                                            pixivLoginMessage = "请在 Pixiv 官方页面登录后，点击“确认登录”。"
                                            pixivLoginOpen = true
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColorsPrimary()
                            )
                            AppButton(
                                text = UiCopy.LOGOUT,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                onClick = {
                                    when (loginPlatform) {
                                        LoginPlatform.BILIBILI -> scope.launch {
                                            withContext(Dispatchers.IO) { bilibiliSession.clear() }
                                            biliLoggedIn = false
                                            accountStatus = UiCopy.NOT_LOGGED_IN
                                            loginMessage = UiCopy.SESSION_REMOVED
                                        }
                                        LoginPlatform.DOUYIN -> clearWebCookiesForOrigins(
                                            CookieManager.getInstance(), DOUYIN_COOKIE_ORIGINS
                                        ) {
                                            douyinLoggedIn = false
                                            douyinLoginMessage = UiCopy.SESSION_REMOVED
                                            douyinSessionRevision++
                                        }
                                        LoginPlatform.PIXIV -> scope.launch {
                                            withContext(Dispatchers.IO) { pixivSessionStore.clear() }
                                            clearWebCookiesForOrigins(CookieManager.getInstance(), PIXIV_COOKIE_ORIGINS)
                                            pixivSessionCookie = null
                                            pixivLoginMessage = UiCopy.SESSION_REMOVED
                                        }
                                    }
                                },
                                enabled = selectedLoggedIn && !selectedChecking && !busy && !downloading
                            )
                        }
                    }
                }

                if (pageIndex == 0) SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("分享链接", fontSize = NexioTheme.textStyles.headline1.fontSize, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                                Text("支持视频、图文、小说及作者主页", fontSize = NexioTheme.textStyles.footnote1.fontSize, color = palette.mutedText)
                            }
                        }
                        AppTextField(
                            value = link,
                            onValueChange = { link = it },
                            label = "粘贴链接或分享文案"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                text = if (busy) UiCopy.PARSING else UiCopy.PARSE,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        video = null
                                        authorSecUid = null
                                        authorPlatform = null
                                        detailOpen = false
                                        qualityChoices.clear()
                                        status = "正在解析分享内容…"
                                        var parsingPixiv = false
                                        val result = try {
                                            VideoLink.parse(link).fold(
                                                onSuccess = { parsed ->
                                                    parsingPixiv = parsed.platform == VideoPlatform.PIXIV
                                                    parseMediaLink(parsed)
                                                },
                                                onFailure = { ParseResult.Failure(ParseFailure.INVALID_LINK) }
                                            )
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            ParseResult.Failure(ParseFailure.NETWORK)
                                        } finally {
                                            busy = false
                                        }
                                        when (result) {
                                            is ParseResult.Profile -> {
                                                authorPlatform = result.platform
                                                authorSecUid = result.id
                                                status = "已识别${if (result.platform == VideoPlatform.BILIBILI) "哔哩哔哩" else "抖音"}主页，正在自动读取公开视频…"
                                            }
                                            is ParseResult.Success -> {
                                                video = result.video
                                                status = if (result.video.images.isEmpty() && result.video.variants.isNotEmpty() && result.video.variants.all { it.animatedGif }) {
                                                    "解析完成 · GIF 动图"
                                                } else if (result.video.images.isNotEmpty() && result.video.variants.isNotEmpty()) {
                                                    "解析完成 · ${result.video.images.size} 张图片 · ${result.video.variants.size} 个视频选项"
                                                } else if (result.video.images.isNotEmpty()) {
                                                    "解析完成 · ${result.video.images.size} 张图片"
                                                } else if (result.video.novelText != null) {
                                                    "解析完成 · 小说可保存为 TXT"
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
                                                    loginPlatform = LoginPlatform.PIXIV
                                                    pageIndex = 2
                                                    screenScrollState.animateScrollTo(0)
                                                }
                                            }
                                        }
                                    }
                                },
                                enabled = !busy && !downloading && link.isNotBlank(),
                                colors = ButtonDefaults.buttonColorsPrimary()
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppButton(
                                    text = "粘贴",
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    onClick = { clipboard.getText()?.text?.let { link = it.trim() } }
                                )
                                AppButton(
                                    text = "清空",
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    onClick = {
                                        link = ""
                                        video = null
                                        authorSecUid = null
                                        authorPlatform = null
                                        detailOpen = false
                                        qualityChoices.clear()
                                        if (!downloading) downloadPercent = null
                                        status = UiCopy.WAITING
                                    },
                                    enabled = !busy && !downloading
                                )
                            }
                        }
                    }
                }

                if (pageIndex == 0) SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!authorListVisible) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusBadge(
                                text = when {
                                    busy -> "解析中"
                                    downloading -> "保存中"
                                    video != null -> "可保存"
                                    else -> "待解析"
                                },
                                busy = busy || downloading
                            )
                            Text("解析与保存", fontSize = AppUi.body, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                        }
                        Text(status, Modifier.fillMaxWidth(), fontSize = AppUi.body, color = palette.bodyText, maxLines = if (authorListVisible) 2 else 3, overflow = TextOverflow.Ellipsis)
                        when {
                            busy -> ProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                            downloadPercent != null -> {
                                val percent = downloadPercent!!.coerceIn(0, 100)
                                ProgressBar(progress = percent / 100f, modifier = Modifier.fillMaxWidth())
                                Text("保存进度 · $percent%", fontSize = NexioTheme.textStyles.footnote2.fontSize, color = palette.mutedText)
                            }
                        }
                    }
                }

                if (pageIndex == 0 && authorSecUid != null && !detailOpen) {
                    val profileId = authorSecUid!!
                    val parseProfilePost: suspend (VideoLink) -> ParseResult = ::parseMediaLink
                    AuthorBatchPanel(
                        modifier = Modifier.weight(1f),
                        gridState = authorGridState,
                        profileId = profileId,
                        platform = authorPlatform ?: VideoPlatform.DOUYIN,
                        feedState = authorFeedState,
                        scope = scope, requireWriteAccess = requireWriteAccess,
                        coverClient = coverClient,
                        parsePost = parseProfilePost,
                        downloader = downloadRepository,
                        qualityChoices = qualityChoices,
                        enabled = !busy && !downloading,
                        onBusy = { downloading = it; downloadPercent = null },
                        onStatus = { status = it },
                        onSaved = { title, uri ->
                            historyStore.add(title, uri)
                            history.clear(); history.addAll(historyStore.list())
                        },
                        onOpen = { post ->
                            scope.launch {
                                busy = true
                                video = null
                                status = "正在读取作品详情…"
                                try {
                                    val parsed = VideoLink.parse(post.url).getOrThrow()
                                    when (val result = parseProfilePost(parsed)) {
                                        is ParseResult.Success -> {
                                            video = result.video
                                            detailOpen = true
                                            status = "详情已就绪"
                                            screenScrollState.animateScrollTo(0)
                                        }
                                        is ParseResult.Failure -> status = failureText(result.reason)
                                        is ParseResult.Profile -> status = "当前链接不是单条作品"
                                    }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    status = "作品详情读取失败，请重试"
                                } finally { busy = false }
                            }
                        }
                    )
                }
                if (pageIndex == 0 && authorSecUid == null && video != null) videoResultContent()
                if (pageIndex == 0 && authorSecUid != null && detailOpen && video != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppBackButton(onClick = { detailOpen = false; video = null }, tint = palette.mainText)
                        Text("返回作者作品", fontSize = AppUi.body, color = palette.mainText)
                    }
                    videoResultContent()
                }
                if (pageIndex == 1) SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("保存记录", Modifier.weight(1f), fontSize = NexioTheme.textStyles.headline1.fontSize, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                            AppTextButton("全部删除", enabled = history.isNotEmpty(), onClick = {
                                historyStore.clear()
                                history.clear()
                            })
                        }
                        if (history.isEmpty()) {
                            Text("暂无保存记录。保存后可在此查看，移除记录不删除文件。", fontSize = NexioTheme.textStyles.footnote1.fontSize, color = palette.mutedText)
                        } else {
                            Text("仅删除保存记录，已保存文件保留。", fontSize = NexioTheme.textStyles.footnote1.fontSize, color = palette.mutedText)
                            history.forEach { record ->
                                HistoryItem(record) {
                                    historyStore.remove(record.id)
                                    history.remove(record)
                                }
                            }
                        }
                    }
                }

                if (pageIndex == 2) SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("支持范围", fontSize = AppUi.body, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                        Text(
                            "支持抖音、哔哩哔哩和 X 视频，以及抖音、X、Pixiv 图文与 Pixiv 小说。需登录或年龄确认的内容请在官方页面完成验证；付费解锁、DRM、直播和私密内容不支持。",
                            Modifier.fillMaxWidth(),
                            fontSize = NexioTheme.textStyles.footnote1.fontSize,
                            color = palette.mutedText
                        )
                    }
                }
                if (!authorListVisible) Spacer(Modifier.height(6.dp))
            }
                    if (!authorListVisible && showPageTop) AppScrollToTopButton(
                        onClick = { scope.launch { screenScrollState.animateScrollTo(0); scrollBehavior.expand() } },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(scaffoldPadding)
                            .padding(end = 20.dp, bottom = 12.dp)
                    )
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
                            val check = withContext(Dispatchers.IO) { BilibiliSessionStore.checkSession(cookie, client) }
                            val saved = check == SessionCheck.VALID && withContext(Dispatchers.IO) {
                                runCatching { bilibiliSession.saveVerified(cookie) }.getOrDefault(false)
                            }
                            loginVerifying = false
                            if (saved) {
                                biliLoggedIn = true
                                accountStatus = UiCopy.SESSION_SAVED
                                loginMessage = UiCopy.SESSION_SAVED_HELP
                                loginOpen = false
                            } else {
                                loginMessage = when (check) {
                                    SessionCheck.VALID -> "无法保存登录会话，请重试。"
                                    SessionCheck.EXPIRED -> "未检测到有效会话，请在官方页面完成登录后重试。"
                                    SessionCheck.UNAVAILABLE -> "暂时无法验证，请检查网络后点击刷新。"
                                }
                            }
                        }
                    }
                },
                onRefreshMessage = { loginMessage = it },
                onClose = { loginOpen = false }
            )
        }
        if (douyinLoginOpen) {
            DouyinLoginDialog(
                message = douyinLoginMessage,
                onMessage = { douyinLoginMessage = it },
                onClose = {
                    douyinLoggedIn = isDouyinSession(CookieManager.getInstance().getCookie(DOUYIN_HOME))
                    douyinSessionRevision++
                    douyinLoginOpen = false
                }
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
        mutableStateOf("请在 Pixiv 官方页面完成登录或年龄确认，然后点击“确认登录”。")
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
            message = "未读取到登录会话，请完成官方登录后再点“确认登录”。"
            onMessage(message)
        } else if (!sessionSubmitting) {
            sessionSubmitting = true
            onSessionSubmitted(confirmedCookie) { saved ->
                sessionSubmitting = false
                if (!saved) {
                    message = "登录会话保存失败，请重试。"
                    onMessage(message)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { page ->
                page.stopLoading()
                page.clearCache(true)
                page.destroy()
            }
            cookieManager.flush()
        }
    }

    AppDialog(onDismissRequest = onClose, dismissible = false, useGlassBackdrop = false, useNativeTouchWindow = true) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Pixiv 官方登录", Modifier.weight(1f), fontSize = NexioTheme.textStyles.headline1.fontSize, fontWeight = FontWeight.SemiBold, color = palette.mainText)
                AppCloseButton(onClose)
            }
            Text(
                message,
                Modifier.fillMaxWidth(),
                fontSize = NexioTheme.textStyles.footnote1.fontSize,
                color = palette.mutedText,
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clip(ContinuousRoundedRectangle(10.dp)),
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
                "完成登录后点击“确认登录”。会话在本机加密保存，仅用于 Pixiv。",
                Modifier.fillMaxWidth(),
                fontSize = NexioTheme.textStyles.footnote2.fontSize,
                color = palette.mutedText
            )
            AppActionRow {
                AppButton(
                    text = if (sessionSubmitting) UiCopy.SAVING else UiCopy.CONFIRM_LOGIN,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = ::captureSession,
                    enabled = !sessionSubmitting,
                    colors = ButtonDefaults.buttonColorsPrimary()
                )
                AppButton(
                    text = "关闭",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = onClose
                )
            }
        }
    }
}

@Composable
@SuppressLint("SetJavaScriptEnabled")
private fun DouyinLoginDialog(
    message: String,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalAppPalette.current
    val cookieManager = remember { CookieManager.getInstance() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    fun closePopup() {
        val popup = popupWebView ?: return
        popupWebView = null
        (popup.parent as? ViewGroup)?.removeView(popup)
        popup.stopLoading()
        popup.destroy()
    }
    val close = {
        closePopup()
        cookieManager.flush()
        onMessage("抖音官方登录页已关闭；作者主页读取会沿用当前 WebView 会话。")
        onClose()
    }
    DisposableEffect(Unit) {
        onDispose {
            closePopup()
            webView?.let { page ->
                (page.parent as? ViewGroup)?.removeView(page)
                page.stopLoading()
                page.clearCache(true)
                page.destroy()
            }
            cookieManager.flush()
        }
    }

    AppDialog(
        onDismissRequest = close,
        useGlassBackdrop = false,
        useNativeTouchWindow = true
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("抖音官方登录", Modifier.weight(1f), fontSize = NexioTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.SemiBold, color = palette.mainText)
                AppCloseButton(close)
            }
            Text(message, Modifier.fillMaxWidth(), fontSize = NexioTheme.textStyles.footnote1.fontSize,
                color = palette.mutedText, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f).clip(ContinuousRoundedRectangle(10.dp))
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { viewContext ->
                    val chromeVersion = Regex("Chrome/[^ ]+")
                        .find(WebSettings.getDefaultUserAgent(viewContext))?.value ?: "Chrome/131.0.0.0"
                    val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                        "AppleWebKit/537.36 (KHTML, like Gecko) $chromeVersion Safari/537.36"
                    fun newLoginWebView(): WebView = WebView(viewContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = userAgent
                        settings.setSupportZoom(false)
                        settings.builtInZoomControls = false
                        settings.displayZoomControls = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(true)
                        settings.javaScriptCanOpenWindowsAutomatically = false
                    }
                    val container = LoginWebViewport(viewContext)
                    val mainPage = newLoginWebView().apply {
                        webView = this
                        cookieManager.setAcceptCookie(true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame) return false
                                val uri = request.url
                                return uri.scheme != "https" || !isDouyinHost(uri.host)
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: android.os.Message
                            ): Boolean {
                                if (!shouldCreateDouyinLoginPopup(isUserGesture, Uri.parse(view.url).host)) return false
                                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                                closePopup()
                                val popup = newLoginWebView().apply {
                                    settings.setSupportMultipleWindows(false)
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            val uri = url?.let(Uri::parse) ?: return
                                            if (uri.scheme != "https" || !isDouyinHost(uri.host)) {
                                                if (uri.scheme == "about") return
                                                onMessage("已阻止离开抖音官方登录域名的跳转。")
                                                view.stopLoading()
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                            if (!request.isForMainFrame) return false
                                            val uri = request.url
                                            val allowed = uri.scheme == "https" && isDouyinHost(uri.host)
                                            if (!allowed) onMessage("已阻止离开抖音官方登录域名的跳转。")
                                            return !allowed
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onCloseWindow(window: WebView) {
                                            if (popupWebView === window) closePopup()
                                        }
                                    }
                                }
                                popupWebView = popup
                                container.addView(
                                    popup,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                                popup.bringToFront()
                                transport.webView = popup
                                resultMsg.sendToTarget()
                                return true
                            }

                        }
                    }
                    container.addView(
                        mainPage,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    mainPage.loadUrl(DOUYIN_LOGIN_URL)
                    container
                },
                    update = {}
                )
            }
            AppActionRow {
                AppButton(
                    text = "刷新",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = { closePopup(); webView?.loadUrl(DOUYIN_LOGIN_URL) }
                )
                AppButton(
                    text = "关闭",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = close
                )
            }
        }
    }
}
private val LoginPlatform.label: String
    get() = when (this) {
        LoginPlatform.BILIBILI -> "哔哩哔哩"
        LoginPlatform.DOUYIN -> "抖音"
        LoginPlatform.PIXIV -> "Pixiv"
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

private fun isDouyinHost(host: String?): Boolean = host?.lowercase()?.let {
    it == "douyin.com" || it.endsWith(".douyin.com") ||
        it == "iesdouyin.com" || it.endsWith(".iesdouyin.com")
} == true

internal fun shouldCreateDouyinLoginPopup(isUserGesture: Boolean, sourceHost: String?): Boolean =
    isUserGesture && isDouyinHost(sourceHost)

private const val DOUYIN_HOME = "https://www.douyin.com/"
private const val DOUYIN_LOGIN_URL = DOUYIN_HOME
private val DOUYIN_COOKIE_ORIGINS = listOf(
    DOUYIN_HOME,
    "https://passport.douyin.com/",
    "https://www.iesdouyin.com/"
)

private const val PIXIV_HOME = "https://www.pixiv.net/"
private const val PIXIV_ACCOUNT_ORIGIN = "https://accounts.pixiv.net/"
private val PIXIV_COOKIE_ORIGINS = listOf(PIXIV_HOME, PIXIV_ACCOUNT_ORIGIN)
private const val PIXIV_LOGIN_URL = "https://accounts.pixiv.net/login?return_to=https%3A%2F%2Fwww.pixiv.net%2F"
private val BILIBILI_COOKIE_ORIGINS = listOf(
    "https://passport.bilibili.com/",
    "https://www.bilibili.com/",
    "https://space.bilibili.com/"
)

private fun isDouyinSession(cookieHeader: String?): Boolean = cookieHeader.orEmpty()
    .split(';')
    .map { it.substringBefore('=').trim().lowercase() }
    .any { it == "sessionid" || it == "sessionid_ss" || it == "sid_guard" }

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
                page.clearCache(true)
                page.destroy()
            }
            clearWebCookiesForOrigins(cookieManager, BILIBILI_COOKIE_ORIGINS)
        }
    }

    AppDialog(
        onDismissRequest = onClose,
        useGlassBackdrop = false,
        useNativeTouchWindow = true
    ) {
        Column(
        Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "哔哩哔哩官方登录",
                    Modifier.weight(1f),
                    fontSize = NexioTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.mainText
                )
                AppCloseButton(onClose)
            }
            Text(
                message,
                Modifier.fillMaxWidth(),
                fontSize = NexioTheme.textStyles.footnote1.fontSize,
                color = palette.mutedText,
            )
            if (verifying) ProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clip(ContinuousRoundedRectangle(10.dp)),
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
            AppActionRow {
                AppButton(
                    text = "刷新",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = {
                        candidateSent = false
                        passwordLoginAttempted = false
                        onRefreshMessage("正在重新打开官方账号密码登录页…")
                        webView?.loadUrl(BILIBILI_LOGIN_URL)
                    },
                    enabled = !verifying
                )
                AppButton(
                    text = "关闭",
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    onClick = onClose
                )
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
            Text("视频解析", fontSize = NexioTheme.textStyles.title2.fontSize, fontWeight = FontWeight.Bold, color = palette.mainText)
            Text("解析分享内容，选择清晰度并保存", fontSize = NexioTheme.textStyles.footnote1.fontSize, color = palette.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp), content = content)
}

@Composable
private fun InfoField(label: String, value: String, selectable: Boolean = false) {
    val palette = LocalAppPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = NexioTheme.textStyles.footnote2.fontSize, fontWeight = FontWeight.Medium, color = palette.mutedText)
        if (selectable) {
            SelectionContainer {
                Text(value, Modifier.fillMaxWidth(), fontSize = AppUi.body, color = palette.bodyText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text(value, Modifier.fillMaxWidth(), fontSize = AppUi.body, color = palette.bodyText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun ResolutionSelector(
    variants: List<MediaVariant>,
    selected: MediaVariant,
    onSelected: (MediaVariant) -> Unit
) {
    val selectedIndex = variants.indexOfFirst { it.id == selected.id }.coerceAtLeast(0)
    AppChoiceSelector(
        title = "选择清晰度",
        items = variants.map(MediaVariant::label),
        selectedIndex = selectedIndex,
        onSelected = { index -> variants.getOrNull(index)?.let(onSelected) }
    )
}

@Composable
private fun HistoryItem(record: DownloadRecord, onRemove: () -> Unit) {
    val palette = LocalAppPalette.current
    val locales = LocalConfiguration.current.locales
    val completedAt = remember(record.completedAt, locales) {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", locales[0]).format(java.util.Date(record.completedAt))
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ContinuousRoundedRectangle(13.dp),
        color = palette.subtleSurface,
        shadowElevation = 0.dp
    ) {
        Row(
            Modifier.padding(11.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Surface(
                modifier = Modifier.padding(top = 1.dp).size(30.dp),
                shape = ContinuousRoundedRectangle(9.dp),
                color = palette.accentSurface,
                shadowElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = NexioIcons.Basic.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = palette.accent
                    )
                }
            }
            Column(Modifier.weight(1f).padding(top = 1.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(record.title, fontSize = NexioTheme.textStyles.footnote1.fontSize, color = palette.bodyText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "$completedAt · 已保存",
                    fontSize = NexioTheme.textStyles.footnote2.fontSize,
                    color = palette.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppTextButton(text = "移除", onClick = onRemove)
        }
    }
}

@Composable
private fun PlatformBadge(text: String) {
    val palette = LocalAppPalette.current
    Surface(shape = ContinuousRoundedRectangle(9.dp), color = palette.accentSurface, shadowElevation = 0.dp) {
        Text(text, Modifier.padding(horizontal = 9.dp, vertical = 6.dp), fontSize = NexioTheme.textStyles.footnote2.fontSize,
            color = palette.accent, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatusBadge(text: String, busy: Boolean) {
    val palette = LocalAppPalette.current
    val background = if (busy) palette.busySurface else palette.accentSurface
    val foreground = if (busy) palette.busyText else palette.accent
    Surface(shape = ContinuousRoundedRectangle(8.dp), color = background, shadowElevation = 0.dp) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = NexioTheme.textStyles.footnote2.fontSize,
            color = foreground, fontWeight = FontWeight.SemiBold)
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
