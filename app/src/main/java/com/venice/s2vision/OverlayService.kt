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
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.Executors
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

    private var sw = 0
    private var sh = 0

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var projection: MediaProjection? = null
    private var display: android.hardware.display.VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var imgThread: HandlerThread? = null

    private var lastFrame = 0L
    private var boxes: List<Pair<Vision.Box, Long>> = emptyList()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        refreshMetrics()
        addEsp()
        addLogo()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        foreground()
        val rc = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (rc != -1 && data != null) startProjection(rc, data)
        return START_STICKY
    }

    private fun foreground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH, "S2Vision", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val n: Notification = Notification.Builder(this, CH)
            .setContentTitle("S2Vision")
            .setContentText("Оверлей активен")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, n)
        }
    }

    // ---------- окна ----------

    private fun addEsp() {
        val v = EspView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        wm.addView(v, lp)
        esp = v
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addLogo() {
        val v = LogoView(this)
        val size = dp(60)
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = dp(16)
        lp.y = dp(120)

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        wm.updateViewLayout(v, lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleMenu()
                    true
                }
                else -> false
            }
        }

        wm.addView(v, lp)
        logo = v
    }

    private fun toggleMenu() {
        if (menu != null) { closeMenu(); return }

        val root = buildMenu()
        val lp = WindowManager.LayoutParams(
            dp(272), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.CENTER
        wm.addView(root, lp)
        menu = root
    }

    private fun closeMenu() {
        menu?.let { runCatching { wm.removeView(it) } }
        menu = null
    }

    // ---------- меню ----------

    private fun buildMenu(): View {
        val c = Config.load(prefs)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(0xF20B0E13.toInt())
                setStroke(dp(1), 0xFF243040.toInt())
            }
        }

        val title = TextView(this).apply {
            text = "S2Vision"
            textSize = 17f
            setTextColor(0xFF4DFF9E.toInt())
            setPadding(0, 0, 0, dp(10))
        }
        box.addView(title)

        box.addView(sw("ESP", c.esp) { c.esp = it; save(c) })
        box.addView(slider("Дистанция ESP", c.espDist, 0, 1) { c.espDist = it == 1; save(c) })
        box.addView(slider("FOV круг", c.espFov, 0, 400) { c.espFov = it; save(c) })

        box.addView(spacer())

        box.addView(sw("Aimbot", c.aim) { c.aim = it; save(c) })
        box.addView(slider("FOV аима", c.aimFov, 40, 500) { c.aimFov = it; save(c) })
        box.addView(slider("Смус", c.aimSmooth, 5, 100) { c.aimSmooth = it; save(c) })
        box.addView(sw("В голову", !c.aimBody) { c.aimBody = !it; save(c) })

        box.addView(spacer())

        box.addView(sw("Triggerbot", c.trigger) { c.trigger = it; save(c) })

        val close = TextView(this).apply {
            text = "ЗАКРЫТЬ"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(0xFF04140B.toInt())
            setBackgroundColor(0xFF4DFF9E.toInt())
            setPadding(0, dp(11), 0, dp(11))
            setOnClickListener { closeMenu() }
        }
        box.addView(close)

        return box
    }

    private fun spacer() = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(10))
    }

    private fun sw(label: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(0xFFDCE5EE.toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _: CompoundButton, b: Boolean -> onChange(b) }
        })
        return row
    }

    private fun slider(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = TextView(this).apply {
            text = "$label: $value"
            textSize = 12f
            setTextColor(0xFF8C9AAA.toInt())
        }
        col.addView(head)
        col.addView(SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    head.text = "$label: $v"
                    onChange(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        return col
    }

    private fun save(c: Config) = c.save(prefs)

    // ---------- захват ----------

    private fun refreshMetrics() {
        val m = resources.displayMetrics
        sw = m.widthPixels
        sh = m.heightPixels
    }

    override fun onConfigurationChanged(nc: Configuration) {
        super.onConfigurationChanged(nc)
        refreshMetrics()
        if (projection != null) {
            main.postDelayed({ recreateDisplay() }, 400)
        }
    }

    private fun startProjection(rc: Int, data: Intent) {
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = try { mgr.getMediaProjection(rc, data) } catch (t: Throwable) { null } ?: return
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, main)
        createDisplay()
    }

    private fun createDisplay() {
        val mp = projection ?: return
        refreshMetrics()
        reader?.close()
        display?.release()

        val w = if (sw > 0) sw else 1080
        val h = if (sh > 0) sh else 1920
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = r

        val th = HandlerThread("s2v-img").also { it.start() }
        imgThread = th

        r.setOnImageAvailableListener({ rd -> onFrame(rd) }, Handler(th.looper))

        display = mp.createVirtualDisplay(
            "s2v", w, h, resources.displayMetrics.densityDpi,
            android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, main
        )
    }

    private fun recreateDisplay() {
        runCatching { createDisplay() }
    }

    private fun onFrame(rd: ImageReader) {
        val img: Image = try { rd.acquireLatestImage() } catch (t: Throwable) { return } ?: return
        try {
            val c = Config.load(prefs)
            val now = System.currentTimeMillis()
            if (now - lastFrame < 1000 / c.fps.coerceIn(8, 30)) return
            lastFrame = now

            val bmp = toBitmap(img) ?: return
            val res = Vision.detect(bmp, sw, sh)
            bmp.recycle()

            main.post { onDetect(res) }
        } catch (t: Throwable) {
            // кадр битый — пропускаем
        } finally {
            img.close()
        }
    }

    private fun toBitmap(img: Image): Bitmap? {
        val p = img.planes.firstOrNull() ?: return null
        val buf = p.buffer
        val w = img.width
        val h = img.height
        val ps = p.pixelStride
        val rowPx = p.rowStride / ps

        val padded = Bitmap.createBitmap(rowPx, h, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(buf)
        if (rowPx == w) return padded

        val out = Bitmap.createBitmap(padded, 0, 0, w, h)
        padded.recycle()
        return out
    }

    // ---------- логика ----------

    private fun onDetect(found: List<Vision.Box>) {
        val c = Config.load(prefs)
        val now = System.currentTimeMillis()

        val merged = ArrayList<Pair<Vision.Box, Long>>()
        for (b in found) merged.add(b to now)
        if (merged.isEmpty()) {
            for (p in boxes) if (now - p.second < 150) merged.add(p)
        }
        boxes = merged

        esp?.setData(
            if (c.esp) merged.map { it.first } else emptyList(),
            c, sw, sh
        )

        if (c.aim) aimTick(c, merged.map { it.first }) else TouchAccessibility.instance?.release()
    }

    private fun aimTick(c: Config, list: List<Vision.Box>) {
        val ts = TouchAccessibility.instance ?: return
        val cx = sw / 2f
        val cy = sh / 2f

        var best: Vision.Box? = null
        var bestD = Float.MAX_VALUE
        for (b in list) {
            if (b.h < sh * 0.05f) continue
            val d = hypot(b.cx - cx, b.cy - cy)
            if (d > c.aimFov) continue
            if (d < bestD) { bestD = d; best = b }
        }

        if (best == null) { ts.release(); return }

        val ty = best.t + best.h * (if (c.aimBody) 0.34f else 0.12f)
        val dx = best.cx - cx
        val dy = ty - cy
        val dist = sqrt(dx * dx + dy * dy)
        if (dist < c.aimDeadzone) return

        val k = c.aimSmooth / 100f
        var sx = dx * k
        var sy = dy * k
        val len = sqrt(sx * sx + sy * sy)
        if (len > 70f) {
            sx = sx / len * 70f
            sy = sy / len * 70f
        }
        ts.moveTo(cx + sx, cy + sy)
    }

    // ---------- жизненный цикл ----------

    override fun onDestroy() {
        super.onDestroy()
        TouchAccessibility.instance?.release()
        runCatching { reader?.setOnImageAvailableListener(null, null) }
        runCatching { reader?.close() }
        runCatching { display?.release() }
        runCatching { projection?.stop() }
        runCatching { imgThread?.quitSafely() }
        worker.shutdown()
        closeMenu()
        logo?.let { runCatching { wm.removeView(it) } }
        esp?.let { runCatching { wm.removeView(it) } }
        logo = null
        esp = null
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

// ===================== конфиг =====================

class Config(
    var esp: Boolean,
    var espDist: Boolean,
    var espFov: Int,
    var aim: Boolean,
    var aimFov: Int,
    var aimSmooth: Int,
    var aimDeadzone: Int,
    var aimBody: Boolean,
    var trigger: Boolean,
    var fps: Int
) {
    fun save(p: android.content.SharedPreferences) {
        p.edit()
            .putBoolean("esp", esp)
            .putBoolean("espDist", espDist)
            .putInt("espFov", espFov)
            .putBoolean("aim", aim)
            .putInt("aimFov", aimFov)
            .putInt("aimSmooth", aimSmooth)
            .putInt("aimDeadzone", aimDeadzone)
            .putBoolean("aimBody", aimBody)
            .putBoolean("trigger", trigger)
            .putInt("fps", fps)
            .apply()
    }

    companion object {
        fun load(p: android.content.SharedPreferences) = Config(
            esp = p.getBoolean("esp", true),
            espDist = p.getBoolean("espDist", true),
            espFov = p.getInt("espFov", 120),
            aim = p.getBoolean("aim", false),
            aimFov = p.getInt("aimFov", 190),
            aimSmooth = p.getInt("aimSmooth", 32),
            aimDeadzone = p.getInt("aimDeadzone", 6),
            aimBody = p.getBoolean("aimBody", true),
            trigger = p.getBoolean("trigger", false),
            fps = p.getInt("fps", 20)
        )
    }
}

// ===================== логотип =====================

class LogoView(c: Context) : View(c) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        color = 0xFF4DFF9E.toInt()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC0B0E13.toInt() }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4DFF9E.toInt() }

    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) / 2f - dp(3f)
        canvas.drawCircle(width / 2f, height / 2f, r, fill)
        canvas.drawCircle(width / 2f, height / 2f, r, ring)
        canvas.drawCircle(width / 2f, height / 2f, dp(4.5f), dot)
        canvas.drawLine(width / 2f, height / 2f - r * 0.55f, width / 2f, height / 2f - r * 0.22f, ring)
        canvas.drawLine(width / 2f, height / 2f + r * 0.22f, width / 2f, height / 2f + r * 0.55f, ring)
        canvas.drawLine(width / 2f - r * 0.55f, height / 2f, width / 2f - r * 0.22f, height / 2f, ring)
        canvas.drawLine(width / 2f + r * 0.22f, height / 2f, width / 2f + r * 0.55f, height / 2f, ring)
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}

