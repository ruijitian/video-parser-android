package com.example.videoparser.download

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class XGifTimingTableTest {
    private fun word(value: Int) = ByteBuffer.allocate(4).putInt(value).array()
    private fun box(type: String, data: ByteArray) = word(8 + data.size) + type.toByteArray(Charsets.US_ASCII) + data
    private fun timing(flags: Int, entries: Int = 1) = box("ctts", word(flags) + word(entries) + word(107) + word(8))
    private fun track(table: ByteArray) = listOf("stbl", "minf", "mdia", "trak", "moov").fold(table) { data, type -> box(type, data) }
    private fun normalized(data: ByteArray): ByteArray {
        val file = File.createTempFile("gif-timing-", ".mp4")
        return try { file.writeBytes(data); normalizeXGifTimingFlags(file); file.readBytes() } finally { file.delete() }
    }

    @Test fun onlyTheReservedFlagChangesAndOnlyInsideTheTrackTable() {
        val payload = box("mdat", track(timing(1)))
        val expected = payload + track(timing(0))
        assertArrayEquals(expected, normalized(payload + track(timing(1))))
        assertArrayEquals(expected, normalized(expected))
    }

    @Test fun signedVersionAndIncompleteTablesAreNotRewritten() {
        for (input in listOf(track(timing(0x01000000)), track(timing(1, 2)), track(timing(1)) + byteArrayOf(1))) {
            assertArrayEquals(input, normalized(input))
        }
    }
}
