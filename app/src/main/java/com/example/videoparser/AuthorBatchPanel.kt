package com.example.videoparser

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.videoparser.download.MediaDownloadRepository
import com.example.videoparser.download.selectedAuthorPosts
import com.example.videoparser.download.runAuthorBatch
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.*
import com.example.videoparser.parser.douyin.AuthorFeedAccumulator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import com.haooz.nexioui.text.NexioText as Text

@Stable
internal class AuthorFeedUiState {
    private val accumulator = AuthorFeedAccumulator()
    val selected = mutableStateMapOf<String, Boolean>()
    val failures = mutableStateMapOf<String, String>()
    var savingJob by mutableStateOf<Job?>(null)

    var posts by mutableStateOf(emptyList<AuthorPost>())
        private set
    var complete by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun accept(page: AuthorPage) {
        error = null
        try {
            if (accumulator.accept(page)) posts = accumulator.snapshot()
            complete = accumulator.complete
        } catch (failure: IllegalStateException) {
            posts = accumulator.snapshot()
            error = failure.message ?: "已达到作品数量上限"
        }
    }
}

@Composable
internal fun AuthorBatchPanel(
    profileId: String, platform: VideoPlatform, feedState: AuthorFeedUiState, coverClient: OkHttpClient,
    scope: CoroutineScope, requireWriteAccess: suspend () -> Unit,
    parsePost: suspend (VideoLink) -> ParseResult,
    downloader: MediaDownloadRepository, qualityChoices: Map<String, String>, enabled: Boolean,
    onBusy: (Boolean) -> Unit, onStatus: (String) -> Unit,
    onSaved: (String, Uri) -> Unit, onOpen: (AuthorPost) -> Unit,
    gridState: LazyGridState, modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    val posts = feedState.posts
    val complete = feedState.complete
    val selected = feedState.selected
    val failures = feedState.failures
    val platformName = when (platform) {
        VideoPlatform.BILIBILI -> "哔哩哔哩"
        VideoPlatform.DOUYIN -> "抖音"
        VideoPlatform.X -> "X"
        VideoPlatform.PIXIV -> "Pixiv"
    }
    val selectedCount = selected.count { it.value }
    val startBatchSave: () -> Unit = start@{
        if (!enabled || feedState.savingJob?.isActive == true || selectedCount == 0) return@start
        val queue = selectedAuthorPosts(posts, selected.filterValues { it }.keys)
        val choices = qualityChoices.toMap()
        failures.clear()
        onStatus("批量开始 · 已选择 ${queue.size} 条作品")
        onBusy(true)
        feedState.savingJob = scope.launch {
            try {
                requireWriteAccess()
                val result = runAuthorBatch(queue, choices,
                    resolve = { post ->
                        val link = VideoLink.parse(post.url).getOrThrow()
                        (parsePost(link) as? ParseResult.Success)?.video
                    },
                    save = { info, item ->
                        when {
                            item.image != null && item.variant != null -> downloader.downloadMotionPhoto(item.image, item.variant, item.title, info.platform)
                            item.image != null -> downloader.downloadImage(item.image, item.title)
                            item.variant != null -> downloader.download(item.variant, item.title, info.platform)
                            else -> Result.failure(IllegalStateException("没有可保存媒体"))
                        }.map { it.toString() }
                    },
                    onStatus = onStatus,
                    onSaved = { title, uri -> onSaved(title, Uri.parse(uri)) },
                    onCompleted = { selected.remove(it) }
                )
                failures.putAll(result.failures)
                val failedNames = queue.filter { it.id in result.failures }
                    .joinToString("、") { it.title.take(12) }
                onStatus("批量完成 · 作品 ${result.completed.size}/${queue.size} 条 · 媒体 ${result.savedCount} 项 · 失败 ${result.failures.size} 条${if (failedNames.isBlank()) "" else "：$failedNames"}")
            } catch (cancelled: CancellationException) {
                onStatus("已停止批量保存，已完成的文件保留。")
                throw cancelled
            } catch (error: Exception) {
                onStatus("批量保存失败：${error.message ?: "未知错误"}，已完成的文件保留。")
            } finally { feedState.savingJob = null; onBusy(false) }
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MediaCollectionHeader(
            title = "${posts.size} 条作品",
            summary = posts.firstOrNull()?.author?.takeIf { it.isNotBlank() } ?: platformName,
            loadStatus = if (complete) "已全部加载" else "读取中…",
            details = "主页 ID：$profileId",
            saveText = "保存所选 ($selectedCount)", canSave = selectedCount > 0,
            enabled = enabled, selectedCount = selectedCount, saving = feedState.savingJob?.isActive == true,
            onSave = startBatchSave, onStop = { feedState.savingJob?.cancel() },
            onSelectAll = { posts.forEach { selected[it.id] = true } },
            onClearSelection = { selected.clear() }
        )
        if (posts.isNotEmpty()) {
            MediaCollectionGrid(posts, key = { it.id }, state = gridState,
                modifier = Modifier.weight(1f)) { post ->
                MediaCoverCard(
                    url = post.coverUrl, platform = platform, client = coverClient,
                    title = post.title, subtitle = post.kind, enabled = enabled,
                    selected = selected[post.id] == true,
                    onToggle = { selected[post.id] = selected[post.id] != true },
                    onOpen = { onOpen(post) },
                    modifier = Modifier.fillMaxWidth(), failure = failures[post.id]
                )
            }
        } else {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("正在读取公开作品\n如需验证，请先在账号页登录 $platformName", fontSize = AppUi.body,
                    color = palette.mutedText)
            }
        }
        Text(
            "点击封面查看详情 · 默认最高画质 · 实况存为 JPG",
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            fontSize = AppUi.caption,
            color = palette.mutedText
        )
    }
}

