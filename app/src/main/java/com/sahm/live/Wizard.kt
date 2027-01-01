package com.sahm.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.provider.Settings
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout

// خطوات الإعداد: المفتاح، الصلاحيات، الصوت، طريقة الاستخدام
class Wizard(private val act: Activity, private val screen: FrameLayout) {
    private val prefs = act.getSharedPreferences("sahm", Activity.MODE_PRIVATE)
    private var web: WebView? = null
    private var request = 0
    private val http = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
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
        request++
        track?.release(); track = null
        web?.let { screen.removeView(it); it.destroy() }
        web = null
    }

    private fun tell(text: String) = act.runOnUiThread { web?.evaluateJavascript("msg('$text')", null) }

    // تجربة الصوت عبر نموذج تحويل النص لكلام، مع عرض سبب الفشل
    private fun play(voice: String) {
        val mine = ++request
        track?.release(); track = null
        val key = prefs.getString("key", "")!!
        Thread {
            var error = ""
            val pcm = try {
                var audio: ByteArray? = null
                for (model in listOf("gemini-3.8-flash-tts", "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")) {
                    val result = tts(key, model, voice)
                    audio = result.first
                    error = result.second
                    if (audio != null) break
                }
                audio
            } catch (e: Exception) { error = e.javaClass.simpleName; null }
            act.runOnUiThread {
                if (mine != request || web == null) return@runOnUiThread
                if (pcm == null) tell("ما زبط الصوت: $error") else {
                    val t = AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(24000)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(pcm.size)
                        .build()
                    t.write(pcm, 0, pcm.size)
                    t.play()
                    track = t
                    tell("اسمع.. وإذا ما سمعت ارفع صوت الوسائط")
                }
            }
        }.start()
    }

    private fun tts(key: String, model: String, voice: String): Pair<ByteArray?, String> {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "أهلين، أنا سهم، جاهز أساعدك")))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)))))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return@use Pair<ByteArray?, String>(null, "خطأ ${r.code}")
            val data = JSONObject(r.body!!.string()).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                ?.optJSONObject("inlineData")?.optString("data")
            if (data.isNullOrEmpty()) Pair<ByteArray?, String>(null, "ما رجع صوت")
            else Pair<ByteArray?, String>(Base64.decode(data, Base64.DEFAULT), "")
        }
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