// ===================== ESP =====================

class EspView(c: Context) : View(c) {

    private var list: List<Vision.Box> = emptyList()
    private var cfg: Config? = null
    private var scrW = 0
    private var scrH = 0

    private val boxP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.7f)
        color = 0xFF4DFF9E.toInt()
    }
    private val fovP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = 0x66FFFFFF
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(10f)
        color = 0xFFDCE5EE.toInt()
        isFakeBoldText = true
    }
    private val rect = RectF()

    fun setData(b: List<Vision.Box>, c: Config, w: Int, h: Int) {
        list = b; cfg = c; scrW = w; scrH = h
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val c = cfg ?: return
        val cx = scrW / 2f
        val cy = scrH / 2f

        if (c.aim && c.aimFov > 0) canvas.drawCircle(cx, cy, c.aimFov.toFloat(), fovP)
        if (c.espFov > 0) canvas.drawCircle(cx, cy, c.espFov.toFloat(), fovP)

        for (b in list) {
            rect.set(b.l, b.t, b.r, b.b)
            canvas.drawRoundRect(rect, dp(3f), dp(3f), boxP)

            if (c.espDist) {
                val d = (1400f / (b.h.coerceAtLeast(1f))).coerceIn(1f, 120f)
                canvas.drawText("${d.toInt()}m", b.l, b.t - dp(4f), txt)
            }
        }
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}
