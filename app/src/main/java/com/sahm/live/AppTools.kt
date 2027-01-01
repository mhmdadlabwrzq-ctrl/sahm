package com.sahm.live

import android.content.Context
import android.content.Intent
import org.json.JSONObject

object AppTools {
    private fun apps(c: Context): List<Pair<String, String>> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return c.packageManager.queryIntentActivities(i, 0)
            .map { it.loadLabel(c.packageManager).toString() to it.activityInfo.packageName }
    }

    fun appNames(c: Context) = apps(c).joinToString("، ") { it.first }

    fun run(c: Context, name: String, a: JSONObject): String {
        val s = ControlService.instance ?: return "التحكم بالتطبيقات غير مفعل، اطلب من المستخدم تفعيله"
        var wait = 500L
        val result = when (name) {
            "open_app" -> {
                val q = a.getString("app_name").trim()
                val list = apps(c)
                val hit = list.firstOrNull { it.first.equals(q, true) }
                    ?: list.firstOrNull { q.isNotEmpty() && it.first.contains(q, true) }
                    ?: return "app not found"
                val launch = c.packageManager.getLaunchIntentForPackage(hit.second) ?: return "cannot open"
                s.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                s.flyTo(500, 900)
                wait = 800
                "ok"
            }
            "youtube_search" -> {
                val url = "https://www.youtube.com/results?search_query=" + android.net.Uri.encode(a.getString("query"))
                s.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .setPackage("com.google.android.youtube").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                wait = 1200
                "ok"
            }
            "read_screen" -> return s.read()
            "open_url" -> {
                val url = a.getString("url")
                if (!url.startsWith("https://")) return "https only"
                s.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                wait = 2000
                "ok"
            }
            "wait" -> {
                Thread.sleep((a.getString("seconds").toLongOrNull() ?: 10L).coerceIn(1L, 30L) * 1000)
                return s.read()
            }
            "find_in_list" -> return s.find(a.getString("text"))
            "draw" -> return s.draw(a.getString("commands"))
            "swipe" -> {
                val r = s.swipe(a.getString("direction"))
                Thread.sleep(400)
                return r
            }
            "tap" -> s.tap(a.getString("number").toInt())
            "tap_at" -> s.tapAt(a.getString("x").toFloat(), a.getString("y").toFloat())
            "type_text" -> s.type(a.getString("number").toInt(), a.getString("text"))
            "scroll" -> s.scroll(a.getString("direction") == "down")
            "go_home" -> { s.performGlobalAction(2); "ok" }
            "go_back" -> { s.performGlobalAction(1); "ok" }
            else -> return "unknown tool"
        }
        Thread.sleep(wait)
        // نرجع الشاشة الجديدة مباشرة لتوفير خطوة
        return "$result\n" + s.settle()
    }
}
