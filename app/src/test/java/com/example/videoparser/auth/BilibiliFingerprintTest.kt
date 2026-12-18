package com.example.videoparser.auth

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliFingerprintTest {
    private val buvid3 = "01234567-89AB-CDEF-0123-456789ABCDEF77385infoc"
    private val buvid4 = "01234567-89AB-CDEF-0123-456789ABCDEF77385-126121710-AAAAAAAAAAAAAAAAAAAAAA=="

    @Test
    fun fetchesOfficialAnonymousFingerprintWithoutForwardingAccountCookies() {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            assertEquals("api.bilibili.com", request.url.host)
            assertEquals("/x/frontend/finger/spi", request.url.encodedPath)
            assertEquals("https://space.bilibili.com/", request.header("Referer"))
            assertEquals("test-webview-user-agent", request.header("User-Agent"))
            assertNull(request.header("Cookie"))
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(
                    """{"code":0,"data":{"b_3":"$buvid3","b_4":"$buvid4"}}"""
                        .toResponseBody()
                )
                .build()
        }).build()

        val fingerprint = BilibiliFingerprintProvider.fetch(client, "test-webview-user-agent")

        assertNotNull(fingerprint)
        assertEquals(buvid3, fingerprint!!.buvid3)
        assertEquals(
            listOf(
                "buvid3=$buvid3; Domain=bilibili.com; Path=/; Secure",
                "buvid4=$buvid4; Domain=bilibili.com; Path=/; Secure"
            ),
            fingerprint.webViewSetCookieHeaders()
        )
    }

    @Test
    fun rejectsMalformedOrUnsuccessfulFingerprintResponses() {
        assertNull(BilibiliFingerprintProvider.decode("""{"code":-352,"data":{}}"""))
        assertNull(BilibiliFingerprintProvider.decode("""{"code":0,"data":{"b_3":"bad; Domain=evil.test"}}"""))
        assertTrue(
            BilibiliFingerprintProvider.decode(
                """{"code":0,"data":{"b_3":"$buvid3"}}"""
            )!!.webViewSetCookieHeaders().single().startsWith("buvid3=")
        )
    }
}
