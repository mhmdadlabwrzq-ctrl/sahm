package com.sahm.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private lateinit var wizard: Wizard

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val screen = FrameLayout(this)
        wizard = Wizard(this, screen)
        val status = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER; setPadding(0, 30, 0, 30) }
        val log = TextView(this).apply { textSize = 18f }
        val command = EditText(this).apply { hint = "اكتب أمرك هون" }

        fun button(label: String, color: Int, action: () -> Unit) = Button(this).apply {
            text = label; textSize = 18f; setTextColor(-1)
            background = GradientDrawable().apply { cornerRadius = 45f; setColor(color) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 10, 0, 10) }
            setOnClickListener { action() }
        }
        fun start(cmd: String? = null) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                wizard.show()
            else startForegroundService(Intent(this, VoiceService::class.java).apply { cmd?.let { putExtra("cmd", it) } })
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF090A0F.toInt())
            setPadding(40, 90, 40, 40)
            addView(ShineArrow(this@MainActivity), LinearLayout.LayoutParams(220, 220).apply { gravity = Gravity.CENTER })
            addView(status)
            addView(button("ابدأ", 0xFF3F6FD8.toInt()) { start() })
            addView(button("إيقاف", 0xFF8A2F3A.toInt()) { stopService(Intent(this@MainActivity, VoiceService::class.java)) })
            addView(button("الإعدادات", 0xFF252A36.toInt()) { wizard.show() })
            addView(command)
            addView(button("نفّذ", 0xFF252A36.toInt()) {
                val t = command.text.toString().trim()
                if (t.isNotEmpty()) { start(t); command.setText("") }
            })
            addView(log)
        }
        screen.addView(ScrollView(this).apply { isFillViewport = true; setBackgroundColor(0xFF090A0F.toInt()); addView(root) })
        setContentView(screen)
        Bus.listener = { runOnUiThread { status.text = Bus.status; log.text = Bus.log.toString() } }
        Bus.listener?.invoke()
        if (b == null) intro(screen) else setupIfNeeded()
    }

    private fun setupIfNeeded() {
        if (!getSharedPreferences("sahm", MODE_PRIVATE).getBoolean("setup", false)) wizard.show()
    }

    // غلاف متحرك يبقى حتى يكبس المستخدم "ادخل"
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun intro(screen: FrameLayout) {
        val web = android.webkit.WebView(this)
        var done = false
        fun close() {
            if (done || isDestroyed) return
            done = true
            setupIfNeeded()
            web.bringToFront()
            web.animate().alpha(0f).setDuration(500).withEndAction { screen.removeView(web); web.destroy() }
        }
        web.setBackgroundColor(0xFF121316.toInt())
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(object {
            @android.webkit.JavascriptInterface
            fun enter() { runOnUiThread { close() } }
        }, "I")
        web.setOnLongClickListener { close(); true }
        web.loadUrl("file:///android_asset/intro.html")
        screen.addView(web)
    }

    override fun onDestroy() { Bus.listener = null; wizard.close(); super.onDestroy() }
}
