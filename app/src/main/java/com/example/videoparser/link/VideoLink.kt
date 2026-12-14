package com.example.videoparser.link

import com.example.videoparser.core.RustCore
import com.example.videoparser.model.VideoPlatform
import java.net.URI

data class VideoLink(val platform: VideoPlatform, val uri: URI, val id: String?, val kind: String? = null) {
    companion object {
        fun parse(raw: String): Result<VideoLink> = runCatching {
            val parsed = RustCore.decode("link", raw, ParsedLink::class.java)
                ?: throw IllegalArgumentException("链接内容过长或格式不正确")
            require(parsed.error == null) { parsed.error.orEmpty() }
            VideoLink(VideoPlatform.valueOf(requireNotNull(parsed.platform)), URI(requireNotNull(parsed.uri)), parsed.id, parsed.kind)
        }
    }
}

private data class ParsedLink(val platform: String?, val uri: String?, val id: String?, val kind: String?, val error: String?)
