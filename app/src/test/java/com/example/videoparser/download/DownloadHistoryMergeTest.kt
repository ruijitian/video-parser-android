package com.example.videoparser.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadHistoryMergeTest {
    @Test fun addsNewestRecordsFirstAndReplacesAnExistingUri() {
        val old = record("old", "content://video/old", 10L)
        val refreshed = record("refreshed", "content://video/old", 30L)
        val added = record("new", "content://video/new", 20L)

        val result = mergeDownloadRecords(listOf(old), listOf(added, refreshed), maxRecords = 10)

        assertEquals(listOf(refreshed, added), result)
    }

    @Test fun keepsNewestRecordsAndDoesNotDropNewEntriesAtCapacity() {
        val existing = (1..100).map { index -> record("old-$index", "content://video/$index", index.toLong()) }
        val newest = record("new", "content://video/new", 101L)

        val result = mergeDownloadRecords(existing, listOf(newest), maxRecords = 100)

        assertEquals(100, result.size)
        assertEquals(newest, result.first())
        assertEquals("content://video/2", result.last().mediaUri)
    }

    private fun record(id: String, uri: String, completedAt: Long) =
        DownloadRecord(id, id, uri, completedAt)
}
