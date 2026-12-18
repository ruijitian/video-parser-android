package com.example.videoparser.download

import com.example.videoparser.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AuthorBatchDownloadTest {
    private fun variant(label: String) = MediaVariant(label, label, "https://a.douyinvod.com/$label.mp4")
    private fun info(id: String) = VideoInfo(VideoPlatform.DOUYIN, id, "作品 $id", "作者", null, listOf(variant("2K"), variant("720P")))
    private fun post(id: String) = AuthorPost(id, "作品 $id", "作者", null, "视频", 0, "https://www.douyin.com/video/$id")

    @Test fun savesOnlyOneSelectedResolutionAndPreservesMotionJpgInsteadOfDuplicatingVideo() {
        val motion = variant("1080P")
        val source = info("1").copy(variants = listOf(motion), images = listOf(MediaImage("img", "https://p3.douyinpic.com/a.jpg", motionVariants = listOf(motion, variant("720P")))))
        val media = batchMedia(source, mapOf("1:image:img" to "720P"))
        assertEquals(1, media.size)
        assertEquals("720P", media.single().variant!!.label)
        assertNotNull(media.single().image)
        assertEquals("720P", batchMedia(info("2"), mapOf("2:video" to "720P")).single().variant!!.label)
        assertEquals("2K", batchMedia(info("2"), mapOf("2:video" to "4K")).single().variant!!.label)
    }

    @Test fun resolvesInOrderContinuesAfterErrorsAndReportsOnlyFullSuccessAsComplete() = runBlocking {
        val requests = mutableListOf<String>()
        val saved = mutableListOf<String>()
        val result = runAuthorBatch(listOf(post("1"), post("2"), post("3"), post("1")), emptyMap(),
            resolve = { requests.add(it.id); if (it.id == "2") null else info(it.id) },
            save = { info, _ -> if (info.id == "3") Result.failure(Exception("下载失败")) else Result.success("saved:${info.id}") },
            onStatus = {}, onSaved = { _, uri -> saved.add(uri) })
        assertEquals(listOf("1", "2", "3"), requests)
        assertEquals(setOf("1"), result.completed)
        assertEquals(setOf("2", "3"), result.failures.keys)
        assertEquals(listOf("saved:1"), saved)
        assertEquals(1, result.savedCount)
    }

    @Test fun twoSelectedWorksResolveAndSaveIndependentlyWithWorkAndMediaCounts() = runBlocking {
        val requests = mutableListOf<String>()
        val saved = mutableListOf<String>()
        val result = runAuthorBatch(listOf(post("1"), post("2")), emptyMap(),
            resolve = { requests.add(it.id); info(it.id) },
            save = { video, item -> Result.success("${video.id}:${item.title}") },
            onStatus = {}, onSaved = { _, uri -> saved.add(uri) })
        assertEquals(listOf("1", "2"), requests)
        assertEquals(setOf("1", "2"), result.completed)
        assertEquals(2, result.savedCount)
        assertEquals(listOf("1:作品 1", "2:作品 2"), saved)
    }

    @Test fun selectionSnapshotContainsEveryCheckedWorkExactlyOnce() {
        val one = post("1")
        val two = post("2")
        val chosen = selectedAuthorPosts(listOf(one, two, one), setOf("1", "2"))
        assertEquals(listOf("1", "2"), chosen.map { it.id })
        assertEquals(listOf("2"), selectedAuthorPosts(listOf(one, two), setOf("2")).map { it.id })
    }

    @Test fun carouselMediaCountDoesNotReplaceTheSelectedWorkCount() = runBlocking {
        val carousel = info("2").copy(variants = emptyList(), images = listOf(
            MediaImage("a", "https://p3.douyinpic.com/a.jpg"),
            MediaImage("b", "https://p3.douyinpic.com/b.jpg"),
            MediaImage("c", "https://p3.douyinpic.com/c.jpg")
        ))
        var lastStatus = ""
        val result = runAuthorBatch(listOf(post("1"), post("2")), emptyMap(),
            resolve = { if (it.id == "2") carousel else info(it.id) },
            save = { video, item -> Result.success("${video.id}:${item.title}") },
            onStatus = { lastStatus = it }, onSaved = { _, _ -> })
        assertEquals(setOf("1", "2"), result.completed)
        assertEquals(4, result.savedCount)
        assertTrue(lastStatus.contains("2/2"))
    }

    @Test fun cancellationStopsTheQueueWithoutStartingTheNextWork() = runBlocking {
        val requests = mutableListOf<String>()
        try {
            runAuthorBatch(listOf(post("1"), post("2")), emptyMap(),
                resolve = { requests.add(it.id); info(it.id) },
                save = { _, _ -> throw CancellationException("stop") }, onStatus = {}, onSaved = { _, _ -> })
            fail("cancellation must propagate")
        } catch (_: CancellationException) { }
        assertEquals(listOf("1"), requests)
    }

    @Test fun successfulWorkIsReportedBeforeALaterCancellation() = runBlocking {
        val completed = mutableListOf<String>()
        try {
            runAuthorBatch(listOf(post("1"), post("2")), emptyMap(),
                resolve = { info(it.id) },
                save = { info, _ -> if (info.id == "2") throw CancellationException("stop") else Result.success("saved:1") },
                onStatus = {}, onSaved = { _, _ -> }, onCompleted = { completed.add(it) })
            fail("cancellation must propagate")
        } catch (_: CancellationException) { }
        assertEquals(listOf("1"), completed)
    }
}
