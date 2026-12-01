package com.venice.s2vision

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.atomic.AtomicBoolean

class TouchAccessibility : AccessibilityService() {

    companion object {
        @Volatile var instance: TouchAccessibility? = null
        private const val DUR = 12L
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

    private fun push() {
        val p = Path().apply { moveTo(fx, fy) }
        val s = GestureDescription.StrokeDescription(p, 0, DUR, true)
        val
