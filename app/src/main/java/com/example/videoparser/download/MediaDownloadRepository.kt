package com.example.videoparser.download

import android.content.ContentValues
import android.content.Context
import android.os.Build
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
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
        val temp = File.createTempFile("image-", ".img", context.cacheDir)
        val job = currentCoroutineContext()[Job]
        var inserted: Uri? = null
        try {

            val mime = firstSuccessfulCandidate(listOf(image.url) + image.fallbackUrls) { candidate ->
                var uri = checkedImageUri(candidate)
                var response = safeClient.newCall(imageRequest(uri)).execute()
                var redirects = 0
                while (response.code in 300..399) {
                    if (redirects++ >= MAX_REDIRECTS) { response.close(); error("图片地址重定向次数过多") }
                    val location = response.header("Location") ?: run { response.close(); error("图片地址重定向缺少目标") }
                    response.close()
                    uri = checkedImageUri(uri.resolve(location).toString())
                    response = safeClient.newCall(imageRequest(uri)).execute()
                }
                response.use { r ->
                    check(r.isSuccessful) { "图片请求失败：HTTP ${r.code}" }
                    val body = r.body ?: error("图片内容为空")
                    val mime = body.contentType()?.let { "${it.type}/${it.subtype}" }?.lowercase() ?: "image/jpeg"
                    require(mime in ALLOWED_IMAGE_TYPES) { "响应不是受支持的图片格式" }
                    val length = body.contentLength()
                    require(length <= MAX_IMAGE_BYTES) { "图片超过 30 MiB 限制" }
                    body.byteStream().use { input -> temp.outputStream().buffered(COPY_BUFFER_BYTES).use { output ->
                        copyDownload(input, output, length, MAX_IMAGE_BYTES, onProgress, { job?.ensureActive() })
                    } }
                    mime
                }
            }
            require(temp.length() > 0) { "图片内容为空" }
            val safeName = displayName.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").trim().take(80).ifBlank { "image" }
            val extension = when (mime) { "image/png" -> "png"; "image/webp" -> "webp"; "image/avif" -> "avif"; else -> "jpg" }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$safeName.$extension")
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/VideoParser")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            inserted = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("无法创建图片文件")
            context.contentResolver.openOutputStream(inserted!!, "w")!!.use { output -> temp.inputStream().buffered(COPY_BUFFER_BYTES).use { it.copyTo(output, COPY_BUFFER_BYTES) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                check(context.contentResolver.update(inserted!!, publish, null, null) > 0) { "图片文件发布失败" }
            }
            Result.success(inserted!!)
        } catch (cancelled: CancellationException) {
            inserted?.let { context.contentResolver.delete(it, null, null) }
            throw cancelled
        } catch (error: Throwable) {
            inserted?.let { context.contentResolver.delete(it, null, null) }
            Result.failure(error)
        } finally { temp.delete() }
    }

    suspend fun download(variant: MediaVariant, displayName: String, platform: VideoPlatform, onProgress: (Long, Long) -> Unit = { _, _ -> }): Result<Uri> = withContext(Dispatchers.IO) {
        val videoTemp = File.createTempFile("video-", ".mp4", context.cacheDir)
        val audioTemp = variant.audioUrl?.let { File.createTempFile("audio-", ".m4a", context.cacheDir) }
        val muxedTemp = audioTemp?.let { File.createTempFile("muxed-", ".mp4", context.cacheDir) }
        val job = currentCoroutineContext()[Job]
        var inserted: Uri? = null
        try {

            firstSuccessfulCandidate(downloadCandidateUrls(variant)) { candidate ->
                retryTransientCandidate {
                    val responseType = downloadCandidateToTemp(
                        candidate,
                        platform,
                        variant.refererUrl,
                        safeClient,
                        videoTemp,
                        job,
                        onProgress
                    )
                    if (audioTemp == null && !isMp4(videoTemp)) {
                        throw IOException("下载响应不是有效 MP4（Content-Type=${responseType ?: "未知"}）")
                    }
                    responseType
                }
            }
            val outputTemp = if (audioTemp != null && muxedTemp != null) {
                firstSuccessfulCandidate(downloadCandidateAudioUrls(variant)) { candidate ->
                    retryTransientCandidate {
                        downloadCandidateToTemp(candidate, platform, variant.refererUrl, safeClient, audioTemp, job) { _, _ -> }
                    }
                }
                muxDashStreams(videoTemp, audioTemp, muxedTemp)
                require(isMp4(muxedTemp)) { "视频和音频合成失败" }
                require(muxedTemp.length() <= MAX_BYTES) { "视频文件超过 4 GiB 限制" }
                muxedTemp
            } else videoTemp
            val safeName = displayName.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").trim().take(80).ifBlank { "video" }
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$safeName.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VideoParser")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            inserted = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("无法创建媒体文件")
            context.contentResolver.openOutputStream(inserted!!, "w")!!.use { output -> outputTemp.inputStream().buffered(COPY_BUFFER_BYTES).use { it.copyTo(output, COPY_BUFFER_BYTES) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                check(context.contentResolver.update(inserted!!, publish, null, null) > 0) { "媒体文件发布失败" }
            }
            Result.success(inserted!!)
        } catch (cancelled: CancellationException) {
            inserted?.let { context.contentResolver.delete(it, null, null) }
            throw cancelled
        } catch (error: Throwable) {
            inserted?.let { context.contentResolver.delete(it, null, null) }
            Result.failure(error)
        } finally {
            videoTemp.delete()
            audioTemp?.delete()
            muxedTemp?.delete()
        }
    }

    private fun downloadCandidateToTemp(
        initialUrl: String,
        platform: VideoPlatform,
        refererUrl: String?,
        safeClient: OkHttpClient,
        temp: File,
        job: Job?,
        onProgress: (Long, Long) -> Unit
    ): String? {
        var source = checkedStreamUri(initialUrl)
        var response: Response = safeClient.newCall(request(source, platform, refererUrl)).execute()
        var redirects = 0
        while (response.code in 300..399) {
            if (redirects++ >= MAX_REDIRECTS) { response.close(); error("下载地址重定向次数过多") }
            val location = response.header("Location") ?: run { response.close(); error("下载地址重定向缺少目标") }
            response.close()
            source = checkedStreamUri(source.resolve(location).toString())
            response = safeClient.newCall(request(source, platform, refererUrl)).execute()
        }
        var responseType: String? = null
        response.use { r ->
            if (r.code == 408 || r.code == 425 || r.code == 429 || r.code in 500..599) {
                throw IOException("下载请求暂时失败：HTTP ${r.code}")
            }
            check(r.isSuccessful) { "下载请求失败：HTTP ${r.code}" }
            val body = r.body ?: error("下载内容为空")
            responseType = body.contentType()?.toString()
            val length = body.contentLength()
            require(length <= MAX_BYTES) { "视频文件超过 4 GiB 限制" }
            body.byteStream().use { input -> temp.outputStream().buffered(COPY_BUFFER_BYTES).use { output ->
                copyDownload(input, output, length, MAX_BYTES, onProgress, { job?.ensureActive() })
            } }
        }
        return responseType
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

    private fun imageRequest(uri: URI): Request = Request.Builder().url(uri.toString())
        .header("Referer", when (uri.host) {
            "pbs.twimg.com" -> "https://x.com/"
            "i.pximg.net" -> "https://www.pixiv.net/"
            else -> "https://www.douyin.com/"
        })
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
        .build()

    private fun checkedImageUri(raw: String): URI =
        URI(requireNotNull(RustCore.url(raw, "image")) { "图片地址不在安全平台允许列表中" })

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
        const val MAX_REDIRECTS = 5
        const val SAMPLE_BUFFER_BYTES = 16 * 1024 * 1024
        const val MAX_IMAGE_BYTES = 30L * 1024 * 1024
        val ALLOWED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/avif")
    }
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



