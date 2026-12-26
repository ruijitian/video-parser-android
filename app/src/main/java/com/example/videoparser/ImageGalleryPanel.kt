package com.example.videoparser

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoparser.download.MediaDownloadRepository
import com.example.videoparser.download.runImageSaveBatch
import com.example.videoparser.download.runSaveAction
import com.example.videoparser.model.MediaVariant
import com.example.videoparser.model.VideoInfo
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.progressbar.ProgressBar
import com.haooz.nexioui.text.NexioText as Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@Composable
internal fun ImageGalleryPanel(
    info: VideoInfo, client: OkHttpClient, downloader: MediaDownloadRepository,
    requireWriteAccess: suspend () -> Unit,
    qualityChoices: MutableMap<String, String>, downloading: Boolean,
    onBusy: (Boolean) -> Unit, onStatus: (String) -> Unit,
    onSaved: (String, Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val handler = remember { Handler(Looper.getMainLooper()) }
    var job by remember(info.id) { mutableStateOf<Job?>(null) }
    var opened by remember(info.id) { mutableStateOf<Int?>(if (info.images.size == 1) 0 else null) }
    val selected = remember(info.id) { mutableStateMapOf<Int, Boolean>() }
    val failures = remember(info.id) { mutableStateMapOf<Int, String>() }
    var feedback by remember(info.id) { mutableStateOf<String?>(null) }
    var percent by remember(info.id) { mutableStateOf<Int?>(null) }
    val enabled = !downloading
    val allIndices = info.images.indices.toList()
    fun motion(index: Int): MediaVariant? {
        val image = info.images[index]
        return image.motionVariants.firstOrNull { it.label == qualityChoices["${info.id}:image:${image.id}"] }
            ?: image.motionVariants.firstOrNull()
    }
    fun report(message: String) { feedback = message; onStatus(message) }
    fun save(indices: List<Int>, coverOnly: Boolean = false) {
        if (downloading || job?.isActive == true || indices.isEmpty()) return
        val queue = indices.distinct()
        val variants = queue.associateWith { if (coverOnly) null else motion(it) }
        val titles = queue.associateWith {
            "${info.title} - ${if (variants[it] != null) "实况照片" else "图片"} ${it + 1}"
        }
        queue.forEach { failures.remove(it) }
        job = scope.launch {
            try {
                runSaveAction(
                    setBusy = onBusy,
                    action = {
                        requireWriteAccess()
                        Result.success(runImageSaveBatch(queue,
                            save = { index ->
                                val image = info.images[index]
                                val variant = variants[index]
                                var previous = -1
                                val progress: (Long, Long) -> Unit = { done, total ->
                                    val next = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else null
                                    if (next != previous) {
                                        previous = next ?: -1
                                        handler.post { percent = next }
                                    }
                                }
                                if (variant != null) downloader.downloadMotionPhoto(image, variant, titles.getValue(index), info.platform, progress)
                                else downloader.downloadImage(image, titles.getValue(index), progress)
                            },
                            onSaved = { index, uri ->
                                onSaved(titles.getValue(index), uri)
                                selected.remove(index)
                            },
                            onProgress = { position, total ->
                                percent = null
                                report("正在保存 ${position + 1}/$total · 第 ${queue[position] + 1} 张${if (variants[queue[position]] != null) "实况 JPG" else "图片"}")
                            }))
                    },
                    onResult = { result -> result.fold(
                        onSuccess = { summary ->
                            failures.putAll(summary.failures)
                            percent = if (summary.failures.isEmpty()) 100 else null
                            report(if (summary.failures.isEmpty()) "已保存 ${summary.saved} 项至 Pictures/VideoParser"
                                else "已保存 ${summary.saved}/${queue.size} 项 · " + summary.failures.entries.joinToString("；") { "第 ${it.key + 1} 张：${it.value}" })
                        },
                        onFailure = { percent = null; report("保存失败：${it.message ?: "未知错误"}") }
                    ) }
                )
            } catch (cancelled: CancellationException) {
                percent = null
                report("已停止保存，已完成的文件保留。")
                throw cancelled
            }
        }
    }
    BackHandler(enabled = opened != null && info.images.size > 1 && !downloading) { opened = null }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        feedback?.let { Text(it, Modifier.fillMaxWidth(), fontSize = AppUi.caption, color = palette.bodyText,
            maxLines = 3, overflow = TextOverflow.Ellipsis) }
        if (job?.isActive == true) ProgressBar(progress = percent?.div(100f), modifier = Modifier.fillMaxWidth())
        val index = opened
        if (index != null) {
            val image = info.images[index]
            val variant = motion(index)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (info.images.size > 1) AppBackButton(onClick = { if (enabled) opened = null }, tint = palette.mainText)
                    Text("第 ${index + 1}/${info.images.size} 张${if (variant != null) " · 实况" else " · 图片"}", fontSize = AppUi.body, color = palette.mainText)
                    if (job?.isActive == true) AppTextButton("停止保存", onClick = { job?.cancel() })
                }
                VideoCoverPreview(image.previewUrl ?: image.url, info.platform, client, "第 ${index + 1} 张",
                    aspect = if (image.width > 0 && image.height > 0) (image.width.toFloat() / image.height).coerceIn(0.5f, 2f) else 3f / 4f)
                if (image.width > 0 && image.height > 0) Text("${image.width}×${image.height}", fontSize = AppUi.caption, color = palette.mutedText)
                if (variant != null) {
                    Text("实况 JPG · ${variant.label}", fontSize = AppUi.caption, color = palette.mutedText)
                    if (image.motionVariants.size > 1 && enabled) ResolutionSelector(image.motionVariants, variant) {
                        qualityChoices["${info.id}:image:${image.id}"] = it.label
                    }
                    AppButton(if (downloading) UiCopy.SAVING else "保存实况 JPG", onClick = { save(listOf(index)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), enabled = enabled,
                        colors = ButtonDefaults.buttonColorsPrimary())
                }
                AppButton(if (downloading) UiCopy.SAVING else if (variant != null) "保存静态封面" else "保存图片",
                    onClick = { save(listOf(index), coverOnly = true) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), enabled = enabled,
                    colors = if (variant == null) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors())
                failures[index]?.let { Text(it, fontSize = AppUi.caption, color = palette.mutedText) }
            }
        } else {
            val selection = selected.filterValues { it }.keys.sorted()
            MediaCollectionHeader(
                title = "${info.images.size} 项内容",
                summary = info.title,
                author = "作者：${info.author.ifBlank { "未知作者" }}",
                loadStatus = "已全部加载",
                details = "作品编号：${info.id}",
                saveText = if (selection.isEmpty()) "保存全部 (${info.images.size})" else "保存所选 (${selection.size})",
                canSave = info.images.isNotEmpty(), enabled = enabled, selectedCount = selection.size,
                saving = job?.isActive == true, onSave = { save(selection.ifEmpty { allIndices }) },
                onStop = { job?.cancel() }, onSelectAll = { allIndices.forEach { selected[it] = true } },
                onClearSelection = { selected.clear() }
            )
            val grid: @Composable (Modifier) -> Unit = { gridModifier ->
                MediaCollectionGrid(allIndices, key = { it }, modifier = gridModifier) { item ->
                    val image = info.images[item]
                    MediaCoverCard(image.previewUrl ?: image.url, info.platform, client,
                        "第 ${item + 1} 张 · ${info.title}", if (image.motionVariants.isEmpty()) "图片" else "实况 JPG",
                        enabled, selected[item] == true,
                        onToggle = { selected[item] = selected[item] != true }, onOpen = { opened = item },
                        modifier = Modifier.fillMaxWidth(), failure = failures[item])
                }
            }
            // Bound the embedded grid inside the scrolling page using its actual available width.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cellWidth = ((maxWidth - 8.dp) / 2).value
                val rows = ((info.images.size + 1) / 2).coerceAtMost(3)
                grid(Modifier.height((rows * cellWidth * 4f / 3f + (rows - 1) * 10 + 8).dp))
            }
            Text("点击封面查看详情 · 默认最高画质 · 实况存为 JPG",
                Modifier.fillMaxWidth().padding(bottom = 4.dp), fontSize = AppUi.caption, color = palette.mutedText)
        }
    }
}
