package com.sahm.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout

// خطوات الإعداد: المفتاح، الصلاحيات، الصوت، طريقة الاستخدام
class Wizard(private val act: Activity, private val screen: FrameLayout) {
    private val prefs = act.getSharedPreferences("sahm", Activity.MODE_PRIVATE)
    private var web: WebView? = null
    private var preview: GeminiLiveClient? = null
    private var track: AudioTrack? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun show() {
        if (web != null) return
        act.stopService(Intent(act, VoiceService::class.java))
        web = WebView(act).apply {
            setBackgroundColor(0xFF090A0F.toInt())
            settings.javaScriptEnabled = true
            addJavascriptInterface(Bridge(), "A")
            loadUrl("file:///android_asset/setup.html")
            screen.addView(this)
        }
    }

    fun close() {
        preview?.close(); preview = null
        track?.release(); track = null
        web?.let { screen.removeView(it); it.destroy() }
        web = null
    }

    private fun tell(text: String) = act.runOnUiThread { web?.evaluateJavascript("msg('$text')", null) }

    private fun play(voice: String) {
        preview?.close()
        track?.release()
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(96000)
            .build()
        t.play()
        track = t
        lateinit var c: GeminiLiveClient
        c = GeminiLiveClient(prefs.getString("key", "")!!, "", voice, "",
            onReady = { c.sendText("قل هذه الجملة فقط: أهلين، أنا سهم، جاهز أساعدك"); tell("اسمع") },
            onAudio = { if (track === t) t.write(it, 0, it.size) },
            onTurnDone = { c.close() },
            onText = { _, _ -> },
            onToolCall = { id, name, _ -> c.sendToolResult(id, name, "ok") },
            onInterrupted = {},
            onClosed = { tell("ما زبط، تأكد من المفتاح والنت") })
        preview = c
        c.connect()
    }

    inner class Bridge {
        @JavascriptInterface fun voice(): String = prefs.getString("voice", "Achird")!!
        @JavascriptInterface fun hasKey() = !prefs.getString("key", "").isNullOrEmpty()
        @JavascriptInterface fun saveKey(k: String) { prefs.edit().putString("key", k).apply() }
        @JavascriptInterface fun hasMic() =
            act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        @JavascriptInterface fun hasAccess() = ControlService.instance != null
        @JavascriptInterface fun mic() = act.runOnUiThread {
            act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"), 1)
        }
        @JavascriptInterface fun access() = act.runOnUiThread {
            act.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        @JavascriptInterface fun preview(v: String) = act.runOnUiThread { play(v) }
        @JavascriptInterface fun finish(v: String) = act.runOnUiThread {
            prefs.edit().putString("voice", v).putBoolean("setup", true).apply()
            close()
            if (hasMic()) act.startForegroundService(Intent(act, VoiceService::class.java))
        }
    }
}
