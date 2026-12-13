package com.example.videoparser.parser.douyin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpiringLruCacheTest {
    @Test fun expiresEntriesAfterConfiguredLifetime() {
        var now = 10L
        val cache = ExpiringLruCache<String, String>(2, 5L) { now }
        cache.put("video", "parsed")

        now = 15L

        assertNull(cache["video"])
        assertEquals(0, cache.size())
    }

    @Test fun evictsLeastRecentlyUsedEntryWhenCapacityIsReached() {
        val cache = ExpiringLruCache<String, String>(2, 100L) { 0L }
        cache.put("first", "1")
        cache.put("second", "2")
        assertEquals("1", cache["first"])

        cache.put("third", "3")

        assertEquals("1", cache["first"])
        assertNull(cache["second"])
        assertEquals("3", cache["third"])
        assertEquals(2, cache.size())
    }

    @Test fun remainsBoundedAfterManyUniqueLinks() {
        val cache = ExpiringLruCache<Int, Int>(3, 100L) { 0L }
        repeat(100) { cache.put(it, it) }

        assertEquals(3, cache.size())
        assertNull(cache[0])
        assertTrue(cache[99] == 99)
    }
}
