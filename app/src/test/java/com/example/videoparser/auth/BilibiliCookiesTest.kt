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

        assertTrue(BilibiliSessionStore.isValid("SESSDATA=valid", verifiedClient))
        assertFalse(BilibiliSessionStore.isValid("SESSDATA=stale", staleClient))
    }
}
