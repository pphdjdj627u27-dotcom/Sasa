package com.myai.assistant

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (::sp.isInitialized) return
        val app = ctx.applicationContext
        sp = try {
            val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                app,
                "secure_prefs",
                key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            app.getSharedPreferences("fallback_prefs", Context.MODE_PRIVATE)
        }
    }

    private fun str(k: String, d: String = ""): String = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) {
        sp.edit().putString(k, v).apply()
    }

    var signedIn: Boolean
        get() = sp.getBoolean("signedIn", false)
        set(v) {
            sp.edit().putBoolean("signedIn", v).apply()
        }

    var userEmail: String
        get() = str("userEmail")
        set(v) = put("userEmail", v)

    var userName: String
        get() = str("userName")
        set(v) = put("userName", v)

    var assistantName: String
        get() = str("assistantName")
        set(v) = put("assistantName", v)

    var personality: String
        get() = str("personality")
        set(v) = put("personality", v)

    /** "claude" or "gemini" */
    var provider: String
        get() = str("provider", "claude")
        set(v) = put("provider", v)

    var claudeKey: String
        get() = str("claudeKey")
        set(v) = put("claudeKey", v)

    var geminiKey: String
        get() = str("geminiKey")
        set(v) = put("geminiKey", v)

    var claudeModel: String
        get() = str("claudeModel", "claude-sonnet-5-5")
        set(v) = put("claudeModel", v)

    var geminiModel: String
        get() = str("geminiModel", "gemini-2.5-pro")
        set(v) = put("geminiModel", v)

    fun activeKey(): String = if (provider == "gemini") geminiKey else claudeKey

    fun memory(): List<String> {
        val arr = try {
            JSONArray(str("memory", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) out.add(arr.optString(i))
        return out
    }

    fun addMemory(fact: String) {
        val f = fact.trim()
        if (f.isEmpty()) return
        val list = ArrayList(memory())
        if (list.contains(f)) return
        list.add(f)
        while (list.size > 100) list.removeAt(0)
        val arr = JSONArray()
        for (s in list) arr.put(s)
        put("memory", arr.toString())
    }

    fun clearMemory() {
        put("memory", "[]")
    }

    fun signOutLocal() {
        signedIn = false
        userEmail = ""
        userName = ""
    }
}
