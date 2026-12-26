package com.example.videoparser.parser.bilibili

import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.VideoPlatform
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class BilibiliParserTest {
    @Test fun resolvesMobileBilibiliSpaceShortLinkAsAProfileWithoutVideoApiCalls() = runBlocking {
        val mid = "3537107247172282"
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            assertEquals("b23.tv", chain.request().url.host)
            response(chain.request(), 302, "")
                .newBuilder().header("Location", "https://m.bilibili.com/space/$mid?plat_id=1&share_from=space").build()
        }.build()

        val result = BilibiliParser(client).parse(VideoLink.parse("https://b23.tv/Pj880f6").getOrThrow())

        assertEquals(ParseResult.Profile(VideoPlatform.BILIBILI, mid), result)
        assertEquals(1, requests)
    }

    @Test fun retriesTemporaryApiFailuresWithinTheFirstParseCall() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        val viewJson = """{"code":0,"data":{"bvid":"$bvid","cid":44352471789,"title":"首次请求重试","owner":{"name":"测试作者"}}}"""
        val mediaUrl = "https://upos-sz-mirrorhw.bilivideo.com/video/480p.mp4"
        val playJson = """{"code":0,"data":{"quality":32,"accept_quality":[32],"accept_description":["清晰 480P"],"durl":[{"url":"$mediaUrl","backup_url":[]}]}}"""
        val attempts = mutableMapOf<String, Int>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val attempt = (attempts[path] ?: 0) + 1
            attempts[path] = attempt
            when {
                path == "/x/web-interface/view" && attempt == 1 -> response(request, 503, "temporarily unavailable")
                path == "/x/web-interface/view" -> response(request, 200, viewJson)
                path == "/x/player/playurl" && attempt == 1 -> response(request, 429, "rate limited")
                path == "/x/player/playurl" -> response(request, 200, playJson)
                else -> error("Unexpected request: $path")
            }
        }).build()
        val link = VideoLink(VideoPlatform.BILIBILI, URI("https://www.bilibili.com/video/$bvid/"), bvid)

        val result = BilibiliParser(client).parse(link)

        assertTrue("expected first-try parsing to recover automatically but got $result", result is ParseResult.Success)
        assertEquals(mapOf("/x/web-interface/view" to 2, "/x/player/playurl" to 2), attempts)
        assertEquals(mediaUrl, (result as ParseResult.Success).video.variants.single().videoUrl)
    }

    @Test fun doesNotRepeatSuccessfulHttpResponseWhenPayloadCannotBeDecoded() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        var viewRequests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.encodedPath == "/x/web-interface/view") {
                viewRequests++
                response(chain.request(), 200, "<html>not json</html>")
            } else error("No media request should follow a malformed view response")
        }.build()

        val result = BilibiliParser(client).parse(
            VideoLink(VideoPlatform.BILIBILI, URI("https://www.bilibili.com/video/$bvid/"), bvid)
        )

        assertTrue(result is com.example.videoparser.model.ParseResult.Failure)
        assertEquals(1, viewRequests)
    }

    @Test fun retriesTemporaryShortLinkFailureWithinTheFirstParseCall() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        val viewJson = """{"code":0,"data":{"bvid":"$bvid","cid":44352471789,"title":"短链自动重试","owner":{"name":"测试作者"}}}"""
        val mediaUrl = "https://upos-sz-mirrorhw.bilivideo.com/video/480p.mp4"
        val playJson = """{"code":0,"data":{"quality":32,"accept_quality":[32],"accept_description":["清晰 480P"],"durl":[{"url":"$mediaUrl","backup_url":[]}]}}"""
        var shortLinkAttempts = 0
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            when {
                request.url.host == "b23.tv" -> {
                    shortLinkAttempts++
                    if (shortLinkAttempts == 1) response(request, 503, "temporarily unavailable")
                    else response(request, 302, "").newBuilder()
                        .header("Location", "https://www.bilibili.com/video/$bvid/")
                        .build()
                }
                request.url.encodedPath == "/x/web-interface/view" -> response(request, 200, viewJson)
                request.url.encodedPath == "/x/player/playurl" -> response(request, 200, playJson)
                else -> error("Unexpected request: ${request.url}")
            }
        }).build()
        val link = VideoLink(VideoPlatform.BILIBILI, URI("https://b23.tv/example"), null)

        val result = BilibiliParser(client).parse(link)

        assertTrue("expected short-link retry to recover during the first parse call but got $result", result is ParseResult.Success)
        assertEquals(2, shortLinkAttempts)
    }

    @Test fun exposesEveryAcceptedDownloadQualityWithItsOwnSafeMirrors() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        val viewJson = """{"code":0,"data":{"bvid":"$bvid","cid":44352471789,"title":"公开测试视频","owner":{"name":"公开作者"}}}"""
        val quality64Url = "https://upos-sz-mirrorhw.bilivideo.com/video/720p.mp4?quality=64"
        val quality32Url = "https://upos-sz-estghw.bilivideo.com/video/480p.mp4?quality=32"
        val backupOne = "https://upos-sz-mirrorhw.bilivideo.com/video/480p-backup-one.mp4?source=one"
        val backupTwo = "https://upos-sz-mirrorhwb.bilivideo.com/video/480p-backup-two.mp4?source=two"
        val quality16Url = "https://upos-sz-mirrorhw.bilivideo.com/video/360p.mp4?quality=16"
        val playResponses = mapOf(
            32 to """{"code":0,"data":{"quality":32,"accept_quality":[64,32,16],"accept_description":["高清 720P","清晰 480P","流畅 360P"],"durl":[{"url":"$quality32Url","backup_url":["$backupOne","$backupTwo","https://untrusted.example/video.mp4"]}]}}""",
            64 to """{"code":0,"data":{"quality":64,"accept_quality":[64,32,16],"accept_description":["高清 720P","清晰 480P","流畅 360P"],"durl":[{"url":"$quality64Url","backup_url":[]}]}}""",
            16 to """{"code":0,"data":{"quality":16,"accept_quality":[64,32,16],"accept_description":["高清 720P","清晰 480P","流畅 360P"],"durl":[{"url":"$quality16Url","backup_url":[]}]}}"""
        )
        val requestedQualities = mutableListOf<Int>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val body = when (request.url.encodedPath) {
                "/x/web-interface/view" -> viewJson
                "/x/player/playurl" -> {
                    val quality = request.url.queryParameter("qn")!!.toInt()
                    requestedQualities += quality
                    playResponses.getValue(quality)
                }
                else -> error("Unexpected request: ${request.url.encodedPath}")
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }).build()

        val link = VideoLink(VideoPlatform.BILIBILI, URI("https://www.bilibili.com/video/$bvid/"), bvid)
        val result = BilibiliParser(client).parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val variants = (result as ParseResult.Success).video.variants
        assertEquals(listOf("高清 720P", "清晰 480P", "流畅 360P"), variants.map { it.label })
        assertEquals(listOf(quality64Url, quality32Url, quality16Url), variants.map { it.videoUrl })
        assertEquals(listOf(backupOne, backupTwo), variants[1].fallbackVideoUrls)
        assertEquals("https://www.bilibili.com/video/$bvid/", variants[1].refererUrl)
        assertNotNull(variants[0].label)
        assertEquals(listOf(32, 64, 16), requestedQualities)
    }

    @Test fun usesAccountCookieAndReturnsDashAudioForHighestAvailableQuality() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        val videoUrl = "https://upos-sz-mirrorhw.bilivideo.com/video/4k.m4s"
        val videoBackup = "https://upos-sz-mirrorhwb.bilivideo.com/video/4k-backup.m4s"
        val audioUrl = "https://upos-sz-mirrorhw.bilivideo.com/audio/aac.m4s"
        val viewJson = """{"code":0,"data":{"bvid":"$bvid","cid":44352471789,"title":"高画质测试","owner":{"name":"公开视频作者"}}}"""
        val playJson = """{"code":0,"data":{"quality":125,"accept_quality":[125],"accept_description":["超清 4K"],"dash":{"video":[{"id":125,"bandwidth":8000000,"baseUrl":"$videoUrl","backupUrl":["$videoBackup"]}],"audio":[{"id":30280,"bandwidth":192000,"baseUrl":"$audioUrl","backupUrl":[]}]}}}"""
        var apiRequests = 0
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            if (request.url.host == "api.bilibili.com") {
                apiRequests++
                assertEquals("SESSDATA=protected; bili_jct=csrf", request.header("Cookie"))
            }
            val body = when (request.url.encodedPath) {
                "/x/web-interface/view" -> viewJson
                "/x/player/playurl" -> {
                    assertEquals("4048", request.url.queryParameter("fnval"))
                    assertEquals("1", request.url.queryParameter("fourk"))
                    playJson
                }
                else -> error("Unexpected request: ${request.url.encodedPath}")
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }).build()
        val link = VideoLink(VideoPlatform.BILIBILI, URI("https://www.bilibili.com/video/$bvid/"), bvid)

        val result = BilibiliParser(client, "SESSDATA=protected; bili_jct=csrf").parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val variant = (result as ParseResult.Success).video.variants.single()
        assertEquals("超清 4K", variant.label)
        assertEquals(videoUrl, variant.videoUrl)
        assertEquals(listOf(videoBackup), variant.fallbackVideoUrls)
        assertEquals(audioUrl, variant.audioUrl)
        assertEquals(2, apiRequests)
    }

    @Test fun labelsDashFromReturnedVideoTrackInsteadOfHigherTopLevelRequest() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        val viewJson = """{"code":0,"data":{"bvid":"$bvid","cid":44352471789,"title":"实际档位测试","owner":{"name":"作者"}}}"""
        val playJson = """{"code":0,"data":{"quality":64,"accept_quality":[64],"accept_description":["高清 720P"],"dash":{"video":[{"id":32,"bandwidth":900000,"baseUrl":"https://upos-sz-mirrorhw.bilivideo.com/video/480p.m4s"}],"audio":[{"bandwidth":128000,"baseUrl":"https://upos-sz-mirrorhw.bilivideo.com/audio/aac.m4s"}]}}}"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val body = when (chain.request().url.encodedPath) {
                "/x/web-interface/view" -> viewJson
                "/x/player/playurl" -> playJson
                else -> error("Unexpected request: ${chain.request().url.encodedPath}")
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }).build()
        val link = VideoLink(VideoPlatform.BILIBILI, URI("https://www.bilibili.com/video/$bvid/"), bvid)

        val result = BilibiliParser(client).parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val variant = (result as ParseResult.Success).video.variants.single()
        assertEquals("清晰 480P", variant.label)
        assertEquals("bilibili-$bvid-32", variant.id)
    }

    @Test fun reusesEveryActualDashTrackWithoutRedundantQualityRequests() = runBlocking {
        val bvid = "BV1dhCWzHEzx"
        val view = """{"code":0,"data":{"cid":42,"title":"完整 DASH"}}"""
        val play = """{"code":0,"data":{"quality":80,"accept_quality":[120,80],"accept_description":["4K","超清 1080P"],"dash":{"video":[{"id":120,"baseUrl":"https://v.bilivideo.com/4k.m4s"},{"id":80,"baseUrl":"https://v.bilivideo.com/1080.m4s"}],"audio":[{"bandwidth":192000,"baseUrl":"https://v.bilivideo.com/audio.m4s"}]}}}"""
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            response(chain.request(), 200, if (chain.request().url.encodedPath.endsWith("view")) view else play)
        }.build()
        val result = BilibiliParser(client).parse(VideoLink(VideoPlatform.BILIBILI, URI("https://www.bilibili.com/video/$bvid/"), bvid))
        assertTrue(result is ParseResult.Success)
        assertEquals(2, requests)
        assertEquals(listOf("4K", "超清 1080P"), (result as ParseResult.Success).video.variants.map { it.label })
        assertTrue(result.video.variants.all { it.audioUrl == "https://v.bilivideo.com/audio.m4s" })
    }

    @Test fun preservesAllSegmentsAndDoesNotRepeatAnAlreadyDowngradedRequest() = runBlocking {
        val id = "BV1dhCWzHEzx"
        val qualities = mutableListOf<String?>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("view")) """{"code":0,"data":{"cid":42,"title":"两段"}}""" else {
                qualities.add(req.url.queryParameter("qn"))
                """{"code":0,"data":{"quality":16,"accept_quality":[32,16],"durl":[{"order":2,"url":"https://v.bilivideo.com/b.mp4"},{"order":1,"url":"https://v.bilivideo.com/a.mp4","backup_url":["https://v.bilivideo.com/a2.mp4"]}]}}"""
            }
            response(req, 200, body)
        }.build()
        val result = BilibiliParser(client).parse(VideoLink.parse("https://www.bilibili.com/video/$id").getOrThrow()) as ParseResult.Success
        assertEquals(listOf("32"), qualities)
        assertEquals(listOf(listOf("https://v.bilivideo.com/a.mp4", "https://v.bilivideo.com/a2.mp4"), listOf("https://v.bilivideo.com/b.mp4")), result.video.variants.single().segments)
    }

    private fun response(request: okhttp3.Request, code: Int, body: String) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 302) "Found" else "OK")
        .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        .build()
}
