package com.example.videoparser

import android.content.Context
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import com.example.videoparser.download.MediaDownloadRepository
import com.example.videoparser.model.MediaVariant
import com.example.videoparser.model.VideoPlatform
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File

/** Push a short MP4 as gif-fixture.mp4 to the target's external files directory before running. */
internal fun exerciseGifSave(context: Context): String {
    val fixture = File(context.getExternalFilesDir(null), "gif-fixture.mp4")
    check(fixture.length() in 1..1_000_000) { "Missing GIF regression fixture: $fixture" }
    val bytes = fixture.readBytes()
    val reader = MediaMetadataRetriever()
    val metadata = try {
        reader.setDataSource(fixture.absolutePath)
        listOf(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
            MediaMetadataRetriever.METADATA_KEY_DURATION).map { reader.extractMetadata(it) }
    } finally { reader.release() }
    val client = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(bytes.toResponseBody("video/mp4".toMediaType())).build()
    }.build()
    val result = runBlocking {
        MediaDownloadRepository(context, client).download(
            MediaVariant("sample", "480×480", "https://video.twimg.com/tweet_video/sample.mp4", animatedGif = true),
            "VP-GIF-device-regression", VideoPlatform.X)
    }
    val uri = result.getOrElse { throw AssertionError("Android metadata (w,h,ms)=$metadata", it) }
    val resolver = context.contentResolver
    check(resolver.getType(uri) == "image/gif")
    val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)!!.use {
        check(it.moveToFirst()); it.getString(0)
    }
    check(name.endsWith(".gif"))
    return "Android metadata (w,h,ms)=$metadata; MediaStore=$uri; name=$name; MIME=image/gif\n"
}
