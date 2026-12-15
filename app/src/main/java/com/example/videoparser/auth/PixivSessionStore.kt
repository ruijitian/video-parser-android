package com.example.videoparser.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.videoparser.parser.pixiv.sanitizePixivCookie
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class PixivSessionStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun cookieHeader(): String? {
        val encrypted = preferences.getString(SESSION_KEY, null) ?: return null
        val cookie = runCatching {
            val packed = Base64.decode(encrypted, Base64.NO_WRAP)
            require(packed.size > IV_LENGTH)
            val buffer = ByteBuffer.wrap(packed)
            val iv = ByteArray(IV_LENGTH).also(buffer::get)
            val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            sanitizePixivCookie(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        }.getOrNull()
        if (cookie == null) clear()
        return cookie
    }

    fun save(rawCookie: String): Boolean = runCatching {
        val cookie = sanitizePixivCookie(rawCookie) ?: return false
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(cookie.toByteArray(Charsets.UTF_8))
        val packed = ByteBuffer.allocate(cipher.iv.size + ciphertext.size)
            .put(cipher.iv)
            .put(ciphertext)
            .array()
        preferences.edit()
            .putString(SESSION_KEY, Base64.encodeToString(packed, Base64.NO_WRAP))
            .commit()
    }.getOrDefault(false)

    fun clear() {
        preferences.edit().remove(SESSION_KEY).commit()
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null); deleteEntry(KEY_ALIAS) }
        }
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

    private companion object {
        const val PREFERENCES = "pixiv_session"
        const val SESSION_KEY = "encrypted_cookie_allowlist"
        const val KEY_ALIAS = "video_parser_pixiv_session_v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}
