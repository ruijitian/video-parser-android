package com.example.videoparser.download

import com.example.videoparser.core.RustCore
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile

private val MOTION_PHOTO_EXIF by lazy {
    val exif = requireNotNull(RustCore.decode("motionPhotoExif", "", IntArray::class.java)) { "无法生成实况 EXIF" }
    ByteArray(exif.size) { exif[it].toByte() }
}

internal fun writeMotionPhoto(jpeg: File, video: File, output: OutputStream, checkActive: () -> Unit = {}) {
    checkActive()
    require(jpeg.length() in 4..30L * 1024 * 1024) { "实况封面大小无效" }
    require(video.length() in 12..4L * 1024 * 1024 * 1024) { "实况视频大小无效" }
    RandomAccessFile(jpeg, "r").use {
        require(it.readUnsignedShort() == 0xffd8) { "实况封面不是 JPEG" }
        it.seek(it.length() - 2)
        require(it.readUnsignedShort() == 0xffd9) { "实况封面 JPEG 不完整" }
    }
    video.inputStream().use {
        val header = ByteArray(12)
        require(it.read(header) == 12 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp") { "实况内容不是 MP4 视频" }
    }
    val xmp = requireNotNull(RustCore.transform("motionPhotoXmp", video.length().toString(), "")) { "无法生成实况元数据" }
    val payload = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII) + xmp.toByteArray(Charsets.UTF_8)
    val segmentLength = payload.size + 2
    require(segmentLength <= 65535)
    val exif = MOTION_PHOTO_EXIF
    jpeg.inputStream().buffered(COPY_BUFFER_BYTES).use { input ->
        require(input.read() == 0xff && input.read() == 0xd8) { "实况封面不是 JPEG" }
        output.write(byteArrayOf(-1, -40))
        output.write(exif)
        output.write(byteArrayOf(-1, -31, (segmentLength shr 8).toByte(), segmentLength.toByte()))
        output.write(payload)
        copyDownload(input, output, jpeg.length() - 2, 30L * 1024 * 1024, { _, _ -> }, checkActive)
    }
    video.inputStream().buffered(COPY_BUFFER_BYTES).use {
        copyDownload(it, output, video.length(), 4L * 1024 * 1024 * 1024, { _, _ -> }, checkActive)
    }
}
