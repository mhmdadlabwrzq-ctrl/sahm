package com.sahm.live

object Bus {
    var listener: (() -> Unit)? = null
    var status = "متوقف"
    val log = StringBuffer()
    private var last = ""

    fun status(s: String) { status = s; listener?.invoke() }

    // النص المكتوب لكلامك وكلام سهم
    fun say(who: String, text: String) {
        if (who != last) { log.append("\n\n$who: "); last = who }
        log.append(text)
        if (log.length > 6000) log.delete(0, 2000)
        listener?.invoke()
    }
}
