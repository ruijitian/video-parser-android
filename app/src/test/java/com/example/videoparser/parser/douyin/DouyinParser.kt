package com.example.videoparser.parser.douyin

import com.example.videoparser.core.RustCore
import com.example.videoparser.model.MediaImage
import com.google.gson.JsonObject
import com.google.gson.JsonParser

// Preserve old contract fixtures without shipping obsolete Kotlin parsers in the APK.
internal fun parseDouyinH5Item(html: String): JsonObject? =
    RustCore.transform("item", html, "")?.let { JsonParser.parseString(it).asJsonObject }

internal fun extractDouyinImages(item: JsonObject): List<MediaImage> =
    RustCore.decode("images", item.toString(), Array<MediaImage>::class.java)?.toList().orEmpty()

internal fun readMp4Dimensions(bytes: ByteArray): Pair<Int, Int>? {
    val result = RustCore.inspectMp4(bytes, 0)
    return if (result[0] > 0 && result[1] > 0) result[0].toInt() to result[1].toInt() else null
}
