package com.venice.s2vision

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.atomic.AtomicBoolean

class TouchAccessibility : AccessibilityService() {

    companion object {
        @Volatile var instance: TouchAccessibility? = null
        private const val DUR = 18L
    }

    private var fx = 0f
    private var fy = 0f
    private var down = false
    private var stroke: GestureDescription.StrokeDescription? = null

    private val busy = AtomicBoolean(false)
    private var pendX = 0f
    private var pendY = 0f
    private var hasPend = false

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        down = false
        stroke = null
        super.onDestroy()
    }

    fun moveTo(x: Float, y: Float) {
        if (!down) {
            fx = x
            fy = y
            down = true
            push()
            return
        }
        pendX = x
        pendY = y
        hasPend = true
        pump()
    }

    fun release() {
        if (!down) return
        hasPend = false
        val s = stroke
        if (s == null) {
            down = false
            return
        }
        val p = Path().apply { moveTo(fx, fy) }
        stroke = null
        down = false
        val g = GestureDescription.Builder()
            .addStroke(s.continueStroke(p, 0, DUR, false))
            .build()
        dispatchGesture(g, null, null)
    }

    /** Отдельный палец, не мешает удержанию аима. */
    fun tap(x: Float, y: Float) {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 40))
            .build()
        dispatchGesture(g, null, null)
    }

    private fun push() {
        val p = Path().apply { moveTo(fx, fy) }
        val s = GestureDescription.StrokeDescription(p, 0, DUR, true)
        val g = GestureDescription.Builder().addStroke(s).build()
        busy.set(true)
        dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) {
                stroke = s
                busy.set(false)
                pump()
            }

            override fun onCancelled(d: GestureDescription?) {
                busy.set(false)
                stroke = null
                down = false
            }
        }, null)
    }

    private fun pump() {
        if (!hasPend || !down) return
        if (!busy.compareAndSet(false, true)) return
        val s = stroke
        if (s == null) {
            busy.set(false)
            return
        }

        val tx = pendX
        val ty = pendY
        hasPend = false

        val p = Path().apply {
            moveTo(fx, fy)
            lineTo(tx, ty)
        }
        val next = s.continueStroke(p, 0, DUR, true)
        val g = GestureDescription.Builder().addStroke(next).build()

        dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) {
                fx = tx
                fy = ty
                stroke = next
                busy.set(false)
                pump()
            }

            override fun onCancelled(d: GestureDescription?) {
                busy.set(false)
                stroke = null
                down = false
            }
        }, null)
    }
}
