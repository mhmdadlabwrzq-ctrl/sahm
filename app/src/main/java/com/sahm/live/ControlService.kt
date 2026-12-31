package com.sahm.live

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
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

    fun flyTo(x: Int, y: Int) = main.post {
        val wm = getSystemService(WindowManager::class.java)
        val v = logo ?: ImageView(this).apply {
            setImageResource(R.drawable.arrow)
            wm.addView(this, pos); logo = this
        }
        val fromX = pos.x; val fromY = pos.y
        anim?.cancel()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 350
            addUpdateListener {
                val p = it.animatedValue as Float
                pos.x = (fromX + (x - 8 - fromX) * p).toInt()
                pos.y = (fromY + (y - 8 - fromY) * p).toInt()
                if (logo === v) wm.updateViewLayout(v, pos)
            }
            start()
        }
        v.pivotX = 8f; v.pivotY = 8f // رأس السهم ثابت
        v.animate().scaleX(1.4f).scaleY(1.4f).setDuration(175)
            .withEndAction { v.pivotX = 8f; v.pivotY = 8f // رأس السهم ثابت
        v.animate().scaleX(1f).scaleY(1f).setDuration(175) }
    }

    fun hideLogo() = main.post {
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
            if (n == null || nodes.size >= 150) return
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
        Thread.sleep(600)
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
        Thread.sleep(450)
        while (!n.isClickable) n = n.parent ?: return "not clickable"
        return if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "ok" else "failed"
    }

    fun type(i: Int, text: String): String {
        val n = nodes.getOrNull(i) ?: return "bad number"
        val r = Rect().also { n.getBoundsInScreen(it) }
        flyTo(r.centerX(), r.centerY())
        Thread.sleep(450)
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "failed"
        if (android.os.Build.VERSION.SDK_INT >= 30) n.performAction(AccessibilityAction.ACTION_IME_ENTER.id)
        return "ok"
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
