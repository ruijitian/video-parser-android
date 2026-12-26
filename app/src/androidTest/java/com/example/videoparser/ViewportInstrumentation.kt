package com.example.videoparser

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Local, account-free device regression. Runs against the real Android touch dispatcher. */
class ViewportInstrumentation : Instrumentation() {
    private var gifFixture = false
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); gifFixture = arguments?.getString("case") == "xGif"; start() }

    override fun onStart() {
        if (gifFixture) {
            val result = runCatching { exerciseGifSave(targetContext) }
            finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream", result.getOrElse { it.stackTraceToString() }) })
            return
        }
        val failure = AtomicReference<Throwable?>()
        runOnMainSync { try { exercise() } catch (error: Throwable) { failure.set(error) } }
        val error = failure.get()
        finish(if (error == null) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", error?.stackTraceToString() ?: "Pinch, pan, cancellation, rotated tap and single-finger drag: PASS\n") })
    }

    private fun exercise() {
        val host = LoginWebViewport(targetContext)
        val actions = mutableListOf<Int>()
        val taps = mutableListOf<Pair<Float, Float>>()
        val child = object : View(targetContext) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                actions.add(event.actionMasked)
                if (event.actionMasked == MotionEvent.ACTION_UP) taps.add(event.x to event.y)
                return true
            }
        }
        host.addView(child)
        val size = View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY)
        host.measure(size, size)
        host.layout(0, 0, 2000, 2000)
        var time = SystemClock.uptimeMillis()
        var down = time
        val x = 1380f
        fun send(action: Int, vararg ys: Float) {
            time += 16
            if (action == MotionEvent.ACTION_DOWN) down = time
            val props = Array(ys.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(ys.size) { i -> MotionEvent.PointerCoords().apply { this.x = x; y = ys[i]; pressure = 1f; this.size = 1f } }
            val ev = MotionEvent.obtain(down, time, action, ys.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { check(host.dispatchTouchEvent(ev)) } finally { ev.recycle() }
        }
        fun tap() { send(MotionEvent.ACTION_DOWN, 1000f); send(MotionEvent.ACTION_UP, 1000f) }
        tap()
        actions.clear()
        send(MotionEvent.ACTION_DOWN, 850f)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 850f, 1150f)
        for (span in 180..750 step 30) send(MotionEvent.ACTION_MOVE, 1000f - span, 1000f + span)
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 250f, 1750f)
        send(MotionEvent.ACTION_UP, 250f)
        check(child.scaleX > 1.1f && child.rotation == 90f) { "No rotated pinch scaling" }
        check(actions == listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)) { "Unexpected child events: $actions" }
        tap()
        check(taps.size == 2 && abs(taps[0].first - taps[1].first) < 1f && abs(taps[0].second - taps[1].second) < 1f) {
            "Tap did not hit the same local point: $taps"
        }
        val beforePan = child.translationY
        val scale = child.scaleY
        actions.clear()
        send(MotionEvent.ACTION_DOWN, 850f)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 850f, 1150f)
        send(MotionEvent.ACTION_MOVE, 950f, 1250f)
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 950f, 1250f)
        send(MotionEvent.ACTION_MOVE, 970f)
        send(MotionEvent.ACTION_UP, 970f)
        check(child.scaleY == scale && abs(child.translationY - beforePan - 100f) < 1f) { "Parallel drag did not pan at constant scale" }
        check(actions == listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)) { "Unexpected child events after pan: $actions" }
        val afterPan = child.translationY
        actions.clear()
        send(MotionEvent.ACTION_DOWN, 850f)
        send(MotionEvent.ACTION_MOVE, 970f)
        send(MotionEvent.ACTION_UP, 970f)
        check(actions == listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP) && child.translationY == afterPan) {
            "Single-finger web drag was intercepted: $actions"
        }
    }
}
