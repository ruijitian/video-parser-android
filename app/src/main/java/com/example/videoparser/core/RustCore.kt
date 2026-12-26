package com.example.videoparser.core

import com.example.videoparser.model.MediaImage
import com.example.videoparser.model.MediaVariant
import com.google.gson.Gson

/** Platform-independent parsing lives in the versioned Rust core. */
internal object RustCore {
    private val gson = Gson()
    init {
        System.loadLibrary("videoparser_core")
        check(transform("version", "", "") == "0.14.3") { "解析核心版本不匹配" }
    }
    external fun transform(operation: String, input: String, context: String): String?
    external fun inspectMp4(bytes: ByteArray, start: Long): LongArray
    external fun encodeGif(path: String, width: Int, height: Int, frames: Int, durationCs: Int, pixels: java.util.function.IntFunction<IntArray>)
    fun url(input: String, policy: String): String? = transform("url", input, policy)
    fun json(value: Any): String = gson.toJson(value)
    fun <T> decode(operation: String, input: String, type: Class<T>, context: String = ""): T? =
        transform(operation, input, context)?.let { gson.fromJson(it, type) }
}

internal data class DouyinMedia(
    val title: String, val author: String, val coverUrl: String?,
    val variants: List<MediaVariant>, val images: List<MediaImage>,
    val mediaId: String?, val sourceEdge: Int, val maxEdge: Int, val fallbackVariant: MediaVariant?
)
internal data class MergedVariants(val variants: List<MediaVariant>, val maxEdge: Int)
internal data class BiliView(val cid: Long = 0, val title: String = "", val author: String = "", val coverUrl: String? = null, val error: String? = null)
internal data class BiliPlay(val quality: Int = 32, val accepted: List<Int> = emptyList(), val variants: List<MediaVariant> = emptyList(), val error: String? = null)
internal data class XMedia(
    val id: String = "", val title: String = "", val author: String = "", val coverUrl: String? = null,
    val variants: List<MediaVariant> = emptyList(), val images: List<MediaImage> = emptyList(), val error: String? = null
)
internal data class PixivMedia(
    val id: String = "",
    val title: String = "",
    val author: String = "",
    val coverUrl: String? = null,
    val images: List<MediaImage> = emptyList(),
    val novelText: String? = null,
    val error: String? = null
)
