package com.example.videoparser.parser.x

import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.ParseFailure
import com.example.videoparser.model.VideoPlatform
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
import java.io.IOException

class XParserTest {
    @Test fun distinguishesGifFromVideoInAMixedPostAndPreservesTheReportedFallbackGif() = runBlocking {
        val post = "2134941771943604475"
        val url = "https://video.twimg.com/tweet_video/HZ_kb9pbwAAC5xP.mp4"
        val official = """{"id_str":"$post","mediaDetails":[{"type":"video","video_info":{"variants":[{"url":"https://video.twimg.com/a/640x480/clip.mp4"}]}},{"type":"animated_gif","video_info":{"variants":[{"url":"$url"}]}}]}"""
        val fallback = """{"code":200,"tweet":{"id":"$post","media":{"all":[{"type":"gif","width":480,"height":480,"url":"$url"}]}}}"""
        val link = VideoLink.parse("https://x.com/ddj_nb666/status/$post?s=19").getOrThrow()
        for (useFallback in listOf(false, true)) {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                if (useFallback && r.url.host == "cdn.syndication.twimg.com") response(r, 403, "")
                else response(r, 200, if (useFallback) fallback else official)
            }.build()
            val result = XParser(client).parse(link) as ParseResult.Success
            assertEquals(if (useFallback) listOf(true) else listOf(false, true), result.video.variants.map { it.animatedGif })
            assertEquals(url, result.video.variants.last().videoUrl)
            if (useFallback) assertEquals("480×480", result.video.variants.single().label)
        }
    }

    private val id = "1818329917903516049"
    private val video = """{"id_str":"$id","text":"Public video","user":{"name":"Author"},"video":{"poster":"https://pbs.twimg.com/ext_tw_video_thumb/a.jpg","variants":[{"type":"video/mp4","src":"https://video.twimg.com/a/1280x720/high.mp4"},{"type":"video/mp4","src":"https://video.twimg.com/a/640x360/low.mp4"}]}}"""
    private val photos = """{"code":200,"tweet":{"id":"$id","text":"Photos","author":{"name":"Author"},"media":{"photos":[{"url":"https://pbs.twimg.com/media/one.jpg"},{"url":"https://pbs.twimg.com/media/two.png?name=orig"}]}}}"""
    private fun link() = VideoLink.parse("https://x.com/author/status/$id?a=tracking&s=20").getOrThrow()
    private fun response(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("Test response")
        .body(body.toResponseBody("application/json".toMediaType())).build()

    @Test fun successfulOfficialVideoDoesNotCallFallback() = runBlocking {
        val requests = mutableListOf<HttpUrl>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request().url
            response(chain.request(),200,video)
        }.build()
        val result = XParser(client).parse(link())
        assertTrue(result.toString(),result is ParseResult.Success)
        val info = (result as ParseResult.Success).video
        assertEquals("X",info.platform.name)
        assertEquals(listOf("1280×720","640×360"),info.variants.map {it.label})
        assertEquals(1,requests.size)
        assertEquals("cdn.syndication.twimg.com",requests.single().host)
        assertNull(requests.single().queryParameter("a"))
        assertEquals(id,requests.single().queryParameter("id"))
    }

    @Test fun tombstoneFallsBackWithinOneParseAndReturnsOriginalPhotos() = runBlocking {
        val hosts = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req=chain.request(); hosts += req.url.host
            response(req,200,if(hosts.size==1) """{"__typename":"TweetTombstone"}""" else photos)
        }.build()
        val result=XParser(client).parse(link())
        assertTrue(result.toString(),result is ParseResult.Success)
        val info=(result as ParseResult.Success).video
        assertEquals(2,info.images.size)
        assertTrue(info.images.all { it.motionVariants.isEmpty() })
        assertEquals("https://pbs.twimg.com/media/one.jpg?name=orig",info.images.first().url)
        assertEquals(listOf("cdn.syndication.twimg.com","api.fxtwitter.com"),hosts)
    }

    @Test fun recoversFirstTransientFailureWithoutManualSecondParse() = runBlocking {
        var count=0
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            count++; response(chain.request(),if(count==1) 503 else 200,video)
        }.build()
        assertTrue(XParser(client).parse(link()) is ParseResult.Success)
        assertEquals(2,count)
    }

    @Test fun missingPostAndPrivatePostsFailWithSpecificReasons() = runBlocking {
        for ((body,reason) in listOf("""{"code":404}""" to ParseFailure.NO_MEDIA,
            """{"code":200,"tweet":{"id":"$id","author":{"protected":true}}}""" to ParseFailure.LOGIN_REQUIRED)) {
            val client=OkHttpClient.Builder().addInterceptor { chain -> response(chain.request(),200,body) }.build()
            assertEquals(ParseResult.Failure(reason),XParser(client).parse(link()))
        }
    }

    @Test fun retriesTransientMissingMetadataInsideTheSameParse() = runBlocking {
        var requests=0
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            assertEquals("no-cache",chain.request().header("Cache-Control"))
            response(chain.request(),200,when(requests) {
                1 -> """{"__typename":"TweetTombstone"}"""
                2 -> """{"code":404}"""
                else -> photos
            })
        }.build()
        assertTrue(XParser(client).parse(link()) is ParseResult.Success)
        assertEquals(3,requests)
    }

    @Test fun neverFollowsUntrustedMetadataRedirectsOrSendsStoredCookies() = runBlocking {
        var requests=0
        val jar=object:CookieJar {
            override fun saveFromResponse(url:HttpUrl,cookies:List<Cookie>) {}
            override fun loadForRequest(url:HttpUrl)=listOf(Cookie.Builder().name("session").value("private").domain(url.host).build())
        }
        val client=OkHttpClient.Builder().cookieJar(jar).addNetworkInterceptor { chain ->
            error("Real network must not be called")
        }.addInterceptor { chain ->
            val req=chain.request(); requests++
            assertTrue(req.url.host in setOf("cdn.syndication.twimg.com","api.fxtwitter.com"))
            assertNull(req.header("Cookie")); assertNull(req.header("Authorization"))
            response(req,302,"").newBuilder().header("Location","https://evil.test/private").build()
        }.build()
        assertEquals(ParseResult.Failure(ParseFailure.PLATFORM_BLOCKED),XParser(client).parse(link()))
        assertEquals(2,requests)
    }

    @Test fun wrongPostIdIsNotDisplayedAsRequestedPost() = runBlocking {
        val client=OkHttpClient.Builder().addInterceptor { chain -> response(chain.request(),200,video.replace(id,"123")) }.build()
        assertEquals(ParseResult.Failure(ParseFailure.MALFORMED),XParser(client).parse(link()))
    }

    @Test fun transportErrorsAreBoundedAndDoNotEscape() = runBlocking {
        var requests=0
        val client=OkHttpClient.Builder().addInterceptor(Interceptor { requests++; throw IOException("offline") }).build()
        assertEquals(ParseResult.Failure(ParseFailure.NETWORK),XParser(client).parse(link()))
        assertEquals(4,requests)
    }
}
