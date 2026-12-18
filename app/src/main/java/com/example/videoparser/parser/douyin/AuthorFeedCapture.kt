package com.example.videoparser.parser.douyin

import com.example.videoparser.core.RustCore
import com.example.videoparser.model.AuthorPage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.google.gson.JsonParser

/** Only the selected author's official post feed is eligible for capture. */
internal fun isAuthorFeedUrl(raw: String, secUid: String): Boolean {
    val url = raw.toHttpUrlOrNull() ?: return false
    return url.scheme == "https" && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
        url.host in setOf("www.douyin.com", "www.iesdouyin.com", "api.amemv.com") &&
        url.encodedPath in setOf("/aweme/v1/web/aweme/post/", "/web/api/v2/aweme/post/", "/aweme/v1/aweme/post/") &&
        listOfNotNull(url.queryParameter("sec_user_id"), url.queryParameter("sec_uid"))
            .let { it.isNotEmpty() && it.all { value -> value == secUid } } &&
        listOf("sec_user_id", "sec_uid").all { url.queryParameterValues(it).size <= 1 }
}

internal data class AuthorFeedResponse(val status: Int, val body: String)

/** The origin-restricted browser bridge never accepts unrelated APIs or another author's feed. */
internal fun decodeAuthorFeedMessage(message: String, secUid: String): AuthorFeedResponse? = runCatching {
    if (message.length > 12 * 1024 * 1024) return null
    val root = JsonParser.parseString(message).asJsonObject
    if (!isAuthorFeedUrl(root.get("url").asString, secUid)) return null
    val status = root.get("status").asInt
    val body = root.get("body").asString
    if (status !in 100..599 || body.length > 5 * 1024 * 1024) return null
    AuthorFeedResponse(status, body)
}.getOrNull()

internal fun decodeAuthorPage(json: String, secUid: String): AuthorPage? =
    RustCore.decode("douyinProfile", json, AuthorPage::class.java, secUid)

/** A duplicate cursor is not proof that all works were loaded. */
internal class AuthorFeedAccumulator(private val limit: Int = 10_000) {
    private val posts = linkedMapOf<String, com.example.videoparser.model.AuthorPost>()
    var complete = false
        private set
    var cursor: String? = null
        private set
    val size: Int get() = posts.size
    fun snapshot() = posts.values.toList()
    fun accept(page: AuthorPage): Boolean {
        if (page.error != null || complete) return false
        val initial = cursor == null
        // The official page may re-fetch its first page; do not move backwards.
        if (!initial && page.cursor == "0" && page.hasMore) return false
        val oldSize = posts.size
        for (post in page.posts) {
            check(post.id in posts || posts.size < limit) { "已达到 $limit 条作品，请先保存当前列表" }
            posts.putIfAbsent(post.id, post)
        }
        if (page.cursor == cursor && !initial && page.hasMore) return posts.size > oldSize
        cursor = page.cursor
        complete = !page.hasMore
        return initial || oldSize != posts.size || complete
    }
}
