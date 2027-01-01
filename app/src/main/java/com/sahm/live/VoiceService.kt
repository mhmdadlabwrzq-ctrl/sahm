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
    @Volatile private var pending: String? = null
    @Volatile private var talk = false   // محادثة صوتية
    @Volatile private var once = false   // سؤال واحد بصوت
    @Volatile private var spoke = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        // أمر مكتوب من التطبيق أو من الإشعار
        val cmd = (i?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence("cmd") }
            ?: i?.getStringExtra("cmd"))?.toString()?.trim()
        if (!cmd.isNullOrEmpty()) {
            Bus.say("أنت (كتابة)", cmd)
            if (client?.sendText(cmd) != true) pending = cmd
        }
        if (alive) {
            if (!cmd.isNullOrEmpty()) getSystemService(NotificationManager::class.java).notify(1, notification())
            return START_NOT_STICKY
        }
        alive = true
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("v", "سهم", NotificationManager.IMPORTANCE_LOW))
        val n = notification()
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        audio = AudioEngine(this) { b, len -> client?.sendAudio(b, len) }.also { it.start() }
        connect()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val pi = PendingIntent.getService(this, 2, Intent(this, VoiceService::class.java), flags)
        val write = Notification.Action.Builder(null as android.graphics.drawable.Icon?, "اكتب أمر", pi)
            .addRemoteInput(RemoteInput.Builder("cmd").setLabel("اكتب أمرك").build()).build()
        return Notification.Builder(this, "v").setContentTitle("سهم يستمع")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).addAction(write).build()
    }

    private fun connect() {
        val key = getSharedPreferences("sahm", MODE_PRIVATE).getString("key", "")!!
        Bus.status("جاري الاتصال...")
        client = GeminiLiveClient(key, AppTools.appNames(this),
            getSharedPreferences("sahm", MODE_PRIVATE).getString("voice", "Achird")!!,
            getSharedPreferences("sahm", MODE_PRIVATE).getString("memory", "")!!,
            onReady = { fails = 0; Bus.status("احكي، أنا سامعك"); ControlService.instance?.park(); ControlService.instance?.showStop(); pending?.let { if (client?.sendText(it) == true) pending = null } },
            onAudio = { if (talk || once) { spoke = true; audio?.play(it) } },
            onTurnDone = { if (spoke) { once = false; spoke = false } },
            onText = { who, t ->
                if (who == "أنت" && (t.contains("وقف") || t.contains("وقّف"))) ControlService.instance?.cancel = true
                Bus.say(who, t) },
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
        if (name == "look_screen") {
            tools.execute {
                val img = ControlService.instance?.screenshot()
                if (img != null) c?.sendImage(img)
                c?.sendToolResult(id, name, if (img != null) "image sent" else "screenshot not available")
            }
            return
        }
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
