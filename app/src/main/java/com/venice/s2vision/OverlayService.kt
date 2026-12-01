package com.venice.s2vision

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class OverlayService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "rc"
        const val EXTRA_DATA = "data"
        private const val CH = "s2v"
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: android.content.SharedPreferences

    private var logo: LogoView? = null
    private var esp: EspView? = null
    private var menu: View? = null

    private var viewW = 0
    private var viewH = 0
    private var imgW = 0
    private var imgH = 0

    private val main = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var display: android.hardware.display.VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var imgThread: HandlerThread? = null

    private var lastFrame = 0L
    private var frames = 0L
    private var boxes: List<Pair<Vision.Box, Long>> = emptyList()
    private var lastTap = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("cfg", MODE_PRIVATE)

        val loaded = runCatching { org.opencv.android.OpenCVLoader.initLocal() }.getOrDefault(false)
        if (!loaded) runCatching { org.opencv.android.OpenCVLoader.initDebug() }

        addEsp()
        addLogo()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        foreground()
        val rc = intent?.getIntExtra(EXTRA_RESULT_CODE, -1)
