package com.sahm.live

import android.util.Base64
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// نموذج أقوى للتفكير والرسم، يُستدعى فقط عند الحاجة
object Brain {
    private val http = OkHttpClient.Builder().readTimeout(150, TimeUnit.SECONDS)
        .callTimeout(160, TimeUnit.SECONDS).build()

    fun ask(key: String, prompt: String, image: ByteArray?): String {
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        if (image != null) parts.put(JSONObject().put("inlineData", JSONObject()
            .put("mimeType", "image/jpeg").put("data", Base64.encodeToString(image, Base64.NO_WRAP))))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject()
                .put("thinkingConfig", JSONObject().put("thinkingLevel", "high")))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) "error ${r.code}"
            else {
            val out = JSONObject(r.body!!.string()).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            (0 until out.length()).map { out.getJSONObject(it) }
                .filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
            }
        }
    }

    fun drawing(key: String, what: String, screen: ByteArray?): String = ask(key,
        "You are an expert line artist. The image is a phone screen with a drawing app open. " +
        "Draw: $what. Use only the empty canvas area, never toolbars or buttons. " +
        "Make a detailed, well proportioned, recognisable drawing: 40 to 150 strokes, outline first, then details and shading lines. " +
        "First plan the composition and proportions silently. Prefer smooth curves with many points. " +
        "Ignore the floating arrow, red or black stop button and caption bubble. " +
        "Output ONLY commands, one per line. x is 0-1000 of screen width, y is 0-1000 of screen height. " +
        "circle and ellipse radii are all in width units. Commands: 'line x,y x,y ...', 'curve x,y x,y x,y ...', " +
        "'circle x,y r', 'ellipse x,y rx,ry', 'rect x,y x,y'.", screen)

    // يبقي أسطر الرسم فقط
    fun commandsOnly(text: String): String = text.lines().map { it.trim() }
        .filter { l -> listOf("line ", "curve ", "circle ", "ellipse ", "rect ").any { l.startsWith(it) } }
        .joinToString(";")

    fun touchUp(key: String, what: String, screen: ByteArray?): String = ask(key,
        "The image shows a drawing of: $what. Compare it with a good drawing of that subject. " +
        "Output ONLY extra commands for missing details, at most 30, never redraw existing lines, or output DONE. " +
        "Coordinates 0-1000 of screen width and height, radii in width units. Commands, one per line: " +
        "'line x,y x,y ...', 'curve x,y x,y x,y ...', 'circle x,y r', 'ellipse x,y rx,ry', 'rect x,y x,y'.", screen)
}
