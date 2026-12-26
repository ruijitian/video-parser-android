package com.example.videoparser.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.media.MediaExtractor
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.provider.MediaStore
import android.net.Uri
import com.example.videoparser.core.RustCore
import com.example.videoparser.model.MediaVariant
import com.example.videoparser.model.MediaImage
import com.example.videoparser.model.VideoPlatform
import com.example.videoparser.parser.isRetryableHttpStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.OutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.net.URI

class MediaDownloadRepository(private val context: Context, private val client: OkHttpClient) {
    private val safeClient by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    suspend fun saveTextDocument(uri: Uri, text: String): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val bytes = encodeTextDocument(text)
            context.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: error("无法写入 TXT 文档")
            Result.success(uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun downloadImage(image: MediaImage, displayName: String, onProgress: (Long, Long) -> Unit = { _, _ -> }): Result<Uri> = withContext(Dispatchers.IO) {
        var temp: File? = null
        val job = currentCoroutineContext()[Job]
        try {
            val imageTemp = File.createTempFile("image-", ".img", context.cacheDir)
            temp = imageTemp
            val mime = downloadImageToTemp(image, imageTemp, job, onProgress)
            require(imageTemp.length() > 0) { "图片内容为空" }
            val safeName = safeMediaName(displayName, "image")
            val extension = when (mime) { "image/gif" -> "gif"; "image/png" -> "png"; "image/webp" -> "webp"; "image/avif" -> "avif"; else -> "jpg" }
            Result.success(publishMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "$safeName.$extension", mime, Environment.DIRECTORY_PICTURES, job) { output ->
                imageTemp.inputStream().buffered(COPY_BUFFER_BYTES).use {
                    copyDownload(it, output, imageTemp.length(), MAX_IMAGE_BYTES, { _, _ -> }, { job?.ensureActive() })
                }
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        } finally { temp?.delete() }
    }

    suspend fun download(variant: MediaVariant, displayName: String, platform: VideoPlatform, onProgress: (Long, Long) -> Unit = { _, _ -> }): Result<Uri> = withContext(Dispatchers.IO) {
        val temps = mutableListOf<File>()
        val job = currentCoroutineContext()[Job]
        try {
            val videoTemp = File.createTempFile("video-", ".mp4", context.cacheDir).also { temps.add(it) }
            if (platform == VideoPlatform.X && variant.animatedGif) {
                firstSuccessfulCandidate(downloadCandidateUrls(variant)) { url -> retryTransientCandidate {
                    downloadCandidateToTemp(url, platform, variant.refererUrl, videoTemp, job, { bytes, length ->
                        if (length > 0) onProgress(20 * bytes / length, 100)
                    }, MAX_GIF_FILE)
                    require(isMp4(videoTemp)) { "无法读取 X 动图视频源" }
                } }
                val gif = File.createTempFile("x-animation-", ".gif", context.cacheDir).also { temps.add(it) }
                exportXGif(videoTemp, gif, { job?.ensureActive() }) { i, count -> onProgress(20L + 78L * i / count, 100) }
                val name = safeMediaName(displayName, "animation")
                return@withContext Result.success(publishMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "$name.gif", "image/gif", Environment.DIRECTORY_PICTURES, job) { output ->
                    gif.inputStream().buffered(COPY_BUFFER_BYTES).use {
                        copyDownload(it, output, gif.length(), MAX_GIF_FILE, { _, _ -> }, { job?.ensureActive() })
                    }
                })
            }
            val audioTemp = variant.audioUrl?.let {
                File.createTempFile("audio-", ".m4a", context.cacheDir).also { temps.add(it) }
            }
            val muxedTemp = audioTemp?.let {
                File.createTempFile("muxed-", ".mp4", context.cacheDir).also { temps.add(it) }
            }
            val outputTemp = downloadVideoToTemp(variant, platform, videoTemp, audioTemp, muxedTemp, job, onProgress)
            val safeName = safeMediaName(displayName, "video")
            Result.success(publishMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "$safeName.mp4", "video/mp4", Environment.DIRECTORY_MOVIES, job) { output ->
                outputTemp.inputStream().buffered(COPY_BUFFER_BYTES).use {
                    copyDownload(it, output, outputTemp.length(), MAX_BYTES, { _, _ -> }, { job?.ensureActive() })
                }
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            temps.forEach { it.delete() }
        }
    }

    suspend fun downloadMotionPhoto(
        image: MediaImage, variant: MediaVariant, displayName: String, platform: VideoPlatform,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val temps = mutableListOf<File>()
        val job = currentCoroutineContext()[Job]
        try {
            val cover = File.createTempFile("motion-cover-", ".img", context.cacheDir).also { temps.add(it) }
            val jpeg = File.createTempFile("motion-jpeg-", ".jpg", context.cacheDir).also { temps.add(it) }
            val video = File.createTempFile("motion-video-", ".mp4", context.cacheDir).also { temps.add(it) }
            val audio = variant.audioUrl?.let {
                File.createTempFile("motion-audio-", ".m4a", context.cacheDir).also { temps.add(it) }
            }
            val muxed = audio?.let {
                File.createTempFile("motion-muxed-", ".mp4", context.cacheDir).also { temps.add(it) }
            }
            downloadImageToTemp(image, cover, job, onProgress)
            job?.ensureActive()
            // Re-encode the primary image so WebP/AVIF sources become a real JPEG,
            // without carrying stale XMP/EXIF offsets from an upstream container.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(cover.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取实况封面尺寸" }
            var sample = 1
            while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > 16_000_000) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(cover.absolutePath, options) ?: error("无法解码实况封面")
            try {
                jpeg.outputStream().buffered(COPY_BUFFER_BYTES).use {
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) { "实况封面转换失败" }
                }
            } finally { bitmap.recycle() }
            val motionVideo = downloadVideoToTemp(variant, platform, video, audio, muxed, job, onProgress)
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(motionVideo.absolutePath)
                findTrack(extractor, "video/")
            } finally { extractor.release() }
            job?.ensureActive()
            val safeName = safeMediaName(displayName, "motion")
            Result.success(publishMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "${safeName}.MP.jpg", "image/jpeg", Environment.DIRECTORY_PICTURES, job) { output ->
                writeMotionPhoto(jpeg, motionVideo, output) { job?.ensureActive() }
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            temps.forEach { it.delete() }
        }
    }

