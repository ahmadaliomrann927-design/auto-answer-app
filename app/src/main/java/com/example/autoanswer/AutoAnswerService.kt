package com.example.autoanswer

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView

class AutoAnswerService : AccessibilityService() {

    private var overlay: TextView? = null
    private var lastText = ""
    private var lastRun = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val target = getSharedPreferences("settings", MODE_PRIVATE)
            .getString("target_package", null) ?: return

        if (event?.packageName?.toString() != target) {
            hideOverlay()
            return
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastRun < 300) return
        lastRun = now

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        collect(root, texts)

        val joined = texts.joinToString("\n")
        if (joined == lastText) return
        lastText = joined

        showOverlay("عدد العناصر: ${texts.size}\n" + joined.take(300))
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>) {
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collect(it, out) }
        }
    }

    private fun showOverlay(message: String) {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (overlay == null) {
            val view = TextView(this).apply {
                setBackgroundColor(Color.parseColor("#CC000000"))
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(24, 24, 24, 24)
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM }
            wm.addView(view, params)
            overlay = view
        }
        overlay?.text = message
    }

    private fun hideOverlay() {
        overlay?.let {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            overlay = null
        }
        lastText = ""
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        hideOverlay()
        super.onDestroy()
    }
}
