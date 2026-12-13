package com.example.videoparser.download

import com.example.videoparser.model.MediaVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class DownloadCandidateTest {
    @Test fun preservesPrimaryAndDistinctFallbackUrlsInAttemptOrder() {
        val primary = "https://upos-sz-estghw.bilivideo.com/video/primary.mp4"
        val backup = "https://upos-sz-mirrorhwb.bilivideo.com/video/backup.mp4"
        val variant = MediaVariant(
            id = "bilibili-test",
            label = "360P",
            videoUrl = primary,
            fallbackVideoUrls = listOf(primary, backup)
        )

        assertEquals(listOf(primary, backup), downloadCandidateUrls(variant))
    }

    @Test fun triesLaterMirrorAfterEarlierCandidateFails() {
        val candidates = listOf("primary", "backup-one", "backup-two")
        val attempted = mutableListOf<String>()

        val result = firstSuccessfulCandidate(candidates) { candidate ->
            attempted += candidate
            if (candidate != "backup-two") error("Mirror unavailable")
            "downloaded"
        }

        assertEquals("downloaded", result)
        assertEquals(candidates, attempted)
    }

    @Test fun preservesDashAudioMirrorOrder() {
        val primaryAudio = "https://upos-sz-estghw.bilivideo.com/audio/primary.m4s"
        val backupAudio = "https://upos-sz-mirrorhwb.bilivideo.com/audio/backup.m4s"
        val variant = MediaVariant(
            id = "bilibili-dash-test",
            label = "4K",
            videoUrl = "https://upos-sz-estghw.bilivideo.com/video/4k.m4s",
            audioUrl = primaryAudio,
            fallbackAudioUrls = listOf(primaryAudio, backupAudio)
        )

        assertEquals(listOf(primaryAudio, backupAudio), downloadCandidateAudioUrls(variant))
    }

    @Test fun retriesTransientDownloadFailureOnceBeforeRequiringAnotherUserAction() {
        var attempts = 0
        val delays = mutableListOf<Int>()

        val result = retryTransientCandidate(
            maxAttempts = 2,
            delayBeforeRetry = { delays += it }
        ) {
            attempts++
            if (attempts == 1) throw IOException("temporary connection reset")
            "saved"
        }

        assertEquals("saved", result)
        assertEquals(2, attempts)
        assertEquals(listOf(1), delays)
    }

    @Test fun retriesAnInvalidInitialMediaResponseBeforeTryingAnotherUserAction() {
        var attempts = 0

        val result = retryTransientCandidate(delayBeforeRetry = {}) {
            attempts++
            if (attempts == 1) throw IOException("download response is not a valid MP4")
            "valid media"
        }

        assertEquals("valid media", result)
        assertEquals(2, attempts)
    }

    @Test fun doesNotRepeatPermanentDownloadFailures() {
        var attempts = 0

        assertThrows(IllegalArgumentException::class.java) {
            retryTransientCandidate(
                maxAttempts = 2,
                delayBeforeRetry = { error("permanent errors should not retry") }
            ) {
                attempts++
                throw IllegalArgumentException("invalid media URL")
            }
        }

        assertEquals(1, attempts)
    }
}