    @Suppress("DEPRECATION")
    private fun publishMedia(collection: Uri, name: String, mime: String, directory: String, job: Job?, write: (OutputStream) -> Unit): Uri {
        job?.ensureActive()
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val folder = File(Environment.getExternalStoragePublicDirectory(directory), "VideoParser")
            return writeLegacyMedia(folder, name, { stream -> write(stream); job?.ensureActive() }) { file ->
                values.put(MediaStore.MediaColumns.DATA, file.absolutePath)
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                values.put(MediaStore.MediaColumns.SIZE, file.length())
                resolver.insert(collection, values) ?: error("无法将文件登记到媒体库")
            }
        }
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/VideoParser")
        values.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val uri = resolver.insert(collection, values) ?: error("无法创建媒体文件")
        try {
            resolver.openOutputStream(uri, "w")?.buffered(COPY_BUFFER_BYTES)?.use(write) ?: error("无法写入媒体文件")
            job?.ensureActive()
            val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(resolver.update(uri, publish, null, null) > 0) { "媒体文件发布失败" }
            return uri
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }.exceptionOrNull()?.let(error::addSuppressed)
            throw error
        }
    }

    private fun downloadVideoToTemp(
        variant: MediaVariant, platform: VideoPlatform, video: File, audio: File?, muxed: File?,
        job: Job?, onProgress: (Long, Long) -> Unit
    ): File {
        val segments = variant.segments.orEmpty()
        if (segments.isNotEmpty()) {
            check(segments.size >= 2 && audio == null && platform == VideoPlatform.BILIBILI) { "分段视频数据不完整" }
            val scratch = File.createTempFile("bili-part-", ".media", context.cacheDir)
            try {
                var remaining = MAX_BYTES
                joinMediaSegments(video, segments.size, { job?.ensureActive() }) { index ->
                    firstSuccessfulCandidate(segments[index]) { url ->
                        retryTransientCandidate {
                            downloadCandidateToTemp(url, platform, variant.refererUrl, scratch, job, { bytes, length ->
                                if (length > 0) onProgress(index * 100L + 100L * bytes / length, segments.size * 100L)
                            }, remaining)
                            if (!isMp4(scratch)) throw IOException("第 ${index + 1} 段不是可合并的 MP4")
                        }
                    }
                    remaining -= scratch.length()
                    scratch
                }
                require(video.length() in 1..MAX_BYTES && isMp4(video)) { "分段合并失败或超过 4 GiB" }
                return video
            } finally { scratch.delete() }
        }
        firstSuccessfulCandidate(downloadCandidateUrls(variant)) { candidate ->
            retryTransientCandidate {
                val type = downloadCandidateToTemp(candidate, platform, variant.refererUrl, video, job, onProgress)
                if (audio == null && !isMp4(video)) throw IOException("下载响应不是有效 MP4（Content-Type=${type ?: "未知"}）")
            }
        }
        if (audio == null || muxed == null) return video
        firstSuccessfulCandidate(downloadCandidateAudioUrls(variant)) { candidate ->
            retryTransientCandidate {
                downloadCandidateToTemp(candidate, platform, variant.refererUrl, audio, job, { _, _ -> })
            }
        }
        muxDashStreams(video, audio, muxed)
        require(isMp4(muxed)) { "视频和音频合成失败" }
        require(muxed.length() <= MAX_BYTES) { "视频文件超过 4 GiB 限制" }
        return muxed
    }

    private fun downloadImageToTemp(image: MediaImage, temp: File, job: Job?, onProgress: (Long, Long) -> Unit): String {
        return downloadImageToFile(image, temp, safeClient, { job?.ensureActive() }, onProgress)
    }

    private fun downloadCandidateToTemp(
        initialUrl: String,
        platform: VideoPlatform,
        refererUrl: String?,
        temp: File,
        job: Job?,
        onProgress: (Long, Long) -> Unit, limit: Long = MAX_BYTES
    ): String? {
        return safeClient.executeMediaRequest(initialUrl, "下载地址", ::checkedStreamUri,
            { request(it, platform, refererUrl) }, { job?.ensureActive() }).use { r ->
            if (isRetryableHttpStatus(r.code)) {
                throw IOException("下载请求暂时失败：HTTP ${r.code}")
            }
            check(r.isSuccessful) { "下载请求失败：HTTP ${r.code}" }
            val body = r.body ?: error("下载内容为空")
            val length = body.contentLength()
            require(length <= limit) { "下载内容超过大小限制" }
            body.byteStream().use { input -> temp.outputStream().buffered(COPY_BUFFER_BYTES).use { output ->
                copyDownload(input, output, length, limit, onProgress, { job?.ensureActive() })
            } }
            body.contentType()?.toString()
        }
    }

    private fun request(uri: URI, platform: VideoPlatform, refererUrl: String?): Request {
        val referer = validatedDownloadReferer(refererUrl, platform)
            ?: when (platform) {
                VideoPlatform.BILIBILI -> "https://www.bilibili.com/"
                VideoPlatform.DOUYIN -> "https://www.douyin.com/"
                VideoPlatform.X -> "https://x.com/"
                VideoPlatform.PIXIV -> "https://www.pixiv.net/"
            }
        return Request.Builder().url(uri.toString())
            .header("Referer", referer)
            .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1")
            .build()
    }

    private fun checkedStreamUri(raw: String): URI =
        URI(requireNotNull(RustCore.url(raw, "stream")) { "下载地址不在安全平台允许列表中" })
    private fun isMp4(file: File): Boolean = file.length() >= 12 && file.inputStream().use { input ->
        val header = ByteArray(12)
        input.read(header) == header.size && String(header, 4, 4, Charsets.US_ASCII) == "ftyp"
    }

    private fun muxDashStreams(videoFile: File, audioFile: File, outputFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)
            val videoTrack = findTrack(videoExtractor, "video/")
            val audioTrack = findTrack(audioExtractor, "audio/")
            val outputVideoTrack = muxer.addTrack(videoExtractor.getTrackFormat(videoTrack))
            val outputAudioTrack = muxer.addTrack(audioExtractor.getTrackFormat(audioTrack))
            val videoFormat = videoExtractor.getTrackFormat(videoTrack)
            if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                muxer.setOrientationHint(videoFormat.getInteger(MediaFormat.KEY_ROTATION))
            }
            muxer.start()
            started = true
            val sampleBuffer = ByteBuffer.allocate(SAMPLE_BUFFER_BYTES)
            writeSamples(videoExtractor, videoTrack, outputVideoTrack, muxer, sampleBuffer)
            writeSamples(audioExtractor, audioTrack, outputAudioTrack, muxer, sampleBuffer)
            muxer.stop()
            started = false
        } finally {
            if (started) runCatching { muxer.stop() }
            muxer.release()
            videoExtractor.release()
            audioExtractor.release()
        }
    }

    private fun findTrack(extractor: MediaExtractor, prefix: String): Int {
        for (index in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(prefix)) return index
        }
        error("下载的媒体流缺少 ${if (prefix == "video/") "视频" else "音频"}轨道")
    }

    private fun writeSamples(extractor: MediaExtractor, inputTrack: Int, outputTrack: Int, muxer: MediaMuxer, buffer: ByteBuffer) {
        extractor.selectTrack(inputTrack)

        val info = MediaCodec.BufferInfo()
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val sourceFlags = extractor.sampleFlags
            require(sourceFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) { "加密媒体流无法合成" }
            var outputFlags = 0
            if (sourceFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                outputFlags = outputFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
            }
            if (sourceFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) {
                outputFlags = outputFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
            }
            info.set(0, size, extractor.sampleTime, outputFlags)
            muxer.writeSampleData(outputTrack, buffer, info)
            extractor.advance()
        }
    }

    private companion object {
        const val MAX_BYTES = 4L * 1024 * 1024 * 1024
        const val SAMPLE_BUFFER_BYTES = 16 * 1024 * 1024
        const val MAX_IMAGE_BYTES = 30L * 1024 * 1024
        const val MAX_GIF_FILE = 48L * 1024 * 1024
        val ALLOWED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/avif")
    }
}

