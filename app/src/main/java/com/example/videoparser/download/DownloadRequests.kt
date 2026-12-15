package com.example.videoparser.download

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URI

/** Validate each redirect before sending it, closing every intermediate response. */
internal fun OkHttpClient.executeMediaRequest(
    initialUrl: String,
    addressLabel: String,
    checkedUri: (String) -> URI,
    request: (URI) -> Request,
    checkActive: () -> Unit,
    maxRedirects: Int = 5
): Response {
    var uri = checkedUri(initialUrl)
    var redirects = 0
    while (true) {
        checkActive()
        val response = newCall(request(uri)).execute()
        if (response.code !in 300..399) return response
        response.use {
            check(redirects++ < maxRedirects) { "${addressLabel}重定向次数过多" }
            val location = it.header("Location") ?: error("${addressLabel}重定向缺少目标")
            uri = checkedUri(uri.resolve(location).toString())
        }
    }
}
