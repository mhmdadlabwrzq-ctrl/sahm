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
        // أصوات شباب، تتغير بعد إيقاف ثم ابدأ
        val voices = listOf("Achird", "Algieba", "Iapetus", "Charon", "Orus", "Fenrir", "Puck")
        val voice = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("صوت: ودود", "صوت: ناعم", "صوت: واضح", "صوت: رسمي", "صوت: حازم", "صوت: متحمس", "صوت: مرح"))
            setSelection(maxOf(0, voices.indexOf(prefs.getString("voice", "Achird"))))
        }
        val log = TextView(this).apply { textSize = 18f }
        fun button(label: String, action: () -> Unit) =
            Button(this).apply { text = label; setOnClickListener { action() } }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 80, 40, 40)
            addView(key)
            addView(voice)
            addView(button("ابدأ") {
                prefs.edit().putString("key", key.text.toString().trim())
                    .putString("voice", voices[voice.selectedItemPosition]).apply()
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
        val screen = FrameLayout(this).apply { addView(root) }
        setContentView(screen)
        if (b == null) intro(screen)
        Bus.listener = { runOnUiThread { status.text = Bus.status; log.text = Bus.log.toString() } }
        Bus.listener?.invoke()
    }

    // غلاف متحرك يختفي بعد ثوانٍ أو باللمس
    @android.annotation.SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun intro(screen: FrameLayout) {
        val web = android.webkit.WebView(this).apply {
            setBackgroundColor(0xFF121316.toInt())
            settings.javaScriptEnabled = true
            loadUrl("file:///android_asset/intro.html")
        }
        var done = false
        fun close() {
            if (done) return
            done = true
            web.animate().alpha(0f).setDuration(500).withEndAction { screen.removeView(web); web.destroy() }
        }
        web.setOnTouchListener { _, _ -> close(); true }
        screen.addView(web)
        web.postDelayed({ close() }, 8500)
    }

    override fun onDestroy() { Bus.listener = null; super.onDestroy() }
}