private val UNSAFE_MEDIA_NAME = Regex("[^\\p{L}\\p{N}._ -]")

internal fun safeMediaName(displayName: String, fallback: String): String =
    displayName.replace(UNSAFE_MEDIA_NAME, "_").trim().take(80).ifBlank { fallback }

internal fun <T> writeLegacyMedia(folder: File, name: String, write: (OutputStream) -> Unit, register: (File) -> T): T {
    check(folder.isDirectory || folder.mkdirs() || folder.isDirectory) { "无法创建保存目录" }
    val suffix = if (name.endsWith(".MP.jpg")) ".MP.jpg" else ".${name.substringAfterLast('.')}"
    val stem = name.removeSuffix(suffix)
    var file = File(folder, name)
    var index = 1
    while (!file.createNewFile()) file = File(folder, "$stem (${index++})$suffix")
    try {
        file.outputStream().buffered(COPY_BUFFER_BYTES).use(write)
        return register(file)
    } catch (error: Throwable) { file.delete(); throw error }
}

internal fun validatedDownloadReferer(raw: String?, platform: VideoPlatform): String? = raw?.let {
    RustCore.url(it, when (platform) {
        VideoPlatform.BILIBILI -> "refererBilibili"
        VideoPlatform.DOUYIN -> "refererDouyin"
        VideoPlatform.X -> "refererX"
        VideoPlatform.PIXIV -> "refererPixiv"
    })
}

