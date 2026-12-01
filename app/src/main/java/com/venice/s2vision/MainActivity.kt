package com.venice.s2vision

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private companion object {
        const val RC_OVERLAY = 10
        const val RC_PROJ = 11
        const val RC_NOTIF = 12
    }

    private lateinit var status: TextView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), RC_NOTIF)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(72), dp(28), dp(28))
            setBackgroundColor(0xFF0B0E13.toInt())
        }

        root.addView(TextView(this).apply {
            text = "S2Vision"
            textSize = 30f
            setTextColor(0xFF4DFF9E.toInt())
        })
        root.addView(TextView(this).apply {
            text = "ESP + aim · no root"
            textSize = 13f
            setTextColor(0xFF6C7A8A.toInt())
            setPadding(0, dp(4), 0, dp(28))
        })

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFB8C4D0.toInt())
            setPadding(0, 0, 0, dp(16))
        }
        root.addView(status)

        root.addView(btn("1 · Разрешить оверлей") {
            startActivityForResult(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ),
                RC_OVERLAY
            )
        })
        root.addView(btn("2 · Включить Accessibility") {
            startActivityForResult(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), RC_OVERLAY)
        })
        root.addView(btn("3 · СТАРТ", accent = true) {
            if (!Settings.canDrawOverlays(this)) {
                status.text = "Сначала выдай оверлей."
                return@btn
            }
            if (TouchAccessibility.instance == null) {
                status.text = "Включи Accessibility."
                return@btn
            }
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mgr.createScreenCaptureIntent(), RC_PROJ)
        })
        root.addView(btn("СТОП") {
            stopService(Intent(this, OverlayService::class.java))
            status.text = "Остановлено."
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (!::status.isInitialized) return
        status.text = when {
            !Settings.canDrawOverlays(this) -> "Оверлей: нет"
            TouchAccessibility.instance == null -> "Accessibility: нет"
            else -> "Готово к запуску."
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == RC_PROJ && res == RESULT_OK && data != null) {
            val i = Intent(this, OverlayService::class.java).apply {
                putExtra(OverlayService.EXTRA_RESULT_CODE, res)
                putExtra(OverlayService.EXTRA_DATA, data)
            }
            startForegroundService(i)
            status.text = "Оверлей запущен. Открой игру."
        }
    }

    private fun btn(t: String, accent: Boolean = false, f: () -> Unit): Button =
        Button(this).apply {
            text = t
            isAllCaps = false
            setTextColor(if (accent) 0xFF04140B.toInt() else 0xFFDCE5EE.toInt())
            setBackgroundColor(if (accent) 0xFF4DFF9E.toInt() else 0xFF1A2230.toInt())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            )
            lp.bottomMargin = dp(10)
            layoutParams = lp
            setOnClickListener { f() }
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
