package com.myai.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Param(val name: String, val type: String, val desc: String, val required: Boolean = true)

data class ToolDef(val name: String, val description: String, val params: List<Param> = emptyList()) {
    fun schema(upper: Boolean): JSONObject {
        val props = JSONObject()
        val req = JSONArray()
        for (p in params) {
            props.put(
                p.name,
                JSONObject()
                    .put("type", if (upper) p.type.uppercase() else p.type)
                    .put("description", p.desc)
            )
            if (p.required) req.put(p.name)
        }
        val o = JSONObject()
            .put("type", if (upper) "OBJECT" else "object")
            .put("properties", props)
        if (req.length() > 0) o.put("required", req)
        return o
    }
}

object Tools {
    val all: List<ToolDef> = listOf(
        ToolDef(
            "get_screen",
            "Read the current phone screen as a numbered list of UI elements (text, type, flags, center coordinates). Call this before acting and after each action to verify the result."
        ),
        ToolDef(
            "click",
            "Tap a UI element by its [index] from the latest get_screen.",
            listOf(Param("index", "integer", "Element index from get_screen"))
        ),
        ToolDef(
            "click_text",
            "Find an element containing this text on the current screen and tap it.",
            listOf(Param("text", "string", "Visible text or content description"))
        ),
        ToolDef(
            "tap",
            "Tap at screen coordinates (use when an element is not exposed by get_screen).",
            listOf(Param("x", "integer", "X in pixels"), Param("y", "integer", "Y in pixels"))
        ),
        ToolDef(
            "swipe",
            "Swipe from (x1,y1) to (x2,y2).",
            listOf(
                Param("x1", "integer", "start x"),
                Param("y1", "integer", "start y"),
                Param("x2", "integer", "end x"),
                Param("y2", "integer", "end y"),
                Param("duration_ms", "integer", "optional duration, default 400", false)
            )
        ),
        ToolDef(
            "scroll",
            "Scroll the screen content in a direction.",
            listOf(Param("direction", "string", "one of: up, down, left, right"))
        ),
        ToolDef(
            "type_text",
            "Replace the text of an input field. Uses the element index if given, otherwise the focused/first editable field.",
            listOf(
                Param("text", "string", "Text to enter"),
                Param("index", "integer", "Element index from get_screen (optional)", false)
            )
        ),
        ToolDef(
            "press_key",
            "Press a system button.",
            listOf(Param("key", "string", "one of: back, home, recents, notifications, quick_settings, lock_screen, power_dialog, screenshot"))
        ),
        ToolDef(
            "open_app",
            "Open an installed app by its name (as shown on the home screen).",
            listOf(Param("name", "string", "App name, e.g. Roblox Studio, Chrome, WhatsApp"))
        ),
        ToolDef(
            "open_url",
            "Open any URI with the system: https://..., tel:+20..., sms:+20...?body=..., mailto:..., geo:lat,lng, etc.",
            listOf(Param("uri", "string", "The URI to open"))
        ),
        ToolDef(
            "wait",
            "Wait a number of seconds (1-15) for a screen to load.",
            listOf(Param("seconds", "integer", "Seconds to wait"))
        ),
        ToolDef(
            "ask_user",
            "Ask the user to approve an action (yes/no). REQUIRED before sending messages/emails, payments, deleting, installing/uninstalling, changing security settings, posting publicly, or anything irreversible.",
            listOf(Param("question", "string", "Clear question describing exactly what you are about to do"))
        ),
        ToolDef(
            "remember",
            "Save a durable fact or preference about the user to long-term memory (only things the user told you).",
            listOf(Param("fact", "string", "Short fact to remember"))
        )
    )

    fun claudeTools(): JSONArray {
        val arr = JSONArray()
        for (t in all) {
            arr.put(
                JSONObject()
                    .put("name", t.name)
                    .put("description", t.description)
                    .put("input_schema", t.schema(false))
            )
        }
        return arr
    }

    fun geminiTools(): JSONArray {
        val decls = JSONArray()
        for (t in all) {
            val d = JSONObject().put("name", t.name).put("description", t.description)
            if (t.params.isNotEmpty()) d.put("parameters", t.schema(true))
            decls.put(d)
        }
        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    suspend fun runPhoneTool(name: String, a: JSONObject): String {
        val svc = PhoneControlService.instance
            ?: return "خدمة التحكم في الجهاز مش مفعّلة. اطلب من المستخدم يفعّلها من إعدادات إمكانية الوصول (Accessibility)."
        val result = withContext(Dispatchers.Default) {
            when (name) {
                "get_screen" -> svc.dumpScreen()
                "click" -> svc.clickIndex(a.optInt("index", -1))
                "click_text" -> svc.clickText(a.optString("text"))
                "tap" -> svc.tap(a.optInt("x"), a.optInt("y"))
                "swipe" -> svc.swipe(
                    a.optInt("x1"), a.optInt("y1"), a.optInt("x2"), a.optInt("y2"),
                    a.optInt("duration_ms", 400).toLong()
                )
                "scroll" -> svc.scroll(a.optString("direction", "down"))
                "type_text" -> svc.typeText(a.optString("text"), if (a.has("index")) a.optInt("index", -1) else -1)
                "press_key" -> svc.pressKey(a.optString("key"))
                "open_app" -> svc.openApp(a.optString("name"))
                "open_url" -> svc.openUrl(a.optString("uri"))
                else -> "أداة غير معروفة: $name"
            }
        }
        if (name != "get_screen") delay(900)
        return result
    }
}
