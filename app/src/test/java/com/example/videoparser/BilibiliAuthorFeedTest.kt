package com.example.videoparser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.videoparser.auth.BilibiliFingerprint
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.coroutines.runBlocking

class BilibiliAuthorFeedTest {
    private val mid = "3537107247172282"

    @Test fun decodesPublicVideosAndKeepsPageCursor() {
        val json = """{"code":0,"data":{"page":{"pn":1,"ps":2,"count":3},"list":{"vlist":[
            {"mid":"$mid","bvid":"BV1dhCWzHEzx","title":"公开视频","author":"困雀雀","pic":"//i0.hdslb.com/bfs/archive/test.jpg"},
            {"mid":"$mid","bvid":"bad id","title":"无效作品","author":"困雀雀","pic":"https://evil.example/cover.jpg"},
            {"mid":"12345","bvid":"BV1dhCWzHEzy","title":"其他作者作品","author":"其他作者","pic":"https://i0.hdslb.com/other.jpg"}
        ]}}}"""

        val page = decodeBilibiliAuthorPage(json, mid)

        assertNotNull(page)
        assertEquals(1, page!!.posts.size)
        assertEquals("BV1dhCWzHEzx", page.posts.single().id)
        assertEquals("困雀雀", page.posts.single().author)
        assertEquals("https://www.bilibili.com/video/BV1dhCWzHEzx/", page.posts.single().url)
        assertEquals("https://i0.hdslb.com/bfs/archive/test.jpg", page.posts.single().coverUrl)
        assertEquals("1", page.cursor)
        assertTrue(page.hasMore)
        assertNull(page.error)
    }

    @Test fun reportsLoginAndRiskFailuresInsteadOfTreatingThemAsAnEmptyCompletedFeed() {
        val login = decodeBilibiliAuthorPage("""{"code":-101,"message":"not logged in"}""", mid)
        assertEquals("0", login?.cursor)
        assertTrue(login?.error.orEmpty().contains("登录"))
        assertFalse(login?.hasMore ?: true)
        val malformed = decodeBilibiliAuthorPage("""{"code":0,"data":{}}""", mid)
        assertNull(malformed)
    }

    @Test fun reportsWbiRejectionAsOfficialVerificationRequired() {
        val page = decodeBilibiliAuthorPage("""{"code":-401,"message":"非法访问"}""", mid)
        assertTrue(page?.error.orEmpty().contains("官方页面"))
        assertTrue(page?.error.orEmpty().contains("-401"))
        assertFalse(page?.hasMore ?: true)
    }

    @Test fun decodesFallbackArchiveShapeAndPagination() {
        val json = """{"code":0,"data":{"page":{"num":2,"size":30,"total":75},"archives":[
            {"mid":"$mid","bvid":"BV1dhCWzHEzx","title":"备用接口视频","author":"困雀雀"}
        ]}}"""

        val page = decodeBilibiliAuthorPage(json, mid)

        assertEquals(1, page?.posts?.size)
        assertEquals("BV1dhCWzHEzx", page?.posts?.single()?.id)
        assertEquals("2", page?.cursor)
        assertTrue(page?.hasMore ?: false)
    }

    @Test fun readsTheOfficialSeriesFallbackWithoutDependingOnTheWebViewScriptBridge() = runBlocking {
        val fingerprint = BilibiliFingerprint(
            "01234567-89AB-CDEF-0123-456789ABCDEF77385infoc",
            "01234567-89AB-CDEF-0123-456789ABCDEF77385-126121710-AAAAAAAAAAAAAAAAAAAAAA=="
        )
        val body = """{"code":0,"data":{"page":{"pn":1,"ps":30,"count":1},"archives":[
            {"mid":"$mid","bvid":"BV1dhCWzHEzx","title":"直连备用读取","author":"困雀雀"}
        ]}}"""
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests++
            assertEquals("api.bilibili.com", request.url.host)
            assertEquals("/x/series/recArchivesByKeywords", request.url.encodedPath)
            assertEquals(mid, request.url.queryParameter("mid"))
            assertEquals("1", request.url.queryParameter("pn"))
            assertEquals("30", request.url.queryParameter("ps"))
            assertEquals("test-user-agent", request.header("User-Agent"))
            assertEquals("https://space.bilibili.com/$mid/video", request.header("Referer"))
            assertEquals(
                "buvid3=${fingerprint.buvid3}; buvid4=${fingerprint.buvid4}; SESSDATA=test-session",
                request.header("Cookie")
            )
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType())).build()
        }.build()

        val result = requestBilibiliAuthorFeedPage(
            client = client,
            mid = mid,
            pageNumber = 1,
            userAgent = "test-user-agent",
            fingerprint = fingerprint,
            rawCookie = "SESSDATA=test-session; untrusted=drop-me"
        )

        assertEquals(1, requests)
        assertEquals("BV1dhCWzHEzx", result.page?.posts?.single()?.id)
        assertTrue(result.page?.hasMore == false)
        assertNull(result.error)
    }

    @Test fun retriesTransientFailureOnTheSameOfficialFallbackRequest() = runBlocking {
        val fingerprint = BilibiliFingerprint("01234567-89AB-CDEF-0123-456789ABCDEF77385infoc", null)
        val body = """{"code":0,"data":{"page":{"pn":1,"ps":30,"count":0},"archives":[]}}"""
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            attempts++
            val (status, responseBody) = if (attempts == 1) 503 to "temporarily unavailable" else 200 to body
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                .message(if (status == 200) "OK" else "Unavailable")
                .body(responseBody.toResponseBody("application/json; charset=utf-8".toMediaType())).build()
        }.build()

        val result = requestBilibiliAuthorFeedPage(
            client = client,
            mid = mid,
            pageNumber = 1,
            userAgent = "test-user-agent",
            fingerprint = fingerprint,
            rawCookie = null
        )

        assertEquals(2, attempts)
        assertNotNull(result.page)
        assertNull(result.error)
    }

    @Test fun fallsBackToTheLegacyOfficialListWhenTheSeriesEndpointIsUnavailable() = runBlocking {
        val body = """{"code":0,"data":{"page":{"pn":1,"ps":30,"count":1},"archives":[
            {"mid":"$mid","bvid":"BV1dhCWzHEzx","title":"旧版列表接口","author":"困雀雀"}
        ]}}"""
        val paths = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            paths += request.url.encodedPath
            assertEquals("api.bilibili.com", request.url.host)
            assertEquals(null, request.header("Cookie"))
            val (status, responseBody) = if (paths.size == 1) 412 to "verification required" else 200 to body
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                .message(if (status == 200) "OK" else "Precondition Failed")
                .body(responseBody.toResponseBody("application/json; charset=utf-8".toMediaType())).build()
        }.build()

        val result = requestBilibiliAuthorFeedPage(
            client = client,
            mid = mid,
            pageNumber = 1,
            userAgent = "test-user-agent",
            fingerprint = null,
            rawCookie = "not-allowed=discard-me"
        )

        assertEquals(listOf("/x/series/recArchivesByKeywords", "/x/space/arc/search"), paths)
        assertEquals("BV1dhCWzHEzx", result.page?.posts?.single()?.id)
        assertNull(result.error)
    }
}
