package com.example.videoparser.model

enum class VideoPlatform { DOUYIN, BILIBILI, X, PIXIV }

data class MediaVariant(
    val id: String,
    val label: String,
    val videoUrl: String,
    val audioUrl: String? = null,
    val refererUrl: String? = null,
    val fallbackVideoUrls: List<String> = emptyList(),
    val fallbackAudioUrls: List<String> = emptyList(),
    val segments: List<List<String>>? = null,
    val animatedGif: Boolean = false
)
data class MediaImage(
    val id: String,
    val url: String,
    val fallbackUrls: List<String> = emptyList(),
    val previewUrl: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val motionVariants: List<MediaVariant> = emptyList(),
    val motionMediaId: String? = null,
    val motionSourceEdge: Int = 0
)
data class VideoInfo(
    val platform: VideoPlatform,
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val variants: List<MediaVariant>,
    val images: List<MediaImage> = emptyList(),
    val novelText: String? = null
)
enum class ParseFailure { INVALID_LINK, NETWORK, LOGIN_REQUIRED, NO_MEDIA, MALFORMED, PLATFORM_BLOCKED }
sealed interface ParseResult {
    data class Success(val video: VideoInfo): ParseResult
    data class Profile(val platform: VideoPlatform, val id: String): ParseResult
    data class Failure(val reason: ParseFailure): ParseResult
}

data class AuthorPost(
    val id: String, val title: String, val author: String, val coverUrl: String?,
    val kind: String, val imageCount: Int, val url: String
)
data class AuthorPage(
    val posts: List<AuthorPost>, val hasMore: Boolean, val cursor: String, val error: String?
)
