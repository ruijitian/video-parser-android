package com.example.videoparser.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadProgressTest {
    @Test fun reportsOnlyChangedWholePercentages() {
        var previousPercent = 0
        var reports = 0
        for (bytesRead in 1L..1_000L) {
            progressPercentIfChanged(previousPercent, bytesRead, 1_000L)?.let { percent ->
                reports++
                previousPercent = percent
            }
        }

        assertEquals(100, reports)
        assertEquals(100, previousPercent)
    }

    @Test fun ignoresUnknownTotalsAndClampsOutOfRangeProgress() {
        assertNull(progressPercentIfChanged(0, 10L, 0L))
        assertEquals(0, progressPercentIfChanged(-1, -10L, 100L))
        assertEquals(100, progressPercentIfChanged(99, 150L, 100L))
    }
}
