package com.example.videoparser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.videoparser.model.VideoPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.haooz.nexioui.text.NexioText as Text
import com.haooz.nexioui.surface.Surface
import java.net.URI

@Composable
internal fun VideoCoverPreview(
    coverUrl: String?,
    platform: VideoPlatform,
    client: OkHttpClient,
    contentDescription: String,
    aspect: Float = 16f / 9f,
    maxEdge: Int = 1280,
    shape: androidx.compose.ui.graphics.Shape = AppUi.cardShape
) {
    val palette = LocalAppPalette.current
    var bitmap by remember(coverUrl) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(coverUrl) { mutableStateOf(normalizeCoverUrl(coverUrl) != null) }

    LaunchedEffect(coverUrl, platform, client, maxEdge) {
        val url = normalizeCoverUrl(coverUrl)
        loading = url != null
        bitmap = if (url == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                val key = "$url#$maxEdge"
                coverBitmapCache.get(key) ?: loadCoverBitmap(url, platform, client, maxEdge)
                    ?.also { coverBitmapCache.put(key, it) }
            }
        }
        loading = false
    }

    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    Surface(
        modifier = Modifier.fillMaxWidth().aspectRatio(aspect),
        shape = shape,
        color = palette.subtleSurface,
        shadowElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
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
                        coverUrl.isNullOrBlank() -> "暂无预览图"
                        loading -> "正在加载预览图…"
                        else -> "预览图暂不可用"
                    },
                    color = palette.mutedText,
                    fontSize = AppUi.caption
                )
            }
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
    client: OkHttpClient,
    maxEdge: Int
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
    client.newCall(request)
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
            while (bounds.outWidth / sampleSize > maxEdge || bounds.outHeight / sampleSize > maxEdge) {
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

/** Reuse decoded thumbnails while keeping total retained bitmap memory bounded. */
private val coverBitmapCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
}
