package com.example.videoparser.model

enum class VideoPlatform { DOUYIN, BILIBILI, X }

data class MediaVariant(
    val id: String,
    val label: String,
    val videoUrl: String,
    val audioUrl: String? = null,
    val refererUrl: String? = null,
    val fallbackVideoUrls: List<String> = emptyList(),
    val fallbackAudioUrls: List<String> = emptyList()
)
data class MediaImage(val id: String, val url: String, val fallbackUrls: List<String> = emptyList())
data class VideoInfo(
    val platform: VideoPlatform,
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val variants: List<MediaVariant>,
    val images: List<MediaImage> = emptyList()
)
enum class ParseFailure { INVALID_LINK, NETWORK, LOGIN_REQUIRED, NO_MEDIA, MALFORMED, PLATFORM_BLOCKED }
sealed interface ParseResult { data class Success(val video: VideoInfo): ParseResult; data class Failure(val reason: ParseFailure): ParseResult }
