package com.example.videoparser.link

import com.example.videoparser.model.VideoPlatform
import org.junit.Assert.*
import org.junit.Test

class VideoLinkTest {
    @Test fun parsesBilibiliVideo() {
        val result = VideoLink.parse("https://www.bilibili.com/video/BV1xx411c7mD/?share_source=copy#part")
        assertTrue(result.isSuccess)
        assertEquals(VideoPlatform.BILIBILI, result.getOrThrow().platform)
        assertEquals("BV1xx411c7mD", result.getOrThrow().id)
    }

    @Test fun parsesBilibiliSpaceAsAnAuthorProfile() {
        val result = VideoLink.parse("https://space.bilibili.com/3537107247172282/video?spm_id_from=333.1007.0.0")
        assertTrue(result.isSuccess)
        assertEquals(VideoPlatform.BILIBILI, result.getOrThrow().platform)
        assertEquals("USER", result.getOrThrow().kind)
        assertEquals("3537107247172282", result.getOrThrow().id)
        assertEquals("/3537107247172282/video", result.getOrThrow().uri.path)
    }

    @Test fun acceptsShortBilibiliShareForSafeResolution() {
        val result = VideoLink.parse("https://b23.tv/AbCdEf")
        assertTrue(result.isSuccess)
        assertNull(result.getOrThrow().id)
    }

    @Test fun acceptsBili2233ShareLinkForSafeResolution() {
        val result = VideoLink.parse("https://bili2233.cn/eIDs771")
        assertTrue(result.isSuccess)
        assertEquals(VideoPlatform.BILIBILI, result.getOrThrow().platform)
        assertNull(result.getOrThrow().id)
    }

    @Test fun removesBilibiliShareAttributionSuffix() {
        val result = VideoLink.parse("复制打开抖音看看 https://bili2233.cn/eIDs771，7.92")
        assertTrue(result.isSuccess)
        assertEquals("/eIDs771", result.getOrThrow().uri.path)
    }

    @Test fun parsesDouyinVideoId() {
        val result = VideoLink.parse("https://www.douyin.com/video/7123456789012345678?from=share")
        assertTrue(result.isSuccess)
        assertEquals(VideoPlatform.DOUYIN, result.getOrThrow().platform)
        assertEquals("7123456789012345678", result.getOrThrow().id)
    }

    @Test fun parsesDouyinShareVideoId() {
        val result = VideoLink.parse("https://www.iesdouyin.com/share/video/7718019863353473265/")
        assertTrue(result.isSuccess)
        assertEquals(VideoPlatform.DOUYIN, result.getOrThrow().platform)
        assertEquals("7718019863353473265", result.getOrThrow().id)
    }

    @Test fun parsesDouyinNoteIdForClearUnsupportedFeedback() {
        val result = VideoLink.parse("https://www.douyin.com/note/7718249055864265691")
        assertTrue(result.isSuccess)
        assertEquals("7718249055864265691", result.getOrThrow().id)
    }

    @Test fun rejectsUntrustedHostAndScheme() {
        assertTrue(VideoLink.parse("https://www.bilibili.com.evil.test/video/BV1xx411c7mD").isFailure)
        assertTrue(VideoLink.parse("http://www.bilibili.com/video/BV1xx411c7mD").isFailure)
        assertTrue(VideoLink.parse("https://127.0.0.1/video/BV1xx411c7mD").isFailure)
        assertTrue(VideoLink.parse("https://bili2233.cn.evil.test/eIDs771").isFailure)
    }

    @Test fun rejectsBilibiliHomepage() {
        assertTrue(VideoLink.parse("https://www.bilibili.com/").isFailure)
    }
}
