package com.example.videoparser.auth

import com.google.gson.JsonParser
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class BilibiliFingerprint(val buvid3: String, val buvid4: String?) {
    fun webViewSetCookieHeaders(): List<String> = buildList {
        add("buvid3=$buvid3; Domain=bilibili.com; Path=/; Secure")
        buvid4?.let { add("buvid4=$it; Domain=bilibili.com; Path=/; Secure") }
    }
}

internal object BilibiliFingerprintProvider {
    private const val FINGERPRINT_URL = "https://api.bilibili.com/x/frontend/finger/spi"
    private const val FINGERPRINT_REFERER = "https://space.bilibili.com/"
    private const val MAX_RESPONSE_LENGTH = 64 * 1024
    private val cookieValue = Regex("[A-Za-z0-9._~+/=-]{16,256}")

    fun fetch(client: OkHttpClient, userAgent: String): BilibiliFingerprint? = runCatching {
        val request = Request.Builder()
            .url(FINGERPRINT_URL)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", FINGERPRINT_REFERER)
            .header("User-Agent", userAgent)
            .get()
            .build()
        client.newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
            .newCall(request)
            .execute()
            .use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string()?.takeIf { it.length <= MAX_RESPONSE_LENGTH } ?: return null
                decode(body)
            }
    }.getOrNull()

    fun decode(json: String): BilibiliFingerprint? = runCatching {
        if (json.length > MAX_RESPONSE_LENGTH) return null
        val root = JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject ?: return null
        if (root.get("code")?.asInt != 0) return null
        val data = root.getAsJsonObject("data") ?: return null
        val buvid3 = safeCookieValue(data.get("b_3")?.takeIf { it.isJsonPrimitive }?.asString)
            ?: return null
        val buvid4 = safeCookieValue(data.get("b_4")?.takeIf { it.isJsonPrimitive }?.asString)
        BilibiliFingerprint(buvid3, buvid4)
    }.getOrNull()

    private fun safeCookieValue(value: String?): String? = value?.takeIf(cookieValue::matches)
}
