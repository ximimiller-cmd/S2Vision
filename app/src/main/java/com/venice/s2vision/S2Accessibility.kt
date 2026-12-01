package com.venice.s2vision

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

class S2Accessibility : AccessibilityService() {

    companion object {
        @Volatile
        private var inst: S2Accessibility? = null
        private val main = Handler(Looper.getMainLooper())

        fun enabled(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return flat.contains("${ctx.packageName}/${S2Accessibility::class.java.name}")
        }

        fun tap(x: Float, y: Float) {
            val s = inst ?: return
            main.post {
                val path = Path().apply { moveTo(x, y) }
                val g = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 40))
                    .build()
                runCatching { s.dispatchGesture(g, null, null) }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        inst = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        inst = null
        return super.onUnbind(intent)
    }
}
