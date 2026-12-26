package com.example.videoparser

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlin.math.hypot

/** Scales the rotated Android view, independently of the website's viewport zoom policy. */
internal class LoginWebViewport(context: Context) : FrameLayout(context) {
    private var camera = LoginCamera()
    private var span = 0f
    private var focusX = 0f
    private var focusY = 0f
    private var consumingPinch = false

    init { isMotionEventSplittingEnabled = false }

    private fun updateCamera(next: LoginCamera) {
        if (next == camera) return
        camera = next
        positionChildren(false)
    }

    private fun cancelChild(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        try { super.dispatchTouchEvent(cancel) } finally { cancel.recycle() }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                consumingPinch = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!consumingPinch) {
                    cancelChild(event)
                    consumingPinch = true
                }
                if (event.pointerCount == 2) trackPair(event, 0, 1, move = false)
            }
            MotionEvent.ACTION_MOVE -> if (consumingPinch && event.pointerCount == 2) {
                trackPair(event, 0, 1, move = true)
            }
            MotionEvent.ACTION_POINTER_UP -> if (event.pointerCount == 3) {
                // Resume with the two surviving fingers without jumping to a new midpoint.
                val lifted = event.actionIndex
                trackPair(event, if (lifted == 0) 1 else 0, if (lifted == 2) 1 else 2, move = false)
            }
        }
        // A single finger always belongs to the webpage, including scrolling and form sliders.
        val handled = consumingPinch || super.dispatchTouchEvent(event)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            consumingPinch = false
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    private fun trackPair(event: MotionEvent, a: Int, b: Int, move: Boolean) {
        val ax = event.getX(a); val ay = event.getY(a)
        val bx = event.getX(b); val by = event.getY(b)
        val x = (ax + bx) / 2f; val y = (ay + by) / 2f
        val distance = hypot(ax - bx, ay - by)
        if (move) {
            val factor = if (span >= 1f && distance >= 1f) distance / span else 1f
            updateCamera(camera.move(width, height, factor, focusX, focusY, x, y))
        }
        span = distance
        focusX = x
        focusY = y
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val geometry = loginPageLayout(width, height, camera)
        for (index in 0 until childCount) {
            getChildAt(index).measure(
                MeasureSpec.makeMeasureSpec(geometry.webWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(geometry.webHeight, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        camera = camera.move(width, height, 1f, 0f, 0f, 0f, 0f)
        positionChildren(true)
    }

    private fun positionChildren(layoutChildren: Boolean) {
        val geometry = loginPageLayout(width, height, camera)
        for (index in 0 until childCount) {
            getChildAt(index).apply {
                if (layoutChildren) layout(0, 0, measuredWidth, measuredHeight)
                pivotX = measuredWidth / 2f
                pivotY = measuredHeight / 2f
                rotation = 90f
                scaleX = geometry.scale
                scaleY = geometry.scale
                translationX = geometry.translationX
                translationY = geometry.translationY
            }
        }
    }
}
