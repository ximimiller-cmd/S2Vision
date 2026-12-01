package com.venice.s2vision

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

object Vision {

    data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        val cx: Float get() = (l + r) / 2f
        val cy: Float get() = (t + b) / 2f
        val area: Float get() = (r - l) * (b - t)
    }

    private val rgba = Mat()
    private val hsv = Mat()
    private val mask = Mat()
    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))

    @Synchronized
    fun detect(bmp: Bitmap, minArea: Double, hMin: Int, hMax: Int, sMin: Int, vMin: Int): List<Box> {
        Utils.bitmapToMat(bmp, rgba)
        Imgproc.cvtColor(rgba, hsv, Imgproc.COLOR_RGBA2HSV)
        Core.inRange(
            hsv,
            Scalar(hMin.toDouble(), sMin.toDouble(), vMin.toDouble()),
            Scalar(hMax.toDouble(), 255.0, 255.0),
            mask
        )
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)

        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(mask, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

        val out = ArrayList<Box>()
        for (c in contours) {
            val r = Imgproc.boundingRect(c)
            if (r.area() >= minArea) {
                out.add(Box(r.x.toFloat(), r.y.toFloat(), (r.x + r.width).toFloat(), (r.y + r.height).toFloat()))
            }
            c.release()
        }
        return out
    }
}
