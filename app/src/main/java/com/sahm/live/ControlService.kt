package com.sahm.live

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction

class ControlService : AccessibilityService() {
    companion object { @Volatile var instance: ControlService? = null }
    private val nodes = mutableListOf<AccessibilityNodeInfo>()

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(i: Intent?): Boolean { instance = null; return false }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun read(): String {
        nodes.clear()
        val out = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || nodes.size >= 150) return
            val label = (n.text ?: n.contentDescription)?.toString() ?: ""
            if (n.isVisibleToUser && !n.isPassword && (label.isNotBlank() || n.isClickable || n.isEditable)) {
                out.append(nodes.size).append(": ").append(label.take(100))
                if (n.isEditable) out.append(" [input]") else if (n.isClickable) out.append(" [button]")
                out.append('\n')
                nodes.add(n)
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(rootInActiveWindow)
        return if (out.isEmpty()) "الشاشة فارغة أو لم تحمل بعد" else out.toString()
    }

    fun tap(i: Int): String {
        var n = nodes.getOrNull(i) ?: return "bad number, read_screen again"
        while (!n.isClickable) n = n.parent ?: return "not clickable"
        return if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "ok" else "failed"
    }

    fun type(i: Int, text: String): String {
        val n = nodes.getOrNull(i) ?: return "bad number"
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "failed"
        if (android.os.Build.VERSION.SDK_INT >= 30) n.performAction(AccessibilityAction.ACTION_IME_ENTER.id)
        return "ok"
    }

    fun scroll(down: Boolean): String {
        fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null) return null
            // نفضل الأعمق حتى نمرر القائمة وليس الصفحات
            for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }
            return if (n.isScrollable && n.isVisibleToUser) n else null
        }
        val n = find(rootInActiveWindow) ?: return "nothing to scroll"
        val act = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return if (n.performAction(act)) "ok" else "end"
    }
}
