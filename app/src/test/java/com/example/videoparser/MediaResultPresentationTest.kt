package com.example.videoparser

import com.example.videoparser.model.VideoPlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaResultPresentationTest {
    @Test fun keepsSingleVideoDetails() {
        assertTrue(shouldShowStandaloneMediaDetails(VideoPlatform.DOUYIN, imageCount = 0, hasVideoVariants = true))
    }

    @Test fun hidesRedundantVideoDetailsForDouyinImageCollections() {
        assertFalse(shouldShowStandaloneMediaDetails(VideoPlatform.DOUYIN, imageCount = 54, hasVideoVariants = true))
    }

    @Test fun hidesRepeatedMetadataForPhotoOnlyCollections() {
        assertFalse(shouldShowStandaloneMediaDetails(VideoPlatform.DOUYIN, imageCount = 54, hasVideoVariants = false))
    }

    @Test fun keepsSingleImageMixedWithVideoDetails() {
        assertTrue(shouldShowStandaloneMediaDetails(VideoPlatform.DOUYIN, imageCount = 1, hasVideoVariants = true))
    }

    @Test fun keepsVideoDetailsForMixedXPosts() {
        assertTrue(shouldShowStandaloneMediaDetails(VideoPlatform.X, imageCount = 2, hasVideoVariants = true))
    }

    @Test fun keepsBilibiliVideoDetails() {
        assertTrue(shouldShowStandaloneMediaDetails(VideoPlatform.BILIBILI, imageCount = 0, hasVideoVariants = true))
    }

    @Test fun keepsPixivCollectionsFocusedOnTheirGallery() {
        assertFalse(shouldShowStandaloneMediaDetails(VideoPlatform.PIXIV, imageCount = 3, hasVideoVariants = false))
    }
}
