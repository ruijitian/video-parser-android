package com.example.videoparser.parser.douyin

import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.*
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class AuthorFeedTest {
    private val user = "MS4wLjABAAAA_example"
    private fun post(id: String) = AuthorPost(id, "作品 $id", "作者", null, "视频", 0, "https://www.douyin.com/video/$id")

    @Test fun resolvesTheProvidedProfileShortLinkWithoutCallingVideoDetail() = runBlocking {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            assertEquals("v.douyin.com", chain.request().url.host)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(302).message("Found")
                .header("Location", "https://www.iesdouyin.com/share/user/$user?from_aid=1128")
                .body("".toResponseBody()).build()
        }.build()
        val result = DouyinParser(client).parse(VideoLink.parse("3- 复制 https://v.douyin.com/WvKqFb1pGbc/ 2@7.com").getOrThrow())
        assertEquals(ParseResult.Profile(VideoPlatform.DOUYIN, user), result)
        assertEquals(1, calls)
    }

    @Test fun onlyCapturesTheExactOfficialOwnersFeed() {
        val url = "https://www.douyin.com/aweme/v1/web/aweme/post/?sec_user_id=$user&max_cursor=0"
        assertTrue(isAuthorFeedUrl(url, user))
        assertFalse(isAuthorFeedUrl(url.replace("www.douyin.com", "www.douyin.com.evil.example"), user))
        assertFalse(isAuthorFeedUrl(url.replace("https:", "http:"), user))
        assertFalse(isAuthorFeedUrl(url, "another_user"))
        assertFalse(isAuthorFeedUrl("$url&sec_user_id=another_user", user))
        assertFalse(isAuthorFeedUrl("$url&sec_uid=another_user", user))
        assertFalse(isAuthorFeedUrl(url.replace("aweme/post", "aweme/favorite"), user))
    }

    @Test fun validatesCapturedUrlAndDoesNotAcceptUnrelatedBrowserMessages() {
        val raw = "https://www.douyin.com/aweme/v1/web/aweme/post/?sec_user_id=$user&a_bogus=signed%2Bquery"
        val message = """{"url":"$raw","status":200,"body":"{}"}"""
        assertEquals(AuthorFeedResponse(200, "{}"), decodeAuthorFeedMessage(message, user))
        assertNull(decodeAuthorFeedMessage(message, "other_user"))
        assertNull(decodeAuthorFeedMessage(message.replace("www.douyin.com", "evil.example"), user))
        assertNull(decodeAuthorFeedMessage(message.replace("200", "0"), user))
        assertNull(decodeAuthorFeedMessage("{}", user))
    }

    @Test fun keepsPagesDeduplicatedAndDoesNotTreatAStalledCursorAsCompletion() {
        val feed = AuthorFeedAccumulator()
        assertTrue(feed.accept(AuthorPage(listOf(post("1"), post("2")), true, "100", null)))
        assertFalse(feed.accept(AuthorPage(listOf(post("1")), true, "100", null)))
        assertFalse(feed.complete)
        assertFalse(feed.accept(AuthorPage(emptyList(), false, "0", "BLOCKED")))
        assertTrue(feed.accept(AuthorPage(listOf(post("2"), post("3")), false, "200", null)))
        assertEquals(listOf("1", "2", "3"), feed.snapshot().map { it.id })
        assertTrue(feed.complete)
    }

    @Test fun enforcesAVisibleListLimitWithoutDroppingAlreadyLoadedWorks() {
        val feed = AuthorFeedAccumulator(2)
        feed.accept(AuthorPage(listOf(post("1"), post("2")), true, "100", null))
        assertThrows(IllegalStateException::class.java) { feed.accept(AuthorPage(listOf(post("3")), true, "200", null)) }
        assertEquals(2, feed.size)
        assertFalse(feed.complete)
    }

    @Test fun nativeProfileDtoRoundTripsForReleaseGson() {
        val page = decodeAuthorPage("""{"aweme_list":[{"aweme_id":"123","desc":"测试","author":{"sec_uid":"$user","nickname":"作者"},"video":{}}],"has_more":0,"max_cursor":123}""", user)!!
        assertEquals("123", page.posts.single().id)
        assertEquals("视频", page.posts.single().kind)
        assertFalse(page.hasMore)
    }
}
