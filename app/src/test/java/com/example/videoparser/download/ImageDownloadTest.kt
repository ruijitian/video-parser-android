package com.example.videoparser.download

import com.example.videoparser.model.MediaImage
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ImageDownloadTest {
    private val primary = "https://p3-sign.douyinpic.com/image/original.jpg"
    private val backup = "https://p9-sign.douyinpic.com/image/original.jpg"

    @Test fun retriesTemporaryHttpErrorAndWritesImageWithProgress() {
        val temp = File.createTempFile("image-test-", ".jpg")
        var requests = 0
        var done = 0L
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (requests == 1) 503 else 200).message("test")
                .body("image bytes".toResponseBody("image/jpeg".toMediaType())).build()
        }.build()
        try {
            val mime = downloadImageToFile(MediaImage("image", primary), temp, client,
                onProgress = { bytes, _ -> done = bytes })
            assertEquals("image/jpeg", mime)
            assertEquals(2, requests)
            assertEquals("image bytes", temp.readText())
            assertEquals(temp.length(), done)
        } finally { temp.delete() }
    }

    @Test fun permanentHttpErrorUsesNextMirrorWithoutRetryingForbiddenUrl() {
        val temp = File.createTempFile("image-test-", ".png")
        val requested = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requested += chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (requested.size == 1) 403 else 200).message("test")
                .body("original image".toResponseBody("image/png".toMediaType())).build()
        }.build()
        try {
            assertEquals("image/png", downloadImageToFile(MediaImage("image", primary, listOf(primary, backup)), temp, client))
            assertEquals(listOf(primary, backup), requested)
            assertEquals("original image", temp.readText())
        } finally { temp.delete() }
    }

    @Test fun retriesEmptyResponseAndDoesNotLeavePreviousPartialFile() {
        val temp = File.createTempFile("image-test-", ".jpg")
        var requests = 0
        temp.writeText("previous partial response")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("test")
                .body((if (requests == 1) "" else "image").toResponseBody("image/jpeg".toMediaType())).build()
        }.build()
        try {
            downloadImageToFile(MediaImage("image", primary), temp, client)
            assertEquals(2, requests)
            assertEquals("image", temp.readText())
        } finally { temp.delete() }
    }
}
