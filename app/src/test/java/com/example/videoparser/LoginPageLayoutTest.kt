package com.example.videoparser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginPageLayoutTest {
    @Test fun pinchingAtRightHandLoginEntryKeepsItUnderTheFingers() {
        val camera = LoginCamera().move(360, 600, 1.8f, 330f, 120f, 330f, 120f)
        assertEquals(330f, 180f + camera.dx + (330f - 180f) * camera.scale, 0.001f)
        assertEquals(120f, 300f + camera.dy + (120f - 300f) * camera.scale, 0.001f)
    }

    @Test fun movingPinchFocusMovesTheSamePagePoint() {
        val old = LoginCamera(1f, 20f, -30f)
        val next = old.move(360, 600, 1.5f, 240f, 260f, 255f, 273f)
        assertEquals(255f, 180f + next.dx + (240f - 180f - old.dx) * next.scale, 0.001f)
        assertEquals(273f, 300f + next.dy + (260f - 300f - old.dy) * next.scale, 0.001f)
    }

    @Test fun logicalViewportDoesNotReflowDuringPinch() {
        val a = loginPageLayout(360, 600, LoginCamera(0.5f))
        val b = loginPageLayout(360, 600, LoginCamera(2f))
        assertEquals(a.webWidth, b.webWidth)
        assertEquals(a.webHeight, b.webHeight)
        assertEquals(360f, a.scale * a.webHeight, 0f)
        assertEquals(600f, a.scale * a.webWidth, 0f)
    }

    @Test fun zoomHasFiniteBoundsForRepeatedPinches() {
        assertEquals(0.5f, LoginCamera().move(360,600,0.01f,0f,0f,0f,0f).scale, 0f)
        assertEquals(2f, LoginCamera().move(360,600,100f,0f,0f,0f,0f).scale, 0f)
    }

    @Test fun invalidGestureValuesKeepAUsableDefault() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { invalid ->
            val camera = LoginCamera(1.7f, 4f, -5f)
            assertEquals(camera, camera.move(360, 600, invalid, 0f, 0f, 0f, 0f))
        }
    }

    @Test fun rotatedAndScaledContentStillCoversTheWholeTouchArea() {
        for ((width, height) in listOf(360 to 601, 1081 to 1937, 720 to 360)) {
            for (zoom in listOf(0.5f, 0.8f, 1f, 1.2f, 1.7f, 2f)) {
                val camera = LoginCamera().move(width, height, zoom, 0f, 0f, -10000f, 10000f)
                val layout = loginPageLayout(width, height, camera)
                val centerX = layout.webWidth / 2f + layout.translationX
                val centerY = layout.webHeight / 2f + layout.translationY
                val halfWidth = layout.webHeight * layout.scale / 2f
                val halfHeight = layout.webWidth * layout.scale / 2f
                assertTrue(centerX - halfWidth <= 0.01f)
                assertTrue(centerX + halfWidth >= width - 0.01f)
                assertTrue(centerY - halfHeight <= 0.01f)
                assertTrue(centerY + halfHeight >= height - 0.01f)
            }
        }
    }
}
