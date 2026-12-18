package com.example.videoparser.download

import com.example.videoparser.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class BatchMedia(val title: String, val variant: MediaVariant? = null, val image: MediaImage? = null)
internal data class AuthorBatchResult(val completed: Set<String>, val failures: Map<String, String>, val savedCount: Int)

/** Snapshot the user's selected work IDs before progress updates mutate the visible selection. */
internal fun selectedAuthorPosts(posts: List<AuthorPost>, selectedIds: Set<String>): List<AuthorPost> =
    posts.asSequence().filter { it.id in selectedIds }.distinctBy { it.id }.toList()

/** Choices store labels, never expired CDN URLs. Re-resolve each work before downloading. */
internal fun batchMedia(info: VideoInfo, choices: Map<String, String>): List<BatchMedia> = buildList {
    val motionUrls = info.images.flatMap { it.motionVariants }.map { it.videoUrl }.toSet()
    val videos = info.variants.filterNot { it.videoUrl in motionUrls }
    // Douyin has one standalone video per work; alternate resolutions are not separate downloads.
    (videos.firstOrNull { it.label == choices["${info.id}:video"] } ?: videos.firstOrNull())?.let {
        add(BatchMedia(info.title, variant = it))
    }
    info.images.forEachIndexed { index, image ->
        val motion = image.motionVariants.firstOrNull { it.label == choices["${info.id}:image:${image.id}"] }
            ?: image.motionVariants.firstOrNull()
        add(BatchMedia("${info.title} - ${if (motion == null) "图片" else "实况照片"} ${index + 1}", motion, image))
    }
}

internal suspend fun runAuthorBatch(
    posts: List<AuthorPost>, choices: Map<String, String>,
    resolve: suspend (AuthorPost) -> VideoInfo?,
    save: suspend (VideoInfo, BatchMedia) -> Result<String>,
    onStatus: (String) -> Unit,
    onSaved: (String, String) -> Unit,
    onCompleted: (String) -> Unit = {}
): AuthorBatchResult {
    val completed = linkedSetOf<String>()
    val failures = linkedMapOf<String, String>()
    var saved = 0
    for ((index, post) in posts.distinctBy { it.id }.withIndex()) {
        currentCoroutineContext().ensureActive()
        onStatus("批量保存 ${index + 1}/${posts.size} · 正在解析 ${post.title.take(18)}")
        try {
            val info = resolve(post) ?: error("作品解析失败，请重新解析后重试")
            val media = batchMedia(info, choices)
            check(media.isNotEmpty()) { "作品没有可保存媒体" }
            for ((mediaIndex, item) in media.withIndex()) {
                currentCoroutineContext().ensureActive()
                onStatus("批量保存 ${index + 1}/${posts.size} · ${post.title.take(12)} · 媒体 ${mediaIndex + 1}/${media.size}")
                val result = save(info, item)
                result.fold(
                    onSuccess = { uri -> saved++; onSaved(item.title, uri) },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        failures[post.id] = error.message ?: "媒体保存失败"
                    }
                )
            }
            if (post.id !in failures) {
                completed.add(post.id)
                onCompleted(post.id)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failures[post.id] = error.message ?: "作品保存失败"
        }
    }
    return AuthorBatchResult(completed, failures, saved)
}
