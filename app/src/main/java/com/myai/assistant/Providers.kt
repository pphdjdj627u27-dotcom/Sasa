package com.myai.assistant

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val MAX_STEPS = 40
private const val KEEP_RESULTS = 8

object Http {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun post(url: String, headers: Map<String, String>, json: String): String =
        suspendCancellableCoroutine { cont ->
            val rb = Request.Builder().url(url)
                .post(json.toRequestBody("application/json".toMediaType()))
            for ((k, v) in headers) rb.addHeader(k, v)
            val call = client.newCall(rb.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val body = it.body?.string() ?: ""
                        if (!cont.isActive) return
                        if (it.isSuccessful) {
                            cont.resume(body)
                        } else {
                            cont.resumeWithException(IOException("HTTP ${it.code}: ${body.take(600)}"))
                        }
                    }
                }
            })
        }
}

interface Provider {
    fun reset()
    suspend fun chat(
        userText: String,
        system: String,
        exec: suspend (String, JSONObject) -> String,
        onText: (String) -> Unit
    ): String
}

private fun truncate(arr: JSONArray, len: Int) {
    while (arr.length() > len) arr.remove(arr.length() - 1)
}

// ---------------------------------------------------------------- Claude

class ClaudeProvider : Provider {
    private val history = JSONArray()

    override fun reset() {
        truncate(history, 0)
    }

    private fun prune() {
        var seen = 0
        for (i in history.length() - 1 downTo 0) {
            val m = history.getJSONObject(i)
            val c = m.opt("content")
            if (m.optString("role") == "user" && c is JSONArray) {
                for (j in 0 until c.length()) {
                    val b = c.getJSONObject(j)
                    if (b.optString("type") == "tool_result") {
                        seen++
                        if (seen > KEEP_RESULTS) b.put("content", "[نتيجة قديمة اتحذفت]")
                    }
                }
            }
        }
    }

    override suspend fun chat(
        userText: String,
        system: String,
        exec: suspend (String, JSONObject) -> String,
        onText: (String) -> Unit
    ): String {
        val startLen = history.length()
        try {
            history.put(JSONObject().put("role", "user").put("content", userText))
            val toolsJson = Tools.claudeTools()
            var step = 0
            while (step < MAX_STEPS) {
                step++
                currentCoroutineContext().ensureActive()
                prune()
                val body = JSONObject()
                    .put("model", Prefs.claudeModel)
                    .put("max_tokens", 16000)
                    .put("system", system)
                    .put("tools", toolsJson)
                    .put("messages", history)
                val raw = Http.post(
                    "https://api.anthropic.com/v1/messages",
                    mapOf("x-api-key" to Prefs.claudeKey, "anthropic-version" to "2023-06-01"),
                    body.toString()
                )
                val resp = JSONObject(raw)
                val content = resp.getJSONArray("content")
                history.put(JSONObject().put("role", "assistant").put("content", content))

                val texts = StringBuilder()
                val uses = ArrayList<JSONObject>()
                for (i in 0 until content.length()) {
                    val b = content.getJSONObject(i)
                    when (b.optString("type")) {
                        "text" -> texts.append(b.optString("text"))
                        "tool_use" -> uses.add(b)
                    }
                }
                if (uses.isEmpty()) {
                    return texts.toString().ifBlank { "(الرد جه فاضي)" }
                }
                if (texts.isNotBlank()) onText(texts.toString())

                val results = JSONArray()
                for (u in uses) {
                    val out = try {
                        exec(u.getString("name"), u.optJSONObject("input") ?: JSONObject())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "خطأ: ${e.message}"
                    }
                    results.put(
                        JSONObject()
                            .put("type", "tool_result")
                            .put("tool_use_id", u.getString("id"))
                            .put("content", out.take(30000))
                    )
                }
                history.put(JSONObject().put("role", "user").put("content", results))
            }
            return "وصلت للحد الأقصى من الخطوات في طلب واحد. قولّي \"كمّل\" لو عايزني أكمل."
        } catch (e: Throwable) {
            truncate(history, startLen)
            throw e
        }
    }
}

// ---------------------------------------------------------------- Gemini

class GeminiProvider : Provider {
    private val history = JSONArray()

    override fun reset() {
        truncate(history, 0)
    }

    private fun prune() {
        var seen = 0
        for (i in history.length() - 1 downTo 0) {
            val m = history.getJSONObject(i)
            val parts = m.optJSONArray("parts") ?: continue
            for (j in 0 until parts.length()) {
                val fr = parts.getJSONObject(j).optJSONObject("functionResponse")
                if (fr != null) {
                    seen++
                    if (seen > KEEP_RESULTS) fr.put("response", JSONObject().put("result", "[نتيجة قديمة اتحذفت]"))
                }
            }
        }
    }

    override suspend fun chat(
        userText: String,
        system: String,
        exec: suspend (String, JSONObject) -> String,
        onText: (String) -> Unit
    ): String {
        val startLen = history.length()
        try {
            history.put(
                JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userText)))
            )
            val toolsJson = Tools.geminiTools()
            var step = 0
            while (step < MAX_STEPS) {
                step++
                currentCoroutineContext().ensureActive()
                prune()
                val body = JSONObject()
                    .put(
                        "systemInstruction",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
                    )
                    .put("contents", history)
                    .put("tools", toolsJson)
                    .put("generationConfig", JSONObject().put("maxOutputTokens", 16000))
                val url = "https://generativelanguage.googleapis.com/v1beta/models/${Prefs.geminiModel}:generateContent"
                val raw = Http.post(url, mapOf("x-goog-api-key" to Prefs.geminiKey), body.toString())
                val resp = JSONObject(raw)

                val cands = resp.optJSONArray("candidates")
                if (cands == null || cands.length() == 0) {
                    truncate(history, startLen)
                    return "الرد اتحجب أو جه فاضي: " + (resp.optJSONObject("promptFeedback")?.toString() ?: "")
                }
                val cand = cands.getJSONObject(0)
                val content = cand.optJSONObject("content")
                val parts = content?.optJSONArray("parts")
                if (content == null || parts == null) {
                    truncate(history, startLen)
                    return "الرد جه فاضي (finishReason=${cand.optString("finishReason")})"
                }
                if (!content.has("role")) content.put("role", "model")
                history.put(content)

                val texts = StringBuilder()
                val calls = ArrayList<JSONObject>()
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    val fc = p.optJSONObject("functionCall")
                    if (fc != null) {
                        calls.add(fc)
                    } else if (p.has("text") && !p.optBoolean("thought", false)) {
                        texts.append(p.optString("text"))
                    }
                }
                if (calls.isEmpty()) {
                    return texts.toString().ifBlank { "(الرد جه فاضي)" }
                }
                if (texts.isNotBlank()) onText(texts.toString())

                val respParts = JSONArray()
                for (c in calls) {
                    val fname = c.getString("name")
                    val out = try {
                        exec(fname, c.optJSONObject("args") ?: JSONObject())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "خطأ: ${e.message}"
                    }
                    respParts.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().put("name", fname)
                                .put("response", JSONObject().put("result", out.take(30000)))
                        )
                    )
                }
                history.put(JSONObject().put("role", "user").put("parts", respParts))
            }
            return "وصلت للحد الأقصى من الخطوات في طلب واحد. قولّي \"كمّل\" لو عايزني أكمل."
        } catch (e: Throwable) {
            truncate(history, startLen)
            throw e
        }
    }
}
