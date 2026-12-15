package com.example.videoparser.download

import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class DownloadRequestsTest {
    @Test fun followsRelativeRedirectAndClosesIntermediateResponse() {
        val redirectBody = TrackingBody()
        val finalBody = TrackingBody()
        val requested = mutableListOf<String>()
        val validated = mutableListOf<String>()
        val client = client { request ->
            requested += request.url.toString()
            response(request, if (requested.size == 1) 302 else 200, if (requested.size == 1) redirectBody else finalBody)
                .newBuilder().header("Location", "/final").build()
        }
        client.executeMediaRequest("https://media.example/start", "下载地址", {
            validated += it
            URI(it)
        }, ::request, {}).use {
            assertEquals(200, it.code)
            assertTrue(redirectBody.closed)
            assertFalse(finalBody.closed)
        }
        assertEquals(listOf("https://media.example/start", "https://media.example/final"), requested)
        assertEquals(requested, validated)
        assertTrue(redirectBody.closed)
        assertTrue(finalBody.closed)
    }

    @Test fun rejectsUnapprovedRedirectBeforeRequestAndClosesBody() {
        val body = TrackingBody()
        var requests = 0
        val client = client { request ->
            requests++
            response(request, 302, body).newBuilder().header("Location", "https://unapproved.example/file").build()
        }
        assertThrows(IllegalArgumentException::class.java) {
            client.executeMediaRequest("https://media.example/start", "下载地址", {
                URI(it).also { uri -> require(uri.host == "media.example") }
            }, ::request, {})
        }
        assertEquals(1, requests)
        assertTrue(body.closed)
    }

    @Test fun boundsRedirectLoopAndClosesAllResponses() {
        val bodies = mutableListOf<TrackingBody>()
        val client = client { request ->
            val body = TrackingBody().also(bodies::add)
            response(request, 302, body).newBuilder().header("Location", "/loop").build()
        }
        val error = assertThrows(IllegalStateException::class.java) {
            client.executeMediaRequest("https://media.example/start", "图片地址", ::URI, ::request, {})
        }
        assertEquals("图片地址重定向次数过多", error.message)
        assertEquals(6, bodies.size)
        assertTrue(bodies.all { it.closed })
    }

    @Test fun cancellationStopsBeforeOpeningConnection() {
        val client = client { error("cancelled request must not execute") }
        assertThrows(CancellationException::class.java) {
            client.executeMediaRequest("https://media.example/start", "下载地址", ::URI, ::request,
                { throw CancellationException() })
        }
    }

    @Test fun missingLocationClosesResponse() {
        val body = TrackingBody()
        val client = client { response(it, 302, body) }
        val error = assertThrows(IllegalStateException::class.java) {
            client.executeMediaRequest("https://media.example/start", "下载地址", ::URI, ::request, {})
        }
        assertEquals("下载地址重定向缺少目标", error.message)
        assertTrue(body.closed)
    }

    private fun client(action: (Request) -> Response) = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .addInterceptor { action(it.request()) }.build()

    private fun request(uri: URI) = Request.Builder().url(uri.toString()).build()

    private fun response(request: Request, code: Int, body: ResponseBody) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("test").body(body).build()

    private class TrackingBody : ResponseBody() {
        var closed = false
        private val buffer = Buffer()
        override fun contentType() = null
        override fun contentLength() = 0L
        override fun source() = buffer
        override fun close() { closed = true; super.close() }
    }
}
