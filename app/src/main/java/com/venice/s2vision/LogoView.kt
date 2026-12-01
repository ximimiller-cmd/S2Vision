package com.venice.s2vision

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

class LogoView(
    ctx: Context,
    private val wm: WindowManager,
    private val lp: WindowManager.LayoutParams,
    private val onTap: () -> Unit
) : View(ctx) {

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC4101014.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = 0xFF38E0A0.toInt()
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF38E0A0.toInt()
        textSize = 44f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var dx = 0
    private var dy = 0
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - 8f
        c.drawCircle(cx, cy, r, bg)
        c.drawCircle(cx, cy, r, ring)
        c.drawText("S2", cx, cy + txt.textSize / 3f, txt)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dx = lp.x - e.rawX.toInt()
                dy = lp.y - e.rawY.toInt()
                downX = e.rawX
                downY = e.rawY
                downT = SystemClock.elapsedRealtime()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                lp.x = (e.rawX + dx).toInt()
                lp.y = (e.rawY + dy).toInt()
                runCatching { wm.updateViewLayout(this, lp) }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val moved = abs(e.rawX - downX) > 16 || abs(e.rawY - downY) > 16
                if (!moved && SystemClock.elapsedRealtime() - downT < 400) onTap()
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
