package com.example.videoparser.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class BilibiliCookiesTest {
    @Test fun keepsOnlyRequiredAccountCookiesAndPreservesEncodedValues() {
        val filtered = BilibiliCookies.sanitize(
            "buvid3=device-value; SESSDATA=abc%2Fdef==; bili_jct=csrf; DedeUserID=123; tracking=discard"
        )

        assertEquals("SESSDATA=abc%2Fdef==; bili_jct=csrf; DedeUserID=123", filtered)
    }

    @Test fun convertsOnlySanitizedAccountCookiesForTheOfficialBilibiliWebViewDomain() {
        val cookies = BilibiliCookies.webViewSetCookieHeaders(
            "SESSDATA=abc%2Fdef==; bili_jct=csrf; DedeUserID=123; tracking=discard"
        )

        assertEquals(
            listOf(
                "SESSDATA=abc%2Fdef==; Domain=bilibili.com; Path=/; Secure; HttpOnly",
                "bili_jct=csrf; Domain=bilibili.com; Path=/; Secure; HttpOnly",
                "DedeUserID=123; Domain=bilibili.com; Path=/; Secure; HttpOnly"
            ),
            cookies
        )
        assertTrue(cookies.none { it.contains("tracking") })
    }

    @Test fun rejectsCookieHeadersWithoutSessionOrWithHeaderInjection() {
        assertNull(BilibiliCookies.sanitize("bili_jct=csrf; DedeUserID=123"))
        assertNull(BilibiliCookies.sanitize("SESSDATA=valid\r\nX-Injected=yes"))
    }

    @Test fun loginStatusAcceptsOnlyValidatedPlatformSession() {
        val verifiedClient = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            assertEquals("SESSDATA=valid", chain.request().header("Cookie"))
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"code":0,"data":{"isLogin":true}}""".toResponseBody("application/json".toMediaType()))
                .build()
        }).build()
        val staleClient = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"code":0,"data":{"isLogin":false}}""".toResponseBody("application/json".toMediaType()))
                .build()
        }).build()

        assertEquals(SessionCheck.VALID, BilibiliSessionStore.checkSession("SESSDATA=valid", verifiedClient))
        assertEquals(SessionCheck.EXPIRED, BilibiliSessionStore.checkSession("SESSDATA=stale", staleClient))
    }

    @Test fun onlyAuthoritativeResponsesExpireASession() {
        fun check(code: Int, json: String) = BilibiliSessionStore.checkSession("SESSDATA=test", OkHttpClient.Builder().addInterceptor {
            Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .body(json.toResponseBody("application/json".toMediaType())).build()
        }.build())
        assertEquals(SessionCheck.EXPIRED, check(200, """{"code":-101}"""))
        for ((status, body) in listOf(503 to "", 403 to "", 200 to "{}", 200 to "invalid", 200 to """{"code":0,"data":{"isLogin":"no"}}""")) {
            assertEquals(SessionCheck.UNAVAILABLE, check(status, body))
        }
        assertEquals(SessionCheck.UNAVAILABLE, BilibiliSessionStore.checkSession("SESSDATA=test",
            OkHttpClient.Builder().addInterceptor { throw java.io.IOException("offline") }.build()))
    }
}
