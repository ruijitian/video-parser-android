package com.example.videoparser.parser.pixiv

import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseFailure
import com.example.videoparser.model.ParseResult
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class PixivParserTest {
    private val artworkId = "153165831"
    private val novelId = "27465100"

    private fun link(raw: String) = VideoLink.parse(raw).getOrThrow()
    private fun response(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("Test response")
        .body(body.toResponseBody("application/json".toMediaType())).build()

    private fun body(id: String, type: String, extra: String = "") = when (type) {
        "ILLUST" -> """{"error":false,"body":{"illustId":"$id","illustTitle":"天地自从容","userName":"落花入梦","xRestrict":0,"pageCount":1$extra}}"""
        else -> """{"error":false,"body":{"id":"$id","title":"Public novel","userName":"Author","xRestrict":0,"isLoginOnly":false,"content":"A public story."$extra}}"""
    }

    @Test fun parsesOriginalArtworkPagesFromPixivEndpoints() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val payload = if (request.url.encodedPath.endsWith("/pages")) {
                """{"error":false,"message":"","body":[{"urls":{"small":"https://i.pximg.net/c/540x540/a.jpg","original":"https://i.pximg.net/img-original/a.png"},"width":1440,"height":1080}]}"""
            } else body(artworkId, "ILLUST")
            response(request, 200, payload)
        }.build()

        val result = PixivParser(client).parse(link("https://www.pixiv.net/artworks/$artworkId?utm_source=share"))

        assertTrue(result.toString(), result is ParseResult.Success)
        val info = (result as ParseResult.Success).video
        assertEquals("PIXIV", info.platform.name)
        assertEquals("天地自从容", info.title)
        assertEquals("https://i.pximg.net/img-original/a.png", info.images.single().url)
        assertEquals("https://i.pximg.net/c/540x540/a.jpg", info.images.single().previewUrl)
        assertEquals(1440, info.images.single().width)
        assertTrue(info.images.single().motionVariants.isEmpty())
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.url.host == "www.pixiv.net" })
        assertTrue(requests.none { it.url.queryParameter("utm_source") != null })
        assertTrue(requests.none { it.header("Cookie") != null })
    }

    @Test fun parsesNovelTextWithProvidedPixivSessionCookie() = runBlocking {
        var request: Request? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            request = chain.request()
            response(chain.request(), 200, body(novelId, "NOVEL"))
        }.build()

        val result = PixivParser(client).parse(
            link("https://www.pixiv.net/novel/show.php?id=$novelId"),
            "device_token=device; PHPSESSID=user%3Asecret; tracking=discard"
        )

        assertTrue(result.toString(), result is ParseResult.Success)
        assertEquals("A public story.", (result as ParseResult.Success).video.novelText)
        assertEquals("PHPSESSID=user%3Asecret; device_token=device", request?.header("Cookie"))
        assertEquals("www.pixiv.net", request?.url?.host)
    }

    @Test fun preservesPixivAgeGateAsLoginRequiredInsteadOfReturningEmptyDocument() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            response(
                chain.request(),
                200,
                """{"error":false,"body":{"id":"$novelId","title":"Restricted","userName":"Author","xRestrict":1,"isLoginOnly":true,"content":null}}"""
            )
        }.build()

        assertEquals(
            ParseResult.Failure(ParseFailure.LOGIN_REQUIRED),
            PixivParser(client).parse(link("https://www.pixiv.net/novel/show.php?id=$novelId"))
        )
    }

    @Test fun pixivCookieSanitizerAllowsOnlyRequiredSafeCookieFields() {
        assertEquals(
            "PHPSESSID=user%3Asecret; device_token=device",
            sanitizePixivCookie("tracking=discard; PHPSESSID=user%3Asecret; device_token=device")
        )
        assertNull(sanitizePixivCookie("device_token=device"))
        assertNull(sanitizePixivCookie("PHPSESSID=bad\r\nAuthorization: secret"))
    }

    @Test fun pixivLoginSessionMergesAllowedCookiesFromOfficialAccountAndArtworkOrigins() {
        assertEquals(
            "PHPSESSID=account%3Asecret; device_token=home-device",
            pixivCookieFromOfficialOrigins(
                homeCookie = "device_token=home-device; tracking=discard",
                accountCookie = "PHPSESSID=account%3Asecret; tracking=also-discard"
            )
        )
        assertNull(pixivCookieFromOfficialOrigins("device_token=only", "tracking=discard"))
    }

    @Test fun pixivCookieIsNotSubmittedBeforeExplicitUserConfirmation() {
        val rawCookie = "PHPSESSID=user%3Asecret; tracking=discard"

        assertNull(pixivCookieForExplicitSubmission(rawCookie, action = PixivLoginAction.PAGE_LOADED))
        assertEquals(
            "PHPSESSID=user%3Asecret",
            pixivCookieForExplicitSubmission(rawCookie, action = PixivLoginAction.USER_CONFIRMED)
        )
    }

    @Test fun novelPreviewIsLimitedWhileFullDocumentRemainsAvailableForSaving() {
        val fullText = "文".repeat(PIXIV_NOVEL_PREVIEW_LIMIT + 100)
        val preview = pixivNovelPreview(fullText)

        assertTrue(preview.startsWith("文".repeat(PIXIV_NOVEL_PREVIEW_LIMIT)))
        assertTrue(preview.endsWith("…预览已截断，完整内容可保存为 TXT。"))
        assertFalse(preview.contains("文".repeat(PIXIV_NOVEL_PREVIEW_LIMIT + 1)))
        assertEquals("短篇正文", pixivNovelPreview(" 短篇正文 "))
        assertEquals(PIXIV_NOVEL_PREVIEW_LIMIT + 100, fullText.length)
    }

    @Test fun neverSendsAnExistingCookieJarCookieWhenNoPixivSessionWasProvided() = runBlocking {
        val jar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            override fun loadForRequest(url: HttpUrl) =
                listOf(Cookie.Builder().name("session").value("private").domain(url.host).build())
        }
        val client = OkHttpClient.Builder().cookieJar(jar).addInterceptor { chain ->
            assertNull(chain.request().header("Cookie"))
            response(chain.request(), 200, body(novelId, "NOVEL"))
        }.build()

        assertTrue(PixivParser(client).parse(link("https://www.pixiv.net/novel/show.php?id=$novelId")) is ParseResult.Success)
    }
}
