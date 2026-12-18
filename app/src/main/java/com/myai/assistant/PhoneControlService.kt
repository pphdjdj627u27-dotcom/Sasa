package com.myai.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PhoneControlService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: PhoneControlService? = null
    }

    private val nodes = ArrayList<AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    // ---------- reading the screen ----------

    @Synchronized
    fun dumpScreen(): String {
        val root = rootInActiveWindow
            ?: return "مفيش نافذة نشطة (الشاشة مقفولة أو التطبيق مش بيكشف محتواه). جرّب tap بالإحداثيات."
        nodes.clear()
        val sb = StringBuilder()
        val dm = resources.displayMetrics
        sb.append("screen: ").append(dm.widthPixels).append("x").append(dm.heightPixels)
            .append("  package: ").append(root.packageName).append("\n")
        walk(root, sb)
        if (nodes.isEmpty()) sb.append("(مفيش عناصر ظاهرة - ممكن لعبة أو محتوى مخصص؛ استخدم tap/swipe)\n")
        return sb.toString()
    }

    private fun walk(n: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (n == null || nodes.size >= 350) return
        if (n.isVisibleToUser) {
            val text = n.text?.toString() ?: ""
            val desc = n.contentDescription?.toString() ?: ""
            val interesting = text.isNotEmpty() || desc.isNotEmpty() || n.isClickable ||
                n.isEditable || n.isCheckable || n.isScrollable
            if (interesting) {
                val r = Rect()
                n.getBoundsInScreen(r)
                val idx = nodes.size
                nodes.add(n)
                sb.append("[").append(idx).append("] ")
                sb.append(n.className?.toString()?.substringAfterLast('.') ?: "View")
                if (text.isNotEmpty()) sb.append(" text=\"").append(text.take(150)).append("\"")
                if (desc.isNotEmpty()) sb.append(" desc=\"").append(desc.take(100)).append("\"")
                if (n.isClickable) sb.append(" clickable")
                if (n.isEditable) sb.append(" editable")
                if (n.isScrollable) sb.append(" scrollable")
                if (n.isCheckable) sb.append(if (n.isChecked) " checked" else " unchecked")
                if (n.isPassword) sb.append(" password")
                sb.append(" @").append(r.centerX()).append(",").append(r.centerY()).append("\n")
            }
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), sb)
    }

    // ---------- actions ----------

    fun clickIndex(i: Int): String {
        val n = nodes.getOrNull(i) ?: return "الـ index ده مش موجود. نادِ get_screen تاني."
        return clickNode(n)
    }

    fun clickText(text: String): String {
        val root = rootInActiveWindow ?: return "مفيش نافذة نشطة"
        val found = root.findAccessibilityNodeInfosByText(text)
        if (found.isNullOrEmpty()) return "ملقيتش عنصر فيه النص ده."
        return clickNode(found[0])
    }

    private fun clickNode(n: AccessibilityNodeInfo): String {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "تم الضغط."
            cur = cur.parent
            depth++
        }
        val r = Rect()
        n.getBoundsInScreen(r)
        return tap(r.centerX(), r.centerY())
    }

    fun tap(x: Int, y: Int): String {
        val p = Path()
        p.moveTo(x.toFloat(), y.toFloat())
        return if (gesture(p, 60)) "تم الضغط على ($x,$y)." else "فشل الضغط بالإحداثيات."
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, dur: Long): String {
        val p = Path()
        p.moveTo(x1.toFloat(), y1.toFloat())
        p.lineTo(x2.toFloat(), y2.toFloat())
        return if (gesture(p, dur.coerceIn(50, 3000))) "تم السحب." else "فشل السحب."
    }

    fun scroll(direction: String): String {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val cx = w / 2
        val cy = h / 2
        return when (direction.lowercase()) {
            "down" -> swipe(cx, (h * 0.72).toInt(), cx, (h * 0.28).toInt(), 450)
            "up" -> swipe(cx, (h * 0.28).toInt(), cx, (h * 0.72).toInt(), 450)
            "left" -> swipe((w * 0.25).toInt(), cy, (w * 0.75).toInt(), cy, 450)
            "right" -> swipe((w * 0.75).toInt(), cy, (w * 0.25).toInt(), cy, 450)
            else -> "اتجاه غير معروف"
        }
    }

    fun typeText(text: String, index: Int): String {
        var target: AccessibilityNodeInfo? = if (index >= 0) nodes.getOrNull(index) else null
        if (target == null) target = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (target == null) target = nodes.firstOrNull { it.isEditable }
        if (target == null) return "ملقيتش خانة كتابة. اضغط على الخانة الأول."
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "تمت الكتابة." else "فشلت الكتابة."
    }

    fun pressKey(key: String): String {
        val action = when (key.lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "lock_screen" -> GLOBAL_ACTION_LOCK_SCREEN
            "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG
            "screenshot" -> GLOBAL_ACTION_TAKE_SCREENSHOT
            else -> return "زر غير معروف"
        }
        return if (performGlobalAction(action)) "تم." else "فشل."
    }

    fun openApp(name: String): String {
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        val q = name.trim().lowercase()
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
            ?: apps.firstOrNull { it.activityInfo.packageName.lowercase().contains(q) }
        if (match == null) {
            val names = apps.map { it.loadLabel(pm).toString() }.sorted().take(60).joinToString(", ")
            return "ملقيتش التطبيق ده. المتاح: $names"
        }
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "مقدرتش أفتح التطبيق."
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startActivity(launch)
            "تم فتح ${match.loadLabel(pm)}."
        } catch (e: Exception) {
            "فشل فتح التطبيق: ${e.message}"
        }
    }

    fun openUrl(uri: String): String {
        return try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            "تم فتح الرابط."
        } catch (e: Exception) {
            "فشل: ${e.message}"
        }
    }

    private fun gesture(path: Path, dur: Long): Boolean {
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val started = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                ok = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                latch.countDown()
            }
        }, Handler(Looper.getMainLooper()))
        if (!started) return false
        latch.await(dur + 2000, TimeUnit.MILLISECONDS)
        return ok
    }
}
