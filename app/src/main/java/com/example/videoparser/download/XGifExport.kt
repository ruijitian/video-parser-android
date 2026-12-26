package com.example.videoparser.download

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import com.example.videoparser.core.RustCore
import java.io.File
import kotlin.math.roundToInt

internal fun exportXGif(input: File, output: File, checkActive: () -> Unit, progress: (Int, Int) -> Unit) {
    checkActive()
    normalizeXGifTimingFlags(input)
    val reader = MediaMetadataRetriever()
    try {
        checkActive()
        reader.setDataSource(input.absolutePath)
        fun meta(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val w = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        val h = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        require(w > 0 && h > 0) { "无法读取 GIF 视频画幅" }
        require(w <= 8192 && h <= 8192) { "GIF 源画幅过大：${w}×${h}" }
        require(duration > 0) { "无法读取 GIF 视频时长" }
        require(duration <= 60_000) { "GIF 源视频超过 60 秒，无法导出" }
        require(duration >= 20) { "GIF 源视频时长过短" }
        if (Build.VERSION.SDK_INT < 27) require(w.toLong() * h <= 8_000_000L) { "此设备无法解码该尺寸的 GIF" }
        val rotated = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
        val scale = minOf(1.0, 640.0 / maxOf(w, h))
        val width = ((if (rotated) h else w) * scale).roundToInt().coerceAtLeast(1)
        val height = ((if (rotated) w else h) * scale).roundToInt().coerceAtLeast(1)
        val sourceFrames = if (Build.VERSION.SDK_INT >= 28) meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) else 0
        val frames = ((duration * 24 + 999) / 1000).toInt().coerceIn(2, 360).let { count ->
            if (sourceFrames >= 2) minOf(count, sourceFrames) else count
        }
        val pixels = IntArray(width * height)
        RustCore.encodeGif(output.absolutePath, width, height, frames, ((duration + 5) / 10).toInt()) { i ->
            checkActive()
            val timeUs = i.toLong() * duration * 1000 / frames
            val bitmap = if (Build.VERSION.SDK_INT >= 27) {
                reader.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, width, height)
            } else reader.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            checkNotNull(bitmap) { "无法解码 GIF 第 ${i + 1} 帧" }
            try {
                val sized = if (bitmap.width == width && bitmap.height == height) bitmap else Bitmap.createScaledBitmap(bitmap, width, height, true)
                try { sized.getPixels(pixels, 0, width, 0, 0, width, height) }
                finally { if (sized !== bitmap) sized.recycle() }
            } finally { bitmap.recycle() }
            progress(i, frames)
            pixels
        }
        checkActive()
    } finally { reader.release() }
}
