package com.example.videoparser.download

import com.example.videoparser.model.VideoPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadRefererTest {
    @Test fun xDownloadsUseOnlyXReferer() {
        assertEquals("https://x.com/i/status/1818329917903516049",
            validatedDownloadReferer("https://x.com/i/status/1818329917903516049", VideoPlatform.X))
        assertNull(validatedDownloadReferer("https://www.douyin.com/", VideoPlatform.X))
        assertNull(validatedDownloadReferer("https://x.com.evil.test/", VideoPlatform.X))
    }

    @Test fun acceptsDouyinSharePageAsMediaReferer() {
        assertEquals(
            "https://www.iesdouyin.com/share/video/1234567890123456789/",
            validatedDownloadReferer("https://www.iesdouyin.com/share/video/1234567890123456789/", VideoPlatform.DOUYIN)
        )
    }

    @Test fun rejectsReferersOutsideTheMediaPlatform() {
        assertNull(validatedDownloadReferer("https://example.com/share/video/123", VideoPlatform.DOUYIN))
        assertNull(validatedDownloadReferer("http://www.iesdouyin.com/share/video/123", VideoPlatform.DOUYIN))
    }
}
