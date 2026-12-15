package com.example.videoparser.parser.douyin

import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.VideoPlatform
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.net.URI
import java.nio.ByteBuffer

class DouyinPlaybackQualityTest {
    private val id = "7713234903600483625"
    private val mediaId = "v0300fg10000dc5easfog65huhc43pc0"
    private val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)
    private val lowVideo = """{"width":3840,"height":2160,"play_addr":{"uri":"$mediaId","width":1024,"height":576,"url_list":["https://v26-web.douyinvod.com/low.mp4"]},"bit_rate":[{"gear_name":"normal_540_0","bit_rate":1564489,"play_addr":{"width":1024,"height":576,"url_list":["https://v26-web.douyinvod.com/low.mp4"]}}]}"""

    @Test fun discoversActual4k720And1080WhenDetailOnlyReturnsLowQuality() = runBlocking {
        val client = playbackClient { request ->
            val original = request.url.encodedPath == "/original.mp4"
            val range = request.header("Range").orEmpty()
            val bytes = when {
                original && range.startsWith("bytes=0-") -> sourceHeader()
                original && range.startsWith("bytes=1601449728-") -> movie(3840, 2160)
                request.url.encodedPath == "/720p.mp4" -> box("ftyp", ByteArray(16)) + movie(1280, 720)
                !original -> box("ftyp", ByteArray(16)) + movie(1920, 1080)
                else -> error("unexpected seek: $range")
            }
            val start = range.substringAfter("bytes=").substringBefore('-').toLong()
            response(request, 206, bytes).newBuilder()
                .header("Content-Range", "bytes $start-${start + bytes.size - 1}/${if (original) 1601725855L else bytes.size.toLong()}")
                .build()
        }

        val result = DouyinParser(client).parse(link)

        assertTrue("expected video success: $result", result is ParseResult.Success)
        val variants = (result as ParseResult.Success).video.variants
        assertEquals(listOf("4K", "1080P", "720P", "576P"), variants.map { it.label })
        assertEquals("https://v99-coldx.douyinvod.com/original.mp4", variants.first().videoUrl)
        assertFalse(variants.any { it.label.startsWith("2K") })
        assertTrue(variants.all { !it.videoUrl.contains("playwm") })
    }

    @Test fun discoversOriginalMotionPhotoQualityWhenDetailAdvertisesOnly720p() = runBlocking {
        val noteId = "7719397545487826362"
        val motionId = "v1e00fgi0000dcgcu9fog65vfjancuo0"
        val motionUrl = "https://v99-coldx.douyinvod.com/motion-original.mp4"
        val detail = """{"status_code":0,"aweme_detail":{"aweme_id":"$noteId","images":[{"url_list":["https://p3.douyinpic.com/static.jpg"]},{"url_list":["https://p3.douyinpic.com/live.jpg"],"video":{"width":720,"height":960,"play_addr":{"uri":"$motionId","width":720,"height":960,"url_list":["https://v99-coldx.douyinvod.com/motion-720.mp4"]},"bit_rate":[{"gear_name":"normal_720_0","bit_rate":679016,"play_addr":{"width":720,"height":960,"url_list":["https://v99-coldx.douyinvod.com/motion-720.mp4"]}}]}}]}}"""
        val mp4 = box("ftyp", ByteArray(16)) + movie(1440, 1920)
        val requestedRatios = mutableListOf<String?>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            when (request.url.host) {
                "www.iesdouyin.com" -> response(request, 200, "<html>slides shell</html>")
                "www.douyin.com" -> response(request, 200, """{"aweme_details":null,"status_code":0}""")
                "api.amemv.com" -> response(request, 200, detail)
                "aweme.snssdk.com" -> {
                    requestedRatios += request.url.queryParameter("ratio")
                    response(request, 302, byteArrayOf()).newBuilder()
                        .header("Location", motionUrl)
                        .build()
                }
                "v99-coldx.douyinvod.com" -> responseBytes(request, 206, mp4).newBuilder()
                    .header("Content-Range", "bytes 0-${mp4.lastIndex}/${mp4.size}")
                    .build()
                else -> error("Unexpected host: ${request.url.host}")
            }
        }.build()

        val result = DouyinParser(client).parse(
            VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/slides/$noteId/"), noteId)
        ) as ParseResult.Success

        val motion = result.video.images[1].motionVariants
        assertTrue("the original-quality route should be probed", "default" in requestedRatios)
        assertEquals(listOf("2K", "720P"), motion.map { it.label })
        assertEquals(motionUrl, motion.first().videoUrl)
    }

    @Test fun doesNotLabelDownscaledResponsesUsingRequestedRatiosOrSourceDimensions() = runBlocking {
        val client = playbackClient { request ->
            val bytes = box("ftyp", ByteArray(16)) + movie(1920, 1080)
            response(request, 206, bytes).newBuilder().header("Content-Range", "bytes 0-${bytes.size - 1}/${bytes.size}").build()
        }
        val result = DouyinParser(client).parse(link) as ParseResult.Success
        assertEquals(listOf("1080P", "576P"), result.video.variants.map { it.label })
    }

    @Test fun keepsExistingVideoWhenPlaybackProbesFail() = runBlocking {
        val result = DouyinParser(playbackClient { response(it, 503, byteArrayOf()) }).parse(link)
        assertTrue(result is ParseResult.Success)
        val variants = (result as ParseResult.Success).video.variants
        assertEquals(1, variants.size)
        assertEquals("https://v26-web.douyinvod.com/low.mp4", variants.single().videoUrl)
    }

    @Test fun doesNotFollowPlaybackRedirectToUnapprovedHost() = runBlocking {
        var unexpectedHost = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            when (r.url.host) {
                "www.iesdouyin.com" -> response(r, 200, page(lowVideo).toByteArray())
                "api.amemv.com" -> response(r, 404, byteArrayOf())
                "aweme.snssdk.com" -> response(r, 302, byteArrayOf()).newBuilder().header("Location", "https://evil.example/media.mp4").build()
                else -> { unexpectedHost = true; response(r, 500, byteArrayOf()) }
            }
        }.build()
        val result = DouyinParser(client).parse(link)
        assertTrue(result is ParseResult.Success)
        assertEquals(1, (result as ParseResult.Success).video.variants.size)
        assertFalse(unexpectedHost)
    }

    @Test fun supplementsHigherDetailEvenWhenPageAlreadyHasTwoQualitiesAndDetailHasSameCount() = runBlocking {
        val share = """{"play_addr":{"url_list":["https://v3.douyinvod.com/720.mp4"]},"bit_rate":[${quality(1080)},${quality(720)}]}"""
        val detail = """{"status_code":0,"aweme_detail":{"aweme_id":"$id","video":{"bit_rate":[${quality(2160)},${quality(1080)}]}}}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            response(r, 200, (if (r.url.host == "api.amemv.com") detail else page(share)).toByteArray())
        }.build()
        val result = DouyinParser(client).parse(link) as ParseResult.Success
        assertEquals(listOf("4K", "1080P", "720P"), result.video.variants.map { it.label })
    }

    @Test fun seeksPastLargeAudioTablesToReadVideoDimensions() = runBlocking {
        val audioTrack = box("trak", box("tkhd", ByteArray(84)) + box("mdia", ByteArray(160000)))
        val bytes = box("ftyp", ByteArray(16)) + box("moov", audioTrack + box("trak", box("tkhd", ByteBuffer.allocate(84).apply {
            position(76); putInt(1280 shl 16); putInt(720 shl 16)
        }.array())))
        val client = playbackClient { request ->
            val start = request.header("Range")!!.substringAfter("bytes=").substringBefore('-').toInt()
            val end = minOf(start + 128 * 1024, bytes.size)
            response(request, 206, bytes.copyOfRange(start, end)).newBuilder()
                .header("Content-Range", "bytes " + start + "-" + (end - 1) + "/" + bytes.size).build()
        }
        val result = DouyinParser(client).parse(link) as ParseResult.Success
        assertEquals(listOf("720P", "576P"), result.video.variants.map { it.label })
    }

    @Test fun rejectsTruncatedAndOverflowingMp4Boxes() {
        assertNull(readMp4Dimensions(ByteArray(7)))
        assertNull(readMp4Dimensions(ByteBuffer.allocate(16).putInt(1).put("moov".toByteArray()).putLong(-1).array()))
        assertNull(readMp4Dimensions(box("moov", byteArrayOf(1, 2, 3))))
    }

    private fun playbackClient(mediaResponse: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val r = chain.request()
            when (r.url.host) {
                "www.iesdouyin.com" -> response(r, 200, page(lowVideo).toByteArray())
                "api.amemv.com" -> response(r, 200, """{"status_code":0,"aweme_detail":{"aweme_id":"$id","video":$lowVideo}}""".toByteArray())
                "aweme.snssdk.com" -> {
                    assertEquals(mediaId, r.url.queryParameter("video_id"))
                    assertEquals("identity", r.header("Accept-Encoding"))
                    val ratio = r.url.queryParameter("ratio")
                    val name = when (ratio) { "default" -> "original"; "720p" -> "720p"; else -> "1080p" }
                    response(r, 302, byteArrayOf()).newBuilder().header("Location", "https://v99-coldx.douyinvod.com/$name.mp4").build()
                }
                "v99-coldx.douyinvod.com" -> mediaResponse(r)
                else -> error("unexpected host ${r.url.host}")
            }
        }).build()

    private fun page(video: String) = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"真实播放流清晰度回归","video":$video}]}}</script>"""
    private fun quality(edge: Int) = """{"gear_name":"normal_${edge}_0","play_addr":{"width":${edge * 16 / 9},"height":$edge,"url_list":["https://v3.douyinvod.com/$edge.mp4"]}}"""
    private fun response(r: Request, code: Int, bytes: ByteArray) = Response.Builder().request(r)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(bytes.toResponseBody()).build()
    private fun response(request: Request, code: Int, body: String) = responseBytes(request, code, body.toByteArray())
    private fun responseBytes(request: Request, code: Int, body: ByteArray) = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()
    private fun box(type: String, payload: ByteArray) = ByteBuffer.allocate(8 + payload.size)
        .putInt(8 + payload.size).put(type.toByteArray(Charsets.US_ASCII)).put(payload).array()
    private fun movie(width: Int, height: Int): ByteArray {
        val track = ByteBuffer.allocate(84).apply { position(76); putInt(width shl 16); putInt(height shl 16) }.array()
        return box("moov", box("trak", box("tkhd", track)))
    }
    private fun sourceHeader() = box("ftyp", ByteArray(24)) + box("free", byteArrayOf()) +
        ByteBuffer.allocate(8).putInt(1601449688).put("mdat".toByteArray(Charsets.US_ASCII)).array()
}
