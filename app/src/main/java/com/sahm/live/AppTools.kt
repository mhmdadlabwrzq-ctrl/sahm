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
        val result = when (name) {
            "open_app" -> {
                val q = a.getString("app_name").trim()
                val list = apps(c)
                val hit = list.firstOrNull { it.first.equals(q, true) }
                    ?: list.firstOrNull { q.isNotEmpty() && it.first.contains(q, true) }
                    ?: return "app not found"
                val launch = c.packageManager.getLaunchIntentForPackage(hit.second) ?: return "cannot open"
                if (!s.tapIcon(hit.first)) {
                    s.flyTo(500, 900); Thread.sleep(200)
                    s.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                "ok"
            }
            "read_screen" -> return s.read()
            "tap" -> s.tap(a.getString("number").toInt())
            "type_text" -> s.type(a.getString("number").toInt(), a.getString("text"))
            "scroll" -> s.scroll(a.getString("direction") == "down")
            "swipe" -> return s.swipe(a.getString("direction"))
            "youtube_search" -> {
                val url = "https://www.youtube.com/results?search_query=" + android.net.Uri.encode(a.getString("query"))
                s.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .setPackage("com.google.android.youtube").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Thread.sleep(1200)
                "ok"
            }
            "draw" -> return s.draw(a.getString("strokes"))
            "go_home" -> { s.performGlobalAction(2); "ok" }
            "go_back" -> { s.performGlobalAction(1); "ok" }
            else -> "unknown tool"
        }
        Thread.sleep(450) // انتظار تحميل الشاشة
        return result
    }
}
