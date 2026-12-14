package com.example.videoparser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.videoparser.model.VideoPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import top.yukonga.miuix.kmp.basic.Text
import java.net.URI
import java.util.concurrent.TimeUnit

@Composable
internal fun VideoCoverPreview(
    coverUrl: String?,
    platform: VideoPlatform,
    client: OkHttpClient,
    contentDescription: String
) {
    val palette = LocalAppPalette.current
    var bitmap by remember(coverUrl) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(coverUrl) { mutableStateOf(normalizeCoverUrl(coverUrl) != null) }

    LaunchedEffect(coverUrl, platform, client) {
        val url = normalizeCoverUrl(coverUrl)
        loading = url != null
        bitmap = if (url == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                loadCoverBitmap(url, platform, client)
            }
        }
        loading = false
    }

    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        Modifier.fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.subtleSurface),
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(
                when {
                    coverUrl.isNullOrBlank() -> "暂无封面"
                    loading -> "正在加载封面…"
                    else -> "封面暂不可用"
                },
                color = palette.mutedText
            )
        }
    }
}

internal fun normalizeCoverUrl(rawUrl: String?): String? {
    val raw = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val httpsUrl = when {
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("http://", ignoreCase = true) -> "https://${raw.substring(7)}"
        else -> raw
    }
    val uri = runCatching { URI(httpsUrl) }.getOrNull() ?: return null
    val valid = httpsUrl.takeIf {
        uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank()
    } ?: return null
    // Thumbnails stay bounded; saving still uses the original image URL.
    return if (uri.host.equals("pbs.twimg.com", ignoreCase = true) && uri.path.startsWith("/media/")) {
        valid.toHttpUrlOrNull()?.newBuilder()?.setQueryParameter("name", "medium")?.build()?.toString()
    } else valid
}

private fun loadCoverBitmap(
    url: String,
    platform: VideoPlatform,
    client: OkHttpClient
): Bitmap? = runCatching {
    val referer = when (platform) {
        VideoPlatform.BILIBILI -> "https://www.bilibili.com/"
        VideoPlatform.DOUYIN -> "https://www.douyin.com/"
        VideoPlatform.X -> "https://x.com/"
        VideoPlatform.PIXIV -> "https://www.pixiv.net/"
    }
    val request = Request.Builder()
        .url(url)
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
        .header("Referer", referer)
        .build()
    client.newBuilder()
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
        .newCall(request)
        .execute()
        .use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            if (body.contentLength() > MAX_COVER_BYTES) return null
            val source = body.source()
            source.request(MAX_COVER_BYTES + 1L)
            if (source.buffer.size > MAX_COVER_BYTES) return null
            val bytes = source.readByteArray()
            if (bytes.isEmpty()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1280 || bounds.outHeight / sampleSize > 720) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
}.getOrNull()

private const val MAX_COVER_BYTES = 4L * 1024L * 1024L
