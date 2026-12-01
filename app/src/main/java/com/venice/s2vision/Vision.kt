package com.venice.s2vision

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.util.concurrent.atomic.AtomicBoolean

object Vision {

    private const val TARGET_W = 320

    data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        val cx get() = (l + r) * 0.5f
        val cy get() = (t + b) * 0.5f
        val w get() = r - l
        val h get() = b - t
    }

    private val RED_LO1 = Scalar(0.0, 110.0, 70.0)
    private val RED_HI1 = Scalar(10.0, 255.0, 255.0)
    private val RED_LO2 = Scalar(168.0, 110.0, 70.0)
    private val RED_HI2 = Scalar(180.0, 255.0, 255.0)

    private val busy = AtomicBoolean(false)

    private val rgba = Mat()
    private val rgb = Mat()
    private val hsv = Mat()
    private val m1 = Mat()
    private val m2 = Mat()
    private val mask = Mat()
    private val k5 = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
    private val k3 = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))

    fun detect(src: Bitmap, screenW: Int, screenH: Int): List<Box> {
        if (!busy.compareAndSet(false, true)) return emptyList()
        try {
            val sw = minOf(TARGET_W, src.width)
            val sh = (src.height * (sw.toFloat() / src.width)).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(src, sw, sh, false)

            Utils.bitmapToMat(small, rgba)
            if (small !== src) small.recycle()

            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)

            Core.inRange(hsv, RED_LO1, RED_HI1, m1)
            Core.inRange(hsv, RED_LO2, RED_HI2, m2)
            Core.add(m1, m2, mask)

            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, k5)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, k3)

            val contours = ArrayList<MatOfPoint>()
            Imgproc.findContours(
                mask, contours, Mat(),
                Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE
            )

            val k = screenW.toFloat() / sw
            val minH = sh * 0.05f
            val raw = ArrayList<Box>()

            for (c in contours) {
                val r: Rect = Imgproc.boundingRect(c)
                val area = r.width * r.height
                if (r.height < minH || area < 90) continue
                val asp = r.width.toFloat() / r.height
                if (asp < 0.18f || asp > 1.5f) continue
                val fill = Imgproc.contourArea(c) / area.toDouble()
                if (fill < 0.16) continue

                raw.add(Box(r.x * k, r.y * k, (r.x + r.width) * k, (r.y + r.height) * k))
            }
            contours.forEach { it.release() }

            return nms(raw)
        } catch (t: Throwable) {
            return emptyList()
        } finally {
            busy.set(false)
        }
    }

    private fun nms(input: List<Box>): List<Box> {
        val out = ArrayList<Box>()
        for (b in input.sortedByDescending { it.w * it.h }) {
            var ok = true
            for (o in out) {
                if (iou(b, o) > 0.35f) {
                    ok = false
                    break
                }
            }
            if (ok) out.add(b)
        }
        return out
    }

    private fun iou(a: Box, b: Box): Float {
        val l = maxOf(a.l, b.l)
        val t = maxOf(a.t, b.t)
        val r = minOf(a.r, b.r)
        val bo = minOf(a.b, b.b)
        if (r <= l || bo <= t) return 0f
        val inter = (r - l) * (bo - t)
        return inter / (a.w * a.h + b.w * b.h - inter)
    }
}
