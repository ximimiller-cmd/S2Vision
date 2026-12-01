package com.venice.s2vision

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View

class EspView(ctx: Context) : View(ctx) {

    var imgW = 1
    var imgH = 1
    var thickness = 3f
    var lines = true
    var color = 0xFF38E0A0.toInt()
    var boxes: List<Pair<Vision.Box, Long>> = emptyList()

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        val sx = width.toFloat() / imgW
        val sy = height.toFloat() / imgH
        val now = SystemClock.elapsedRealtime()

        stroke.strokeWidth = thickness
        stroke.color = color
        fill.color = color

        for ((b, t) in boxes) {
            if (now - t > 600) continue
            val l = b.l * sx
            val r = b.r * sx
            val top = b.t * sy
            val bot = b.b * sy
            c.drawRect(l, top, r, bot, stroke)
            val cx = (l + r) / 2f
            if (lines) c.drawLine(width / 2f, height.toFloat(), cx, bot, stroke)
            c.drawCircle(cx, (top + bot) / 2f, 5f, fill)
        }
    }
}
