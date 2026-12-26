package com.example.videoparser.download

import java.io.File
import java.io.RandomAccessFile

// Some X MP4s set reserved flag 1 on a version-0 composition-time table. Android then
// discards the video track. Change only that flag in the private download scratch file.
internal fun normalizeXGifTimingFlags(scratch: File) {
    val path = intArrayOf(0x6d6f6f76, 0x7472616b, 0x6d646961, 0x6d696e66, 0x7374626c, 0x63747473) // moov/trak/mdia/minf/stbl/ctts
    RandomAccessFile(scratch, "rw").use { file ->
        val edits = mutableListOf<Long>()
        var boxes = 0
        fun walk(start: Long, end: Long, depth: Int): Boolean {
            var pos = start
            while (pos < end) {
                val remaining = end - pos
                if (remaining < 8 || ++boxes > 4096) return false
                file.seek(pos)
                val shortSize = file.readInt().toLong() and 0xffffffffL
                val type = file.readInt()
                val size = when (shortSize) {
                    0L -> remaining
                    1L -> if (remaining >= 16) file.readLong() else return false
                    else -> shortSize
                }
                val body = file.filePointer
                if (size < body - pos || size > remaining) return false
                val next = pos + size
                if (type == path[depth]) {
                    if (depth < path.lastIndex) {
                        if (!walk(body, next, depth + 1)) return false
                    } else if (next - body >= 8 && file.readInt() == 1) {
                        val entries = file.readInt().toLong() and 0xffffffffL
                        if (entries == 0L || next - body - 8 != entries * 8) return false
                        edits.add(body + 3)
                    }
                }
                pos = next
            }
            return true
        }
        if (walk(0, file.length(), 0)) edits.forEach { file.seek(it); file.write(0) }
    }
}
