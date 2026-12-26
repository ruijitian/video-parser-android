package com.example.videoparser.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

// MP4 segments have separate headers and timelines. Reuse one scratch file; publish only after stop succeeds.
internal fun joinMediaSegments(output: File, count: Int, checkActive: () -> Unit, next: (Int) -> File) {
    val formats = mutableMapOf<String, MediaFormat>()
    val outputTracks = mutableMapOf<String, Int>()
    var offset = 0L
    val buffer = ByteBuffer.allocateDirect(16 * 1024 * 1024)
    val info = MediaCodec.BufferInfo()
    val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    try {
        repeat(count) { index ->
            checkActive()
            val file = next(index)
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                val tracks = mutableMapOf<Int, String>()
                var duration = 0L
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val kind = format.getString(MediaFormat.KEY_MIME)?.substringBefore('/')
                    if (kind != "video" && kind != "audio") continue
                    check(kind !in tracks.values) { "不支持含多个同类轨道的分段" }
                    if (index == 0) {
                        formats[kind] = format
                        outputTracks[kind] = muxer.addTrack(format)
                        if (kind == "video" && format.containsKey(MediaFormat.KEY_ROTATION)) {
                            muxer.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION))
                        }
                    } else {
                        check(formats[kind]?.let { compatibleTracks(it, format) } == true) { "第 ${index + 1} 段编码与首段不同，无法无损合并" }
                    }
                    tracks[i] = kind
                    extractor.selectTrack(i)
                    if (format.containsKey(MediaFormat.KEY_DURATION)) duration = maxOf(duration, format.getLong(MediaFormat.KEY_DURATION))
                }
                check("video" in tracks.values && tracks.values.toSet() == formats.keys) { "第 ${index + 1} 段的音视频轨道不完整" }
                if (index == 0) muxer.start()
                val seen = mutableSetOf<Int>()
                var maxTime = -1L
                while (extractor.sampleTrackIndex >= 0) {
                    checkActive()
                    val input = extractor.sampleTrackIndex
                    val pts = extractor.sampleTime
                    val flags = extractor.sampleFlags
                    check(pts >= 0 && flags and (MediaExtractor.SAMPLE_FLAG_ENCRYPTED or MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) == 0) { "分段含不支持的媒体样本" }
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    check(size in 1..buffer.capacity()) { "第 ${index + 1} 段样本不完整或过大" }
                    info.set(0, size, Math.addExact(offset, pts), if (flags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(outputTracks.getValue(tracks.getValue(input)), buffer, info)
                    maxTime = maxOf(maxTime, pts)
                    seen.add(input)
                    if (!extractor.advance()) break
                }
                check(seen == tracks.keys && duration > 0) { "第 ${index + 1} 段缺少媒体样本或时长" }
                offset = Math.addExact(offset, maxOf(duration, Math.addExact(maxTime, 1)))
            } finally { extractor.release() }
        }
        checkActive()
        muxer.stop()
    } finally { muxer.release() }
}

private fun compatibleTracks(a: MediaFormat, b: MediaFormat): Boolean {
    fun MediaFormat.optionalInt(key: String) = if (containsKey(key)) getInteger(key) else null
    return a.getString(MediaFormat.KEY_MIME) == b.getString(MediaFormat.KEY_MIME) &&
        listOf(MediaFormat.KEY_WIDTH, MediaFormat.KEY_HEIGHT, MediaFormat.KEY_ROTATION,
            MediaFormat.KEY_SAMPLE_RATE, MediaFormat.KEY_CHANNEL_COUNT).all { a.optionalInt(it) == b.optionalInt(it) } &&
        (0..2).all { a.getByteBuffer("csd-$it") == b.getByteBuffer("csd-$it") }
}
