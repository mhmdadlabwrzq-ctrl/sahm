package com.sahm.live

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import org.json.JSONObject
import java.util.concurrent.Executors

class VoiceService : Service() {
    private var client: GeminiLiveClient? = null
    private var audio: AudioEngine? = null
    private val tools = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var fails = 0
    private var alive = false
    @Volatile private var talk = false   // محادثة صوتية
    @Volatile private var once = false   // سؤال واحد بصوت
    @Volatile private var spoke = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (alive) return START_NOT_STICKY
        alive = true
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("v", "سهم", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "v").setContentTitle("سهم يستمع")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        audio = AudioEngine(this) { b, len -> client?.sendAudio(b, len) }.also { it.start() }
        connect()
        return START_NOT_STICKY
    }

    private fun connect() {
        val key = getSharedPreferences("sahm", MODE_PRIVATE).getString("key", "")!!
        Bus.status("جاري الاتصال...")
        client = GeminiLiveClient(key, AppTools.appNames(this),
            getSharedPreferences("sahm", MODE_PRIVATE).getString("voice", "Achird")!!,
            getSharedPreferences("sahm", MODE_PRIVATE).getString("memory", "")!!,
            onReady = { fails = 0; Bus.status("احكي، أنا سامعك"); ControlService.instance?.park(); ControlService.instance?.showStop() },
            onAudio = { if (talk || once) { spoke = true; audio?.play(it) } },
            onTurnDone = { if (spoke) { once = false; spoke = false } },
            onText = { who, t -> Bus.say(who, t) },
            onToolCall = ::runTool,
            onInterrupted = { audio?.flush() },
            onClosed = { reason -> main.post {
                if (!alive) return@post
                // الجلسات لها مدة محددة، فنعيد الاتصال
                if (++fails <= 5) main.postDelayed({ if (alive) connect() }, 1000L * fails)
                else Bus.status("انقطع الاتصال: $reason")
            } }
        ).also { it.connect() }
    }

    private fun runTool(id: String, name: String, args: JSONObject) {
        val c = client
        Bus.say("تنفيذ", "$name $args\n")
        if (name == "remember") {
            val p = getSharedPreferences("sahm", MODE_PRIVATE)
            val m = (p.getString("memory", "") + "\n" + args.optString("fact")).takeLast(1500)
            p.edit().putString("memory", m).apply()
            c?.sendToolResult(id, name, "saved")
            return
        }
        if (name == "forget_all") {
            getSharedPreferences("sahm", MODE_PRIVATE).edit().remove("memory").apply()
            c?.sendToolResult(id, name, "cleared")
            return
        }
        if (name == "set_voice" || name == "speak_once") {
            if (name == "speak_once") once = true
            else { talk = args.optString("mode") == "on"; if (!talk) audio?.flush() }
            c?.sendToolResult(id, name, "ok")
            return
        }
        tools.execute {
            val result = try { AppTools.run(this, name, args) } catch (e: Exception) { "error: ${e.message}" }
            c?.sendToolResult(id, name, result)
        }
    }

    override fun onDestroy() {
        alive = false
        ControlService.instance?.hideLogo()
        main.removeCallbacksAndMessages(null)
        client?.close(); audio?.stop(); tools.shutdownNow()
        Bus.status("متوقف")
    }
}
