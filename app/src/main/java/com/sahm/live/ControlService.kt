package com.sahm.live

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction

class ControlService : AccessibilityService() {
    companion object { @Volatile var instance: ControlService? = null }
    private val nodes = mutableListOf<AccessibilityNodeInfo>()

    private val main = Handler(Looper.getMainLooper())
    private var logo: ImageView? = null
    private var anim: ValueAnimator? = null

    // الشعار العائم: لا يستقبل اللمس حتى لا يحجب الكبسات
    private val pos = WindowManager.LayoutParams(130, 130,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.LEFT; x = 40; y = 300 }

    // بعد ثانيتين ونصف بدون أوامر يركن السهم فوق على اليمين
    private val parker: Runnable = Runnable { park() }
    private fun parkX() = resources.displayMetrics.widthPixels - 130
    private var stopBtn: TextView? = null

    fun showStop() = main.post {
        if (stopBtn != null) return@post
        val p = WindowManager.LayoutParams(110, 110,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.RIGHT; x = 20; y = 270 }
        stopBtn = TextView(this).apply {
            text = "■"; textSize = 18f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCCD32F2F.toInt()) }
            setOnClickListener { stopService(Intent(this@ControlService, VoiceService::class.java)) }
            getSystemService(WindowManager::class.java).addView(this, p)
        }
    }

    fun park() { flyTo(parkX(), 110) }

    fun flyTo(x: Int, y: Int) = main.post {
        main.removeCallbacks(parker)
        if (x != parkX() || y != 110) main.postDelayed(parker, 2500)
        val wm = getSystemService(WindowManager::class.java)
        val v = logo ?: ShineArrow(this).apply {
            wm.addView(this, pos); logo = this
        }
        val fromX = pos.x; val fromY = pos.y
        anim?.cancel()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            addUpdateListener {
                val p = it.animatedValue as Float
                pos.x = (fromX + (x - 8 - fromX) * p).toInt()
                pos.y = (fromY + (y - 8 - fromY) * p).toInt()
                if (logo === v) wm.updateViewLayout(v, pos)
            }
            start()
        }
        v.pivotX = 8f; v.pivotY = 8f // رأس السهم ثابت
        v.animate().scaleX(1.4f).scaleY(1.4f).setDuration(90)
            .withEndAction { v.pivotX = 8f; v.pivotY = 8f // رأس السهم ثابت
        v.animate().scaleX(1f).scaleY(1f).setDuration(90) }
    }

    fun hideLogo() = main.post {
        main.removeCallbacks(parker)
        stopBtn?.let { getSystemService(WindowManager::class.java).removeView(it) }
        stopBtn = null
        anim?.cancel()
        logo?.let { getSystemService(WindowManager::class.java).removeView(it) }
        logo = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(i: Intent?): Boolean { instance = null; return false }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun read(): String {
        nodes.clear()
        val out = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || nodes.size >= 250) return
            val label = (n.text ?: n.contentDescription)?.toString() ?: ""
            if (n.isVisibleToUser && !n.isPassword && (label.isNotBlank() || n.isClickable || n.isEditable)) {
                out.append(nodes.size).append(": ").append(label.take(100))
                if (n.isEditable) out.append(" [input]") else if (n.isClickable) out.append(" [button]")
                out.append('\n')
                nodes.add(n)
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(rootInActiveWindow)
        return if (out.isEmpty()) "الشاشة فارغة أو لم تحمل بعد" else out.toString()
    }

    // يرجع للشاشة الرئيسية ويكبس أيقونة التطبيق بالسهم إذا كانت ظاهرة
    fun tapIcon(label: String): Boolean {
        performGlobalAction(GLOBAL_ACTION_HOME)
        Thread.sleep(400)
        read()
        val i = nodes.indexOfFirst {
            (it.text ?: it.contentDescription)?.toString().equals(label, true)
        }
        return i >= 0 && tap(i) == "ok"
    }

    fun tap(i: Int): String {
        var n = nodes.getOrNull(i) ?: return "bad number, read_screen again"
        val r = Rect().also { n.getBoundsInScreen(it) }
        flyTo(r.centerX(), r.centerY())
        Thread.sleep(200)
        while (!n.isClickable) n = n.parent ?: return "not clickable"
        return if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "ok" else "failed"
    }

    fun type(i: Int, text: String): String {
        val n = nodes.getOrNull(i) ?: return "bad number"
        val r = Rect().also { n.getBoundsInScreen(it) }
        flyTo(r.centerX(), r.centerY())
        Thread.sleep(200)
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "failed"
        if (android.os.Build.VERSION.SDK_INT >= 30) n.performAction(AccessibilityAction.ACTION_IME_ENTER.id)
        return "ok"
    }

    // سحبة سريعة: للريلز والفيديوهات القصيرة وأي قائمة
    fun swipe(direction: String): String {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val p = when (direction) {
            "down" -> floatArrayOf(w / 2, h * .75f, w / 2, h * .25f)
            "up" -> floatArrayOf(w / 2, h * .25f, w / 2, h * .75f)
            "left" -> floatArrayOf(w * .85f, h / 2, w * .15f, h / 2)
            "right" -> floatArrayOf(w * .15f, h / 2, w * .85f, h / 2)
            else -> return "bad direction"
        }
        flyTo(p[0].toInt(), p[1].toInt())
        Thread.sleep(190)
        val path = Path().apply { moveTo(p[0], p[1]); lineTo(p[2], p[3]) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 130)).build()
        val sent = dispatchGesture(g, null, null)
        flyTo(p[2].toInt(), p[3].toInt())
        return if (sent) "ok" else "failed"
    }

    // رسم: خطوط مفصولة بـ ; ونقاط x,y من 0 إلى 1000 داخل مربع بوسط الشاشة
    fun draw(strokes: String): String {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val side = minOf(w, h) * .8f
        var count = 0
        for (line in strokes.split(';').take(60)) {
            val pts = line.trim().split(Regex("\\s+")).mapNotNull {
                val v = it.split(',').mapNotNull { n -> n.toFloatOrNull()?.coerceIn(0f, 1000f) }
                if (v.size == 2) Pair((w - side) / 2 + v[0] / 1000 * side, (h - side) / 2 + v[1] / 1000 * side) else null
            }
            if (pts.size < 2) continue
            val path = Path().apply {
                moveTo(pts[0].first, pts[0].second)
                pts.drop(1).forEach { lineTo(it.first, it.second) }
            }
            val time = (pts.size * 60L).coerceIn(200L, 1500L)
            flyTo(pts[0].first.toInt(), pts[0].second.toInt())
            Thread.sleep(200)
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, time)).build()
            if (!dispatchGesture(g, null, null)) return "failed"
            pts.forEachIndexed { i, p ->
                main.postDelayed({ flyTo(p.first.toInt(), p.second.toInt()) }, time * i / pts.size)
            }
            Thread.sleep(time + 100)
            count++
        }
        return if (count > 0) "ok, drew $count strokes" else "no valid strokes"
    }

    fun scroll(down: Boolean): String {
        fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null) return null
            // نفضل الأعمق حتى نمرر القائمة وليس الصفحات
            for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }
            return if (n.isScrollable && n.isVisibleToUser) n else null
        }
        val n = find(rootInActiveWindow) ?: return "nothing to scroll"
        val act = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return if (n.performAction(act)) "ok" else "end"
    }
}
