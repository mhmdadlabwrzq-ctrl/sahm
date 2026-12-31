package com.sahm.live

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("sahm", MODE_PRIVATE)
        val key = EditText(this).apply {
            hint = "مفتاح Gemini"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("key", ""))
        }
        val status = TextView(this)
        val log = TextView(this).apply { textSize = 18f }
        fun button(label: String, action: () -> Unit) =
            Button(this).apply { text = label; setOnClickListener { action() } }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 80, 40, 40)
            addView(guide())
            addView(key)
            addView(button("ابدأ") {
                prefs.edit().putString("key", key.text.toString().trim()).apply()
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO,
                        "android.permission.POST_NOTIFICATIONS"), 1)
                else startForegroundService(Intent(this@MainActivity, VoiceService::class.java))
            })
            addView(button("إيقاف") { stopService(Intent(this@MainActivity, VoiceService::class.java)) })
            addView(button("تفعيل التحكم بالتطبيقات") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
            addView(status)
            addView(ScrollView(this@MainActivity).apply { addView(log) })
        }
        setContentView(root)
        Bus.listener = { runOnUiThread { status.text = Bus.status; log.text = Bus.log.toString() } }
        Bus.listener?.invoke()
    }

    // شرح متحرك: السهم يتحرك والخطوات تتبدل
    private fun guide(): LinearLayout {
        val steps = listOf("١. حط مفتاح Gemini", "٢. فعّل التحكم بالتطبيقات",
            "٣. اكبس ابدأ", "٤. قل: افتح يوتيوب", "للمحادثة قل: احكي معي")
        val arrow = ImageView(this).apply { setImageResource(R.drawable.arrow) }
        val text = TextView(this).apply { textSize = 18f }
        var i = 0
        fun next() {
            if (isFinishing || isDestroyed) return
            text.text = steps[i++ % steps.size]
            arrow.translationX = -120f
            arrow.animate().translationX(0f).setDuration(700).start()
            text.postDelayed({ next() }, 2500)
        }
        text.post { next() }
        return LinearLayout(this).apply {
            setBackgroundColor(0xFFFFFFFF.toInt())
            setPadding(150, 20, 20, 20)
            text.setTextColor(0xFF222222.toInt())
            addView(arrow); addView(text)
        }
    }

    override fun onDestroy() { Bus.listener = null; super.onDestroy() }
}
