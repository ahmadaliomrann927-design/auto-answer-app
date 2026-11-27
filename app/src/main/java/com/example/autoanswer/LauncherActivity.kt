package com.example.autoanswer

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class AutoAnswerService : AccessibilityService() {

    // أسماء التطبيقات المسموح تشغيل الخدمة عليها (أضف تطبيقاتك هنا)
    private val allowedApps = setOf("AL BANA")
    private val model = "claude-haiku-5-5"

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val cache = HashMap<String, Int>()

    private var overlay: TextView? = null
    private var lastText = ""
    private var lastRun = 0L
    @Volatile private var busy = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val target = prefs.getString("target_package", null) ?: return
        val label = prefs.getString("target_label", "") ?: ""
        if (label !in allowedApps) return

        if (event?.packageName?.toString() != target) {
            hideOverlay()
            return
        }
        if (busy) return

        val now = SystemClock.uptimeMillis()
        if (now - lastRun < 400) return
        lastRun = now

        val root = rootInActiveWindow ?: return
        val nodes = ArrayList<AccessibilityNodeInfo>()
        val texts = ArrayList<String>()
        collect(root, nodes, texts)
        if (texts.size < 3) return

        val joined = texts.joinToString("\n")
        if (joined == lastText) return
        lastText = joined

        val apiKey = prefs.getString("api_key", "") ?: ""
        if (apiKey.isBlank()) {
            showOverlay("أدخل مفتاح API في شاشة التطبيق")
            return
        }
        val autoClick = prefs.getBoolean("auto_click", true)

        val cached = cache[joined]
        if (cached != null) {
            applyAnswer(cached, nodes, texts, autoClick)
            return
        }

        busy = true
        showOverlay("جارٍ التفكير...")
        worker.execute {
            val idx = try {
                askModel(apiKey, texts)
            } catch (e: Exception) {
                -2
            }
            main.post {
                busy = false
                if (idx == -2) {
                    lastText = ""
                    showOverlay("خطأ في الاتصال أو المفتاح")
                } else {
                    if (idx > 0) cache[joined] = idx
                    applyAnswer(idx, nodes, texts, autoClick)
                }
            }
        }
    }

    private fun collect(
        node: AccessibilityNodeInfo,
        nodes: MutableList<AccessibilityNodeInfo>,
        texts: MutableList<String>
    ) {
        val t = (node.text ?: node.contentDescription)?.toString()?.trim()
        if (!t.isNullOrEmpty()) {
            nodes.add(node)
            texts.add(t)
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collect(it, nodes, texts) }
        }
    }

    private fun askModel(apiKey: String, texts: List<String>): Int {
        val screen = texts.mapIndexed { i, t -> "${i + 1}. ${t.take(300)}" }
            .joinToString("\n")
        val prompt = "Below are the text lines currently visible on the screen of a " +
                "multiple-choice quiz app, numbered. Find the question and pick the " +
                "correct option. Reply with ONLY the line number of the correct option. " +
                "If there is no question, or an answer was already selected or revealed, " +
                "reply 0.\n\n" + screen

        val body = JSONObject().apply {
            put("model", model)
            put("max_tokens", 10)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().put("role", "user").put("content", prompt)
                )
            )
        }

        val conn = (URL("https://api.anthropic.com/v1/messages")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-api-key", apiKey.trim())
            setRequestProperty("anthropic-version", "2023-06-01")
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        if (conn.responseCode !in 200..299) throw RuntimeException("HTTP " + conn.responseCode)

        val resp = conn.inputStream.bufferedReader().readText()
        val text = JSONObject(resp).getJSONArray("content")
            .getJSONObject(0).getString("text")
        return Regex("\\d+").find(text)?.value?.toInt() ?: 0
    }

    private fun applyAnswer(
        idx: Int,
        nodes: List<AccessibilityNodeInfo>,
        texts: List<String>,
        autoClick: Boolean
    ) {
        if (idx < 1 || idx > nodes.size) {
            showOverlay("لا يوجد سؤال")
            return
        }
        showOverlay("الإجابة: " + texts[idx - 1].take(200))
        if (autoClick) click(nodes[idx - 1])
    }

    private fun click(node: AccessibilityNodeInfo) {
        var n: AccessibilityNodeInfo? = node
        while (n != null) {
            if (n.isClickable) {
                n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            n = n.parent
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
        worker.shutdown()
        super.onDestroy()
    }
}
