package com.example.videoparser.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.gson.JsonParser
import com.example.videoparser.parser.readParserText
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object BilibiliCookies {
    private val names = listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid")

    fun sanitize(raw: String): String? {
        val found = raw.split(';').mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val name = part.substring(0, separator).trim()
            if (name !in names) return@mapNotNull null
            val value = part.substring(separator + 1).trim()
            if (value.isEmpty() || value.any { it.isWhitespace() || it == ';' || it == '\r' || it == '\n' }) {
                return@mapNotNull null
            }
            name to value
        }.toMap()
        if (found["SESSDATA"].isNullOrBlank()) return null
        return names.mapNotNull { name -> found[name]?.let { "$name=$it" } }.joinToString("; ")
    }

    fun webViewSetCookieHeaders(raw: String?): List<String> {
        val sanitized = sanitize(raw ?: return emptyList()) ?: return emptyList()
        return sanitized.split("; ").map { cookie ->
            "$cookie; Domain=bilibili.com; Path=/; Secure; HttpOnly"
        }
    }
}

internal enum class SessionCheck { VALID, EXPIRED, UNAVAILABLE }

internal class BilibiliSessionStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun cookieHeader(): String? = runCatching {
        val encrypted = preferences.getString(SESSION_KEY, null) ?: return null
        val packed = Base64.decode(encrypted, Base64.NO_WRAP)
        require(packed.size > IV_LENGTH)
        val buffer = ByteBuffer.wrap(packed)
        val iv = ByteArray(IV_LENGTH).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        BilibiliCookies.sanitize(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
    }.getOrNull()

    fun saveVerified(rawCookie: String): Boolean {
        val cookieHeader = BilibiliCookies.sanitize(rawCookie) ?: return false
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(cookieHeader.toByteArray(Charsets.UTF_8))
        val encrypted = ByteBuffer.allocate(cipher.iv.size + ciphertext.size)
            .put(cipher.iv)
            .put(ciphertext)
            .array()
        return preferences.edit()
            .putString(SESSION_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .commit()
    }

    fun clear() {
        preferences.edit().remove(SESSION_KEY).commit()
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null); deleteEntry(KEY_ALIAS) }
        }
    }

    companion object {
        private const val PREFERENCES = "bilibili_session"
        private const val SESSION_KEY = "encrypted_cookie_allowlist"
        private const val KEY_ALIAS = "video_parser_bilibili_session_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_BITS = 128

        fun checkSession(rawCookie: String, client: OkHttpClient): SessionCheck {
            val cookieHeader = BilibiliCookies.sanitize(rawCookie) ?: return SessionCheck.EXPIRED
            return try {
                val request = Request.Builder()
                    .url("https://api.bilibili.com/x/web-interface/nav")
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://www.bilibili.com/")
                    .header("Cookie", cookieHeader)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use SessionCheck.UNAVAILABLE
                    val root = JsonParser.parseString(response.body?.readParserText().orEmpty()).asJsonObject
                    when (root["code"]?.asInt) {
                        -101 -> SessionCheck.EXPIRED
                        0 -> when (root.getAsJsonObject("data")?.get("isLogin")?.asJsonPrimitive?.takeIf { it.isBoolean }?.asBoolean) {
                            true -> SessionCheck.VALID
                            false -> SessionCheck.EXPIRED
                            null -> SessionCheck.UNAVAILABLE
                        }
                        else -> SessionCheck.UNAVAILABLE
                    }
                }
            } catch (_: Exception) { SessionCheck.UNAVAILABLE }
        }

        private fun key(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            return generator.generateKey()
        }

        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36"
    }
}
