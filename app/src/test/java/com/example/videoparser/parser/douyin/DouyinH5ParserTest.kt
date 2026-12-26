package com.example.videoparser.parser.douyin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.google.gson.JsonParser
import com.example.videoparser.link.VideoLink
import com.example.videoparser.model.ParseResult
import com.example.videoparser.model.VideoPlatform
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Cookie
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.net.URI

class DouyinH5ParserTest {
    @Test fun reportedTwoPictureNoteDoesNotCountDetailRenditionsAsExtraSlides() = runBlocking {
        val id = "7721766196731818469"
        val share = "https://v.douyin.com/SfSlXfuJLTU/"
        val keys = listOf("o4Rp5HwIifBAlowiJTCzA1Oy5AnEeAAAE4XWP1", "ok8xhzKsTAAAGF2AAgef4A3AJzfYpuZXOgqyeD").map { "tos-cn-i-0813c000-ce/$it" }
        val pageUrls = listOf("p5-ex-gddgtc-sign" to "2016:1440", "p11-sign" to "1834:3502").mapIndexed { i, (host, size) ->
            "https://$host.douyinpic.com/${keys[i]}~tplv-dy-lqen-new:$size:q80.webp?sign=page"
        }
        val detailUrls = keys.map { "https://p3-pc-sign.douyinpic.com/$it~tplv-dy-aweme-images:q75.webp?sign=detail" }
        fun rows(urls: List<String>) = keys.indices.joinToString { i -> """{"uri":"${keys[i]}","url_list":["${urls[i]}"]}""" }
        val page = """<script>"videoInfoRes":{"item_list":[{"aweme_id":"$id","images":[${rows(pageUrls)}]}]}</script>"""
        val detail = """{"aweme_detail":{"aweme_id":"$id","images":[${rows(detailUrls)}]}}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            when (r.url.host) {
                "v.douyin.com" -> response(r, 302, "").newBuilder().header("Location", "https://www.iesdouyin.com/share/note/$id/").build()
                "www.iesdouyin.com" -> response(r, 200, page)
                "api.amemv.com" -> response(r, 200, detail)
                else -> error("unexpected host: ${r.url.host}")
            }
        }.build()
        val info = (DouyinParser(client).parse(VideoLink.parse(share).getOrThrow()) as ParseResult.Success).video
        assertEquals(2, info.images.size)
        assertEquals(pageUrls, info.images.map { it.url })
        assertEquals(detailUrls, info.images.map { it.fallbackUrls.single() })
        assertEquals(2, com.example.videoparser.download.batchMedia(info, emptyMap()).size)
    }

    @Test fun reorderedSourcesKeepMotionOnItsOwnSlideAndKeepDifferentSameNamedPictures() = runBlocking {
        val id = "7715695469389312497"
        val pageA = "https://p3.douyinpic.com/a/thumb.webp"
        val pageB = "https://p3.douyinpic.com/b/thumb.webp"
        val extra = "https://p9.douyinpic.com/c/thumb.webp"
        val motion = "https://sf6-cdn-tos.douyinstatic.com/live-photo.mp4"
        val page = """<script>"videoInfoRes":{"item_list":[{"aweme_id":"$id","images":[{"uri":"tos-test/a","url_list":["$pageA"]},{"uri":"tos-test/b","url_list":["$pageB"]}]}]}</script>"""
        val detail = """{"aweme_detail":{"aweme_id":"$id","images":[{"uri":"tos-test/b","url_list":["https://p9.douyinpic.com/b/thumb.webp"],"video":{"width":1280,"height":720,"play_addr":{"url_list":["$motion"]}}},{"uri":"tos-test/a","url_list":["https://p9.douyinpic.com/a/thumb.webp"]},{"url_list":["$extra"]}]}}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            response(r, 200, if (r.url.host == "www.iesdouyin.com") page else detail)
        }.build()
        val info = (DouyinParser(client).parse(VideoLink.parse("https://www.iesdouyin.com/share/note/$id/").getOrThrow()) as ParseResult.Success).video
        assertEquals(listOf(pageA, pageB, extra), info.images.map { it.url })
        assertTrue(info.images[0].motionVariants.isEmpty())
        assertEquals(motion, info.images[1].motionVariants.single().videoUrl)
        assertTrue(info.images[2].motionVariants.isEmpty())
    }

    @Test fun parsesSharedImageNotesAndExtractsOnlyApprovedImageHosts() = runBlocking {
        val id = "7718249055864265691"
        val page = """<script>"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"图文测试","author":{"nickname":"测试作者"},"image_post_info":{"images":[{"id":"a","url_list":["https://p3.douyinpic.com/one.jpg","https://evil.example/steal.jpg"]},{"id":"b","url_list":["https://p9-sign.byteimg.com/two.webp"]}]}}]}</script>"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            when (chain.request().url.host) {
                "v.douyin.com" -> response(chain.request(), 302, "").newBuilder()
                    .header("Location", "https://www.iesdouyin.com/share/note/$id/")
                    .build()
                "www.iesdouyin.com" -> response(chain.request(), 200, page)
                "api.amemv.com" -> response(chain.request(), 404, "")
                else -> error("unexpected request: ${chain.request().url}")
            }
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://v.douyin.com/GNgrHniPm_g/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected image note success but got $result", result is ParseResult.Success)
        val info = (result as ParseResult.Success).video
        assertEquals("图文测试", info.title)
        assertEquals("测试作者", info.author)
        assertEquals(listOf("https://p3.douyinpic.com/one.jpg", "https://p9-sign.byteimg.com/two.webp"), info.images.map { it.url })
        assertTrue(info.variants.isEmpty())
    }

    @Test fun fallsBackToPublicSlidesInfoWhenTheNotePageHasNoEmbeddedData() = runBlocking {
        val id = "7718249055864265691"
        val apiJson = """{"aweme_details":[{"aweme_id":"$id","desc":"API 图文","image_post_info":{"images":[{"url_list":["https://p3.douyinpic.com/original.jpg"]}]}}]}"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            if (chain.request().url.encodedPath.contains("slidesinfo") || chain.request().url.encodedPath.contains("iteminfo")) {
                val idParameter = if (chain.request().url.encodedPath.contains("slidesinfo")) "aweme_ids" else "item_ids"
                assertEquals(id, chain.request().url.queryParameter(idParameter))
                response(chain.request(), 200, apiJson)
            } else response(chain.request(), 200, "<html>动态页面</html>")
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/note/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected API note success but got $result", result is ParseResult.Success)
        assertEquals("https://p3.douyinpic.com/original.jpg", (result as ParseResult.Success).video.images.single().url)
    }

    @Test fun parsesLivePhotoImagesAndMotionVideoWithoutSelectingTheAudioTrack() = runBlocking {
        val id = "7715695469389312497"
        val audio = "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/background-audio"
        val motion = "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/live-photo.mp4"
        val detail = """{"status_code":0,"aweme_detail":{"aweme_id":"$id","desc":"实况图片测试","author":{"nickname":"公开作者"},"aweme_type":68,"media_type":42,"video":{"width":1080,"height":640,"play_addr":{"uri":"$audio","url_list":["$audio"]}},"images":[{"clip_type":2,"width":1080,"height":640,"url_list":["https://p3.douyinpic.com/static.webp"]},{"clip_type":5,"live_photo_type":1,"width":1280,"height":720,"url_list":["https://p3.douyinpic.com/live-photo.webp"],"video":{"width":1280,"height":720,"bit_rate":[{"gear_name":"adapt_lowest_720_1","bit_rate":1080185,"play_addr":{"width":1280,"height":720,"url_list":["$motion"]}}],"play_addr":{"uri":"v1e00fgi0000dc9qehvog65t5q28jvc0_h264_720p_1080185","url_list":["$motion"]}}}]}}"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            when {
                request.url.host == "v.douyin.com" -> response(request, 302, "").newBuilder()
                    .header("Location", "https://www.iesdouyin.com/share/slides/$id/?is_slides=1")
                    .build()
                request.url.host == "www.iesdouyin.com" -> response(request, 200, "<html>slides shell</html>")
                request.url.host == "www.douyin.com" && request.url.encodedPath.contains("slidesinfo") ->
                    response(request, 200, """{"aweme_details":null,"status_code":0}""")
                request.url.host == "www.douyin.com" -> response(request, 200, "{}")
                request.url.host == "api.amemv.com" -> response(request, 200, detail)
                else -> error("Unexpected host: ${request.url.host}")
            }
        }).build()

        val result = DouyinParser(client).parse(
            VideoLink(VideoPlatform.DOUYIN, URI("https://v.douyin.com/yyQpAvnMKUo/"), null)
        )

        assertTrue("expected live-photo success but got $result", result is ParseResult.Success)
        val media = (result as ParseResult.Success).video
        assertEquals(listOf("https://p3.douyinpic.com/static.webp", "https://p3.douyinpic.com/live-photo.webp"), media.images.map { it.url })
        assertTrue(media.images[0].motionVariants.isEmpty())
        assertEquals(motion, media.images[1].motionVariants.single().videoUrl)
        assertEquals(listOf("720P"), media.variants.map { it.label })
        assertEquals(motion, media.variants.single().videoUrl)
        assertTrue(media.variants.none { it.videoUrl == audio })
    }

    @Test fun keepsMotionWhenTheSharePageHasOnlyTheSameStaticPreview() = runBlocking {
        val id = "7715695469389312497"
        val image = "https://p3.douyinpic.com/live-photo.webp"
        val motion = "https://sf6-cdn-tos.douyinstatic.com/live-photo.mp4"
        val page = """<script>"videoInfoRes":{"item_list":[{"aweme_id":"$id","images":[{"url_list":["$image"]}]}]}</script>"""
        val detail = """{"aweme_detail":{"aweme_id":"$id","images":[{"url_list":["$image"],"video":{"width":1280,"height":720,"bit_rate":[{"gear_name":"720p","play_addr":{"width":1280,"height":720,"url_list":["$motion"]}}],"play_addr":{"url_list":["$motion"]}}}]}}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            when (request.url.host) {
                "www.iesdouyin.com" -> response(request, 200, page)
                "api.amemv.com" -> response(request, 200, detail)
                else -> error("Unexpected host: ${request.url.host}")
            }
        }.build()

        val result = DouyinParser(client).parse(
            VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/slides/$id/"), id)
        )

        assertTrue("expected live-photo success but got $result", result is ParseResult.Success)
        val info = (result as ParseResult.Success).video
        assertEquals(image, info.images.single().url)
        assertEquals(motion, info.images.single().motionVariants.singleOrNull()?.videoUrl)
    }

    @Test fun parsesVideoWhenSlidesShareResolvesDirectlyToSlidesRoute() = runBlocking {
        val id = "7715695469389312497"
        val detail = """{"status_code":0,"aweme_detail":{"aweme_id":"$id","desc":"加强威龙只需一个宣传片 帅到极致就是豪","author":{"nickname":"公开作者"},"video":{"width":1080,"height":1920,"play_addr":{"uri":"v$id","url_list":["https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4","https://sf11-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4"]},"bit_rate":[{"gear_name":"adapt_lowest_1080_1","bit_rate":1800000,"play_addr":{"width":1080,"height":1920,"url_list":["https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4","https://sf11-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4"]}}]}}}"""
        val observedPaths = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            observedPaths += "${request.url.host}${request.url.encodedPath}"
            when {
                request.url.host == "v.douyin.com" -> response(request, 302, "").newBuilder()
                    .header("Location", "https://www.iesdouyin.com/share/slides/$id/?is_slides=1")
                    .build()
                request.url.host == "www.iesdouyin.com" -> response(request, 200, "<html>slides shell</html>")
                request.url.host == "www.douyin.com" && request.url.encodedPath.contains("slidesinfo") ->
                    response(request, 200, """{"aweme_details":null,"status_code":0}""")
                request.url.host == "www.douyin.com" && request.url.encodedPath.contains("iteminfo") ->
                    response(request, 200, "")
                request.url.host == "www.douyin.com" -> response(request, 200, "<html>note shell</html>")
                request.url.host == "api.amemv.com" -> response(request, 200, detail)
                else -> error("Unexpected host: ${request.url.host}")
            }
        }).build()

        val result = DouyinParser(client).parse(
            VideoLink(VideoPlatform.DOUYIN, URI("https://v.douyin.com/yyQpAvnMKUo/"), null)
        )

        assertTrue("expected video success through the slides route but got $result; paths=$observedPaths", result is ParseResult.Success)
        val video = (result as ParseResult.Success).video
        assertEquals(id, video.id)
        assertEquals("加强威龙只需一个宣传片 帅到极致就是豪", video.title)
        assertEquals("公开作者", video.author)
        assertEquals(listOf("1080P"), video.variants.map { it.label })
        assertEquals("https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4", video.variants.single().videoUrl)
        assertEquals(listOf("https://sf11-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4"), video.variants.single().fallbackVideoUrls)
        assertTrue(video.images.isEmpty())
        assertTrue(observedPaths.contains("api.amemv.com/aweme/v1/aweme/detail/"))
        assertTrue(observedPaths.contains("www.iesdouyin.com/share/slides/$id/"))
        assertTrue(!observedPaths.contains("www.iesdouyin.com/share/video/$id/"))
    }

    @Test fun prefersOriginalImageUrlsOverDownloadAndDisplayVariants() = runBlocking {
        val id = "7718249055864265691"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"原图测试","image_post_info":{"images":[{"id":"photo-1","download_url_list":["https://p9-sign.byteimg.com/download.jpg"],"url_list":["https://p3.douyinpic.com/preview.jpg"],"display_image":{"url_list":["https://p3.douyinpic.com/display.jpg"]},"origin_image":{"url_list":["https://p4.douyinpic.com/original.jpg","https://p3.douyinpic.com/original-mirror.jpg"]}}]}}]}}</script>"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            response(chain.request(), 200, page)
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/note/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected image note success but got $result", result is ParseResult.Success)
        val image = (result as ParseResult.Success).video.images.single()
        assertEquals("https://p4.douyinpic.com/original.jpg", image.url)
        assertEquals(
            listOf(
                "https://p3.douyinpic.com/original-mirror.jpg",
                "https://p3.douyinpic.com/display.jpg",
                "https://p3.douyinpic.com/preview.jpg"
            ),
            image.fallbackUrls
        )
    }

    @Test fun readsLabelOriginImagesFirstAndNeverUsesDownloadOnlyUrls() {
        val item = JsonParser.parseString(
            """{"images":[{"id":"preview","url_list":["https://p3.douyinpic.com/watermarked-preview.jpg"]}],"image_infos":[{"id":"origin","label_origin":{"url_list":["https://p3.douyinpic.com/source-small.jpg","https://p4.douyinpic.com/source-large.jpg"]}}]}"""
        ).asJsonObject

        val images = extractDouyinImages(item)

        assertEquals(1, images.size)
        assertEquals("https://p3.douyinpic.com/source-small.jpg", images.single().url)
        assertEquals(listOf("https://p4.douyinpic.com/source-large.jpg"), images.single().fallbackUrls)
    }

    @Test fun extractsThePublicItemFromH5ShareResponse() {
        val html = javaClass.getResource("/douyin/share-video.html")!!.readText()
        val item = parseDouyinH5Item(html)
        assertNotNull(item)
        assertEquals("7718019863353473265", item!!["aweme_id"].asString)
        assertEquals("公开视频测试标题", item["desc"].asString)
        assertEquals("公开视频作者", item["author"].asJsonObject["nickname"].asString)
        assertEquals("https://aweme.snssdk.com/video/sample.mp4?token=fixture", item["video"].asJsonObject["play_addr"].asJsonObject["url_list"].asJsonArray[0].asString)
    }

    @Test fun rejectsMalformedOrMissingH5Response() {
        assertNull(parseDouyinH5Item("<html>no video response</html>"))
        assertNull(parseDouyinH5Item("<script>\"videoInfoRes\":{broken}</script>"))
    }

    @Test fun exposesBitRateChoicesAsMatchingNoWatermarkUrls() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"多清晰度测试","author":{"nickname":"测试作者"},"video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]},"bit_rate":[{"gear_name":"adapt_lowest_1080_1","bit_rate":1800000,"play_addr":{"width":1080,"height":1920,"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=1080p&line=0","https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=1080p&line=1"]}},{"gear_name":"adapt_lowest_720_1","bit_rate":900000,"play_addr":{"width":720,"height":1280,"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]}}]}}]}}</script>"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            response(chain.request(), 200, page)
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val variants = (result as ParseResult.Success).video.variants
        assertEquals(listOf("1080P", "720P"), variants.map { it.label })
        assertEquals(
            listOf(
                "https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=1080p&line=0",
                "https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=720p&line=0"
            ),
            variants.map { it.videoUrl }
        )
        assertEquals(
            listOf("https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=1080p&line=1"),
            variants.first().fallbackVideoUrls
        )
    }

    @Test fun supplementsIncompleteBitRateChoicesFromDistinctPlayAddressRatios() = runBlocking {
        val id = "1234567890123456789"
        val addressUrls = listOf(
            "https://v3-web.douyinvod.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0",
            "https://v5-web.douyincdn.com/aweme/v1/playwm/?video_id=$id&ratio=1080p&line=2",
            "https://v3-web.bytecdn.com/aweme/v1/playwm/?video_id=$id&ratio=1440p&line=0",
            "https://v5-dy-o.zjcdn.com/aweme/v1/playwm/?video_id=$id&ratio=2160p&line=0"
        ).joinToString(",") { "\"$it\"" }
        val bitRateUrls = listOf(0, 1).joinToString(",") { line ->
            "\"https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=1080p&line=$line\""
        }
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"多档补全测试","video":{"play_addr":{"width":3840,"height":2160,"url_list":[$addressUrls]},"bit_rate":[{"gear_name":"adapt_lowest_1080_1","bit_rate":1800000,"play_addr":{"width":1080,"height":1920,"url_list":[$bitRateUrls]}}]}}]}}</script>"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain -> response(chain.request(), 200, page) }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val variants = (result as ParseResult.Success).video.variants
        assertEquals(listOf("4K", "2K", "1080P", "720P"), variants.map { it.label })
        assertEquals(
            listOf(
                "https://v5-dy-o.zjcdn.com/aweme/v1/play/?video_id=$id&ratio=2160p&line=0",
                "https://v3-web.bytecdn.com/aweme/v1/play/?video_id=$id&ratio=1440p&line=0",
                "https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=1080p&line=0",
                "https://v3-web.douyinvod.com/aweme/v1/play/?video_id=$id&ratio=720p&line=0"
            ),
            variants.map { it.videoUrl }
        )
        assertEquals(
            listOf(
                "https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=1080p&line=1",
                "https://v5-web.douyincdn.com/aweme/v1/play/?video_id=$id&ratio=1080p&line=2"
            ),
            variants[2].fallbackVideoUrls
        )
    }

    @Test fun fetchesPublicVideoDetailsForMissingQualityOptionsAndDeduplicatesByResolution() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"分享页标题","video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]},"bit_rate":[{"gear_name":"normal_720_0","bit_rate":1200000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]}}]}}]}}</script>"""
        val candidates = listOf(
            """{"gear_name":"ame_bvc1_vip_direct_vs_r1_adapt_lower_4_1","bit_rate":8400000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=2160p&line=0"]}}""",
            """{"gear_name":"ame_bvc1_vip_direct_vs_r1_adapt_lower_1440_1","bit_rate":5600000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=1440p&line=0"]}}""",
            """{"gear_name":"normal_1080_0","bit_rate":4000000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=1080p&line=0"]}}""",
            """{"gear_name":"adapt_lowest_1080_1","bit_rate":1800000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=1080p&line=1"]}}""",
            """{"gear_name":"normal_720_0","bit_rate":2200000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=2"]}}""",
            """{"gear_name":"normal_540_0","bit_rate":1000000,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=540p&line=0"]}}"""
        ).joinToString(",")
        val detail = """{"status_code":0,"aweme_detail":{"aweme_id":"$id","video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]},"bit_rate":[$candidates]}}}"""
        var detailRequests = 0
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            if (request.url.host == "api.amemv.com") {
                detailRequests++
                assertEquals("/aweme/v1/aweme/detail/", request.url.encodedPath)
                assertEquals(id, request.url.queryParameter("aweme_id"))
                response(request, 200, detail)
            } else response(request, 200, page)
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val info = (result as ParseResult.Success).video
        assertEquals("分享页标题", info.title)
        assertEquals(1, detailRequests)
        assertEquals(listOf("4K", "2K", "1080P", "720P", "540P"), info.variants.map { it.label })
        assertTrue(info.variants[2].fallbackVideoUrls.any { it.endsWith("ratio=1080p&line=1") })
        assertTrue(info.variants[3].fallbackVideoUrls.any { it.endsWith("ratio=720p&line=0") })
        assertEquals(
            "https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=2160p&line=0",
            info.variants.first().videoUrl
        )
    }
    @Test fun reportsOnlyTheSingleSourceWhenPublicBitRatesAreMissing() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"单源测试","video":{"width":2560,"height":1432,"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]},"bit_rate":null}}]}}</script>"""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            response(chain.request(), 200, page)
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success but got $result", result is ParseResult.Success)
        val variants = (result as ParseResult.Success).video.variants
        assertEquals(1, variants.size)
        assertEquals("无水印 · 2560 × 1432", variants.single().label)
    }

    @Test fun retriesSharePageWhenInitialResponseHasNoVideoAndKeepsShareQuery() = runBlocking {
        val firstPage = "<script>window._ROUTER_DATA={\"itemId\":\"1234567890123456789\"}</script>"
        val secondPage = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"1234567890123456789","desc":"公开测试","author":{"nickname":"作者"},"video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=1234567890123456789&ratio=720p&line=0"]}}}]}}</script>"""
        assertNotNull(parseDouyinH5Item(secondPage))
        val shareRequests = mutableListOf<okhttp3.Request>()
        val observedRequests = mutableListOf<okhttp3.Request>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            observedRequests += request
            val url = request.url
            val response = when {
                url.host == "www.douyin.com" -> response(request, 200, "<html></html>")
                url.host == "v.douyin.com" -> response(request, 302, "").newBuilder()
                    .header("Location", "https://www.iesdouyin.com/share/video/1234567890123456789/?share_sign=keep-me")
                    .build()
                url.host == "api.amemv.com" -> response(request, 404, "")
                url.host == "www.iesdouyin.com" -> {
                    shareRequests += request
                    if (shareRequests.size == 1) {
                        response(request, 200, firstPage).newBuilder().header("Set-Cookie", "ttwid=anon; Domain=.iesdouyin.com; Path=/").build()
                    } else response(request, 200, secondPage)
                }
                else -> error("Unexpected host: ${url.host}")
            }
            response
        }).build()

        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://v.douyin.com/TfQp67wl3Nw/"), null)
        val result = DouyinParser(client).parse(link)

        assertTrue("expected a successful parse but got $result; requests=${observedRequests.map { it.url }}", result is ParseResult.Success)
        assertEquals(2, shareRequests.size)
        assertEquals("share_sign=keep-me", shareRequests.first().url.encodedQuery)
        val parsed = (result as ParseResult.Success).video.variants.single()
        assertEquals("https://www.iesdouyin.com/share/video/1234567890123456789/", parsed.refererUrl)
        assertEquals(
            "https://aweme.snssdk.com/aweme/v1/play/?video_id=1234567890123456789&ratio=1080p&line=0",
            parsed.videoUrl
        )
        assertEquals("无水印", parsed.label)
    }

    @Test fun retriesTransientSharePageFailureWithinOneParseAction() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"重试测试","video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]}}}]}}</script>"""
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            if (chain.request().url.host == "api.amemv.com") response(chain.request(), 404, "")
            else {
                attempts++
                if (attempts == 1) response(chain.request(), 503, "<html>temporarily unavailable</html>")
                else response(chain.request(), 200, page)
            }
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success after an automatic retry but got $result", result is ParseResult.Success)
        assertEquals(2, attempts)
    }

    @Test fun retriesInterruptedSharePageRequestWithinOneParseAction() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"连接重试测试","video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]}}}]}}</script>"""
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            if (chain.request().url.host == "api.amemv.com") response(chain.request(), 404, "")
            else {
                attempts++
                if (attempts == 1) throw IOException("temporary connection reset")
                response(chain.request(), 200, page)
            }
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success after an automatic retry but got $result", result is ParseResult.Success)
        assertEquals(2, attempts)
    }

    @Test fun retriesTemporaryShortLinkFailureBeforeResolvingTheSharePage() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"短链重试测试","video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]}}}]}}</script>"""
        var shortLinkAttempts = 0
        var sharePageRequests = 0
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            when (chain.request().url.host) {
                "v.douyin.com" -> {
                    shortLinkAttempts++
                    if (shortLinkAttempts == 1) response(chain.request(), 503, "<html>temporary failure</html>")
                    else response(chain.request(), 302, "").newBuilder()
                        .header("Location", "https://www.iesdouyin.com/share/video/$id/")
                        .build()
                }
                "www.iesdouyin.com" -> {
                    sharePageRequests++
                    response(chain.request(), 200, page)
                }
                "api.amemv.com" -> response(chain.request(), 404, "")
                else -> error("Unexpected host: ${chain.request().url.host}")
            }
        }).build()
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://v.douyin.com/example/"), null)

        val result = DouyinParser(client).parse(link)

        assertTrue("expected success after retrying the short link but got $result", result is ParseResult.Success)
        assertEquals(2, shortLinkAttempts)
        assertEquals(1, sharePageRequests)
    }

    @Test fun retriesInitiallyEmptySharePageUntilFirstParseSucceedsAndCachesResult() = runBlocking {
        val id = "1234567890123456789"
        val page = """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"会话复用测试","video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/playwm/?video_id=$id&ratio=720p&line=0"]}}}]}}</script>"""
        var attempts = 0
        val cookieHeaders = mutableListOf<String?>()
        val cookieJar = InMemoryDouyinCookieJar()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            if (request.url.host == "api.amemv.com") {
                response(request, 404, "")
            } else {
                attempts++
                val loadedCookies = cookieJar.loadForRequest(request.url)
                cookieHeaders += loadedCookies.joinToString("; ") { "${it.name}=${it.value}" }
                val hasSessionCookie = loadedCookies.any { it.name == "ttwid" }
                val reply = if (attempts <= 3 || !hasSessionCookie) {
                    response(request, 200, "<html>share page shell</html>").newBuilder()
                        .header("Set-Cookie", "ttwid=anonymous-session; Domain=.iesdouyin.com; Path=/")
                        .build()
                } else response(request, 200, page)
                cookieJar.saveFromResponse(request.url, Cookie.parseAll(request.url, reply.headers))
                reply
            }
        }).build()
        val parser = DouyinParser(client, cookieJar)
        val link = VideoLink(VideoPlatform.DOUYIN, URI("https://www.iesdouyin.com/share/video/$id/"), null)

        val first = parser.parse(link)
        val second = parser.parse(link)

        assertTrue("expected automatic retries to make the first parse succeed but got $first", first is ParseResult.Success)
        assertTrue("expected the cached result but got $second", second is ParseResult.Success)
        assertTrue(cookieHeaders[3].orEmpty().contains("ttwid=anonymous-session"))
        assertEquals("the first parse should retry the initially empty page three times", 4, attempts)
    }

    @Test fun reusesSuccessfulParseAcrossShareParametersAndVideoHosts() = runBlocking {
        val id = "1234567890123456789"
        var pageRequests = 0
        val client = cacheTestClient(id) { pageRequests++ }
        val parser = DouyinParser(client)

        val first = parser.parse(VideoLink.parse("https://www.douyin.com/video/$id?share=one").getOrThrow())
        val second = parser.parse(VideoLink.parse("https://www.iesdouyin.com/share/video/$id/?share=two").getOrThrow())

        assertTrue(first is ParseResult.Success)
        assertEquals(first, second)
        assertEquals("same work should reuse the successful parse", 1, pageRequests)
    }

    @Test fun keepsNoteAndVideoCachesSeparateForTheSameId() = runBlocking {
        val id = "1234567890123456789"
        var pageRequests = 0
        val parser = DouyinParser(cacheTestClient(id) { pageRequests++ })

        assertTrue(parser.parse(VideoLink.parse("https://www.douyin.com/video/$id").getOrThrow()) is ParseResult.Success)
        assertTrue(parser.parse(VideoLink.parse("https://www.douyin.com/note/$id").getOrThrow()) is ParseResult.Success)

        assertEquals("note and video parsing contexts must stay separate", 2, pageRequests)
    }

    @Test fun twoSharesAndADirectLinkFetchTheWorkOnce() = runBlocking {
        val id = "1234567890123456789"
        var metadata = 0
        var redirects = 0
        val direct = "https://www.douyin.com/video/$id"
        val builder = cacheTestClient(id) { metadata++ }.newBuilder()
        builder.interceptors().add(0, Interceptor { chain ->
            if (chain.request().url.host == "v.douyin.com") {
                redirects++
                response(chain.request(), 302, "").newBuilder().header("Location", direct).build()
            } else chain.proceed(chain.request())
        })
        val parser = DouyinParser(builder.build())
        for (url in listOf("https://v.douyin.com/One/", direct, "https://v.douyin.com/Two/", "https://v.douyin.com/One/")) {
            assertTrue(parser.parse(VideoLink.parse(url).getOrThrow()) is ParseResult.Success)
        }
        assertEquals(2, redirects)
        assertEquals(1, metadata)
    }

    @Test fun failedParseIsNotCached() = runBlocking {
        val id = "1234567890123456789"
        var available = false
        val builder = cacheTestClient(id) {}.newBuilder()
        builder.interceptors().add(0, Interceptor { chain ->
            if (available) chain.proceed(chain.request()) else response(chain.request(), 404, "")
        })
        val client = builder.build()
        val parser = DouyinParser(client)
        val link = VideoLink.parse("https://www.douyin.com/video/$id").getOrThrow()

        assertTrue(parser.parse(link) is ParseResult.Failure)
        available = true
        assertTrue(parser.parse(link) is ParseResult.Success)
    }

    private fun cacheTestClient(id: String, onPage: () -> Unit): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.host == "api.amemv.com") response(chain.request(), 404, "")
            else {
                onPage()
                val media = if (chain.request().url.encodedPath.contains("/note/"))
                    """"image_post_info":{"images":[{"url_list":["https://p3.douyinpic.com/cache.jpg"]}]}"""
                else """"video":{"play_addr":{"url_list":["https://aweme.snssdk.com/aweme/v1/play/?video_id=$id&ratio=720p&line=0"]}}"""
                response(chain.request(), 200,
                    """<script>{"videoInfoRes":{"item_list":[{"aweme_id":"$id","desc":"缓存测试",$media}]}}</script>""")
            }
        }.build()

    private fun response(request: okhttp3.Request, code: Int, body: String) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 302) "Found" else "OK")
        .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
        .build()
}
