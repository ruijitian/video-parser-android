package com.example.videoparser

import kotlin.math.ceil

internal const val MIN_LOGIN_PAGE_ZOOM = 0.5f
internal const val MAX_LOGIN_PAGE_ZOOM = 2f

internal data class LoginPageLayout(
    val webWidth: Int,
    val webHeight: Int,
    val scale: Float,
    val translationX: Float,
    val translationY: Float
)

internal data class LoginCamera(val scale: Float = 1f, val dx: Float = 0f, val dy: Float = 0f) {
    // dx/dy are offsets of the rendered page center from the host center (in screen pixels).
    fun move(w: Int, h: Int, factor: Float, fromX: Float, fromY: Float, toX: Float, toY: Float): LoginCamera {
        if (!factor.isFinite() || factor <= 0f) return this
        val next = (scale * factor).coerceIn(MIN_LOGIN_PAGE_ZOOM, MAX_LOGIN_PAGE_ZOOM)
        val ratio = next / scale
        fun axis(size: Int, old: Float, from: Float, to: Float): Float {
            val half = size / 2f
            val bound = half * (next / MIN_LOGIN_PAGE_ZOOM - 1f)
            return (to - half - ratio * (from - half - old)).coerceIn(-bound, bound)
        }
        return LoginCamera(next, axis(w, dx, fromX, toX), axis(h, dy, fromY, toY))
    }
}

internal fun loginPageLayout(width: Int, height: Int, camera: LoginCamera): LoginPageLayout {
    // Measure once per host size. Pinching must not reflow the DOM out from under the fingers.
    val webWidth = ceil(height.toDouble() / MIN_LOGIN_PAGE_ZOOM).toInt().coerceAtLeast(1)
    val webHeight = ceil(width.toDouble() / MIN_LOGIN_PAGE_ZOOM).toInt().coerceAtLeast(1)
    return LoginPageLayout(webWidth, webHeight, camera.scale,
        (width - webWidth) / 2f + camera.dx, (height - webHeight) / 2f + camera.dy)
}