internal fun encodeTextDocument(text: String): ByteArray =
    text.toByteArray(Charsets.UTF_8).also {
        require(it.size <= MAX_TEXT_DOCUMENT_BYTES) { "文本文档超过 5 MiB 限制" }
    }

private const val MAX_TEXT_DOCUMENT_BYTES = 5 * 1024 * 1024

internal fun downloadCandidateUrls(variant: MediaVariant): List<String> =
    (listOf(variant.videoUrl) + variant.fallbackVideoUrls).distinct()

internal fun downloadCandidateAudioUrls(variant: MediaVariant): List<String> =
    (listOfNotNull(variant.audioUrl) + variant.fallbackAudioUrls).distinct()

internal fun <T> firstSuccessfulCandidate(candidates: List<String>, action: (String) -> T): T {
    var lastError: Exception? = null
    for (candidate in candidates) {
        try {
            return action(candidate)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lastError = error
        }
    }
    throw lastError ?: IllegalArgumentException("没有可用的视频下载地址")
}

internal fun <T> retryTransientCandidate(
    maxAttempts: Int = 2,
    delayBeforeRetry: (attempt: Int) -> Unit = { attempt -> Thread.sleep(250L * attempt) },
    action: () -> T
): T {
    require(maxAttempts >= 1) { "至少需要一次下载尝试" }
    for (attempt in 1..maxAttempts) {
        try {
            return action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            if (attempt == maxAttempts) throw error
            delayBeforeRetry(attempt)
        }
    }
    error("下载重试次数配置无效")
}
