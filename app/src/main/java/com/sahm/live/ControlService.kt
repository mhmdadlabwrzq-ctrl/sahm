package com.sahm.live

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityWindowInfo
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xE6000000.toInt()); setStroke(3, 0x66FFFFFF) }
            setOnClickListener { stopService(Intent(this@ControlService, VoiceService::class.java)) }
            getSystemService(WindowManager::class.java).addView(this, p)
        }
    }

    fun park() { flyTo(parkX(), 110) }

    private var bubble: TextView? = null
    private val dim = Runnable { logo?.alpha = .45f }
    private val hideBubble = Runnable {
        bubble?.let { getSystemService(WindowManager::class.java).removeView(it) }
        bubble = null
    }

    // يعرض كلام المستخدم فوق أي تطبيق
    fun caption(text: String) = main.post {
        val view = bubble ?: TextView(this).apply {
            textSize = 12f; gravity = Gravity.CENTER; maxLines = 2
            maxWidth = resources.displayMetrics.widthPixels / 2
            setTextColor(Color.WHITE); setPadding(22, 10, 22, 10)
            background = GradientDrawable().apply { cornerRadius = 30f; setColor(0xB0000000.toInt()) }
            val p = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.RIGHT; x = 140; y = 285 }
            getSystemService(WindowManager::class.java).addView(this, p)
            bubble = this
        }
        val fresh = view.text.isEmpty()
        view.text = text
        if (fresh) {
            // تخرج من جهة الزر
            view.alpha = 0f; view.scaleX = .2f; view.scaleY = .2f
            view.post {
                view.pivotX = view.width.toFloat(); view.pivotY = view.height / 2f
                view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180)
            }
        }
        main.removeCallbacks(hideBubble)
        main.postDelayed(hideBubble, 3500)
    }

    fun flyTo(x: Int, y: Int) = main.post {
        logo?.alpha = 1f
        main.removeCallbacks(dim)
        main.postDelayed(dim, 500)
        main.removeCallbacks(parker)
        if (x != parkX() || y != 110) main.postDelayed(parker, 2500)
        val wm = getSystemService(WindowManager::class.java)
        val v = logo ?: ShineArrow(this).apply {
            wm.addView(this, pos); logo = this
        }
        val fromX = pos.x; val fromY = pos.y
        anim?.cancel()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 120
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
        main.removeCallbacks(dim)
        main.removeCallbacks(hideBubble)
        hideBubble.run()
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

    @Volatile var cancel = false

    private fun label(n: AccessibilityNodeInfo, depth: Int = 0): String {
        val own = (n.text ?: n.contentDescription)?.toString() ?: ""
        if (own.isNotBlank() || depth > 3 || !(n.isClickable || depth > 0)) return own
        return (0 until n.childCount).mapNotNull { n.getChild(it) }
            .map { label(it, depth + 1) }.filter { it.isNotBlank() }.joinToString(" | ")
    }

    @Synchronized
    fun read(): String {
        nodes.clear()
        val out = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || nodes.size >= 350) return
            val text = if (n.isPassword) "" else label(n)
            if (n.isVisibleToUser && !n.isPassword && (text.isNotBlank() || n.isClickable || n.isEditable)) {
                out.append(nodes.size).append(": ").append(text.take(120))
                if (n.isEditable) out.append(" [input]") else if (n.isClickable) out.append(" [button]")
                if (text.isBlank()) n.viewIdResourceName?.let { out.append(" id=").append(it.substringAfterLast('/')) }
                if (n.isCheckable) out.append(if (n.isChecked) " [on]" else " [off]")
                if (n.isSelected) out.append(" [selected]")
                val r = Rect().also { n.getBoundsInScreen(it) }
                val m = resources.displayMetrics
                out.append(" @").append(r.centerX() * 1000 / m.widthPixels).append(',')
                    .append(r.centerY() * 1000 / m.heightPixels)
                out.append('\n')
                nodes.add(n)
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        // نقرأ نافذة التطبيق والنوافذ المنبثقة فوقه
        val roots = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION || it.isActive }
            .mapNotNull { it.root }
        if (roots.isEmpty()) walk(rootInActiveWindow) else roots.forEach { walk(it) }
        return if (out.isEmpty()) "الشاشة فارغة أو لم تحمل بعد" else out.toString()
    }

    // ينتظر حتى تستقر الشاشة قبل القراءة
    fun settle(): String {
        var last = read()
        repeat(6) {
            Thread.sleep(250)
            val now = read()
            if (now == last) return now
            last = now
        }
        return last
    }

    // يمرر القائمة حتى يظهر النص المطلوب
    fun find(text: String): String {
        cancel = false
        repeat(10) {
            if (cancel) return "cancelled by user"
            val screen = read()
            if (screen.contains(text, true)) return "found\n$screen"
            if (scroll(true) != "ok") return "not found\n$screen"
            Thread.sleep(350)
        }
        return "not found\n" + read()
    }

    private fun gesture(path: Path, time: Long): Boolean {
        val done = CountDownLatch(1)
        var ok = false
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, time)).build()
        val sent = dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; done.countDown() }
            override fun onCancelled(d: GestureDescription?) { done.countDown() }
        }, null)
        if (sent) done.await(time + 1500, TimeUnit.MILLISECONDS)
        return ok
    }

    private fun px(x: Float) = x.coerceIn(0f, 1000f) / 1000 * resources.displayMetrics.widthPixels
    private fun py(y: Float) = y.coerceIn(0f, 1000f) / 1000 * resources.displayMetrics.heightPixels

    fun tapAt(x: Float, y: Float): String {
        flyTo(px(x).toInt(), py(y).toInt())
        Thread.sleep(90)
        return if (gesture(Path().apply { moveTo(px(x), py(y)); lineTo(px(x) + 1, py(y)) }, 40)) "ok" else "failed"
    }

    // صورة للشاشة حتى يرى النموذج الأيقونات والرسم
    fun screenshot(): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val done = CountDownLatch(1)
        var out: ByteArray? = null
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                val hard = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                val soft = hard?.copy(Bitmap.Config.ARGB_8888, false)
                if (soft != null) {
                    val small = Bitmap.createScaledBitmap(soft, 720, soft.height * 720 / soft.width, true)
                    val bytes = ByteArrayOutputStream()
                    small.compress(Bitmap.CompressFormat.JPEG, 70, bytes)
                    out = bytes.toByteArray()
                }
                r.hardwareBuffer.close()
                done.countDown()
            }
            override fun onFailure(code: Int) { done.countDown() }
        })
        done.await(3, TimeUnit.SECONDS)
        return out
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
        Thread.sleep(90)
        while (!n.isClickable) n = n.parent ?: return "not clickable"
        return if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "ok" else "failed"
    }

    fun type(i: Int, text: String): String {
        val n = nodes.getOrNull(i) ?: return "bad number"
        val r = Rect().also { n.getBoundsInScreen(it) }
        flyTo(r.centerX(), r.centerY())
        Thread.sleep(90)
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "failed"
        if (android.os.Build.VERSION.SDK_INT >= 30) n.performAction(AccessibilityAction.ACTION_IME_ENTER.id)
        return "ok"
    }

    // سحبة كاملة مرة واحدة، والسهم يتحرك قبلها وبعدها فقط
    fun swipe(direction: String): String {
        val p = when (direction) {
            "down" -> floatArrayOf(500f, 780f, 500f, 200f)
            "up" -> floatArrayOf(500f, 220f, 500f, 800f)
            "left" -> floatArrayOf(880f, 500f, 120f, 500f)
            "right" -> floatArrayOf(120f, 500f, 880f, 500f)
            else -> return "bad direction"
        }
        flyTo(px(p[0]).toInt(), py(p[1]).toInt())
        Thread.sleep(150)
        val ok = gesture(Path().apply { moveTo(px(p[0]), py(p[1])); lineTo(px(p[2]), py(p[3])) }, 220)
        flyTo(px(p[2]).toInt(), py(p[3]).toInt())
        return if (ok) "swiped once" else "failed"
    }

    // رسم: أوامر مفصولة بـ ; والإحداثيات 0-1000 من عرض وطول الشاشة
    fun draw(commands: String): String {
        cancel = false
        var count = 0
        for (cmd in commands.split(';', '\n').take(200)) {
            if (cancel) return "cancelled by user after $count strokes"
            val kind = cmd.trim().substringBefore(' ').lowercase()
            val v = Regex("-?\\d+(\\.\\d+)?").findAll(cmd).map { it.value.toFloat() }.toList()
            val p = v.chunked(2).filter { it.size == 2 }.map { PointF(px(it[0]), py(it[1])) }
            val path = Path()
            val unit = resources.displayMetrics.widthPixels / 1000f
            when {
                kind == "circle" && v.size >= 3 ->
                    path.addCircle(px(v[0]), py(v[1]), v[2] * unit, Path.Direction.CW)
                kind == "ellipse" && v.size >= 4 -> path.addOval(RectF(px(v[0]) - v[2] * unit, py(v[1]) - v[3] * unit,
                    px(v[0]) + v[2] * unit, py(v[1]) + v[3] * unit), Path.Direction.CW)
                kind == "rect" && p.size >= 2 -> {
                    path.moveTo(p[0].x, p[0].y); path.lineTo(p[1].x, p[0].y)
                    path.lineTo(p[1].x, p[1].y); path.lineTo(p[0].x, p[1].y); path.close()
                }
                kind == "curve" && p.size >= 3 -> {
                    path.moveTo(p[0].x, p[0].y)
                    for (i in 0 until p.size - 1) {
                        val a = p[maxOf(i - 1, 0)]; val b = p[i]; val c = p[i + 1]; val d = p[minOf(i + 2, p.size - 1)]
                        path.cubicTo(b.x + (c.x - a.x) / 6, b.y + (c.y - a.y) / 6,
                            c.x - (d.x - b.x) / 6, c.y - (d.y - b.y) / 6, c.x, c.y)
                    }
                }
                p.size >= 2 -> { path.moveTo(p[0].x, p[0].y); p.drop(1).forEach { path.lineTo(it.x, it.y) } }
                else -> continue
            }
            val measure = PathMeasure(path, false)
            val start = FloatArray(2)
            measure.getPosTan(0f, start, null)
            flyTo(start[0].toInt(), start[1].toInt())
            if (!gesture(path, (measure.length / 3).toLong().coerceIn(80L, 900L))) return "failed after $count"
            count++
        }
        return "ok, drew $count strokes"
    }

    fun scroll(down: Boolean): String {
        val app = rootInActiveWindow?.packageName?.toString() ?: ""
        if (app.contains("instagram") || app.contains("musically") || app.contains("ugc.trill"))
            return if (swipe(if (down) "down" else "up") == "swiped once") "ok" else "failed"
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
