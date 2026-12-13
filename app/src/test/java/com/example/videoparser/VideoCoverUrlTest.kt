package com.example.videoparser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoCoverUrlTest {
    @Test fun xOriginalPhotosUseBoundedPreviewWithoutChangingOtherHosts() {
        assertEquals("https://pbs.twimg.com/media/one.jpg?name=medium",
            normalizeCoverUrl("https://pbs.twimg.com/media/one.jpg?name=orig"))
        assertEquals("https://pbs.twimg.com/media/two?format=png&name=medium",
            normalizeCoverUrl("https://pbs.twimg.com/media/two?format=png&name=orig"))
        assertEquals("https://pbs.twimg.com/ext_tw_video_thumb/one.jpg",
            normalizeCoverUrl("https://pbs.twimg.com/ext_tw_video_thumb/one.jpg"))
        assertEquals("https://example.com/media/one.jpg?name=orig",
            normalizeCoverUrl("https://example.com/media/one.jpg?name=orig"))
    }

    @Test
    fun acceptsSecureUrlAndTrimsWhitespace() {
        assertEquals("https://i0.hdslb.com/example.jpg", normalizeCoverUrl("  https://i0.hdslb.com/example.jpg  "))
    }

    @Test
    fun upgradesProtocolRelativeAndHttpUrlsToHttps() {
        assertEquals("https://p1-sign.douyinpic.com/example.jpeg", normalizeCoverUrl("//p1-sign.douyinpic.com/example.jpeg"))
        assertEquals("https://i0.hdslb.com/example.jpg", normalizeCoverUrl("http://i0.hdslb.com/example.jpg"))
    }

    @Test
    fun rejectsMissingOrNonHttpsHost() {
        assertNull(normalizeCoverUrl(null))
        assertNull(normalizeCoverUrl("  "))
        assertNull(normalizeCoverUrl("javascript:alert(1)"))
        assertNull(normalizeCoverUrl("https:///missing-host.jpg"))
    }
}
