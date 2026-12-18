package com.myai.assistant

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.material.button.MaterialButton

class SettingsActivity : AppCompatActivity() {

    private lateinit var form: LinearLayout
    private lateinit var etName: EditText
    private lateinit var etPersonality: EditText
    private lateinit var spProvider: Spinner
    private lateinit var etClaudeKey: EditText
    private lateinit var etClaudeModel: EditText
    private lateinit var etGeminiKey: EditText
    private lateinit var etGeminiModel: EditText
    private lateinit var accStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        val first = intent.getBooleanExtra("first", false)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Colors.BG)
        form = LinearLayout(this)
        form.orientation = LinearLayout.VERTICAL
        form.setPadding(dp(20), dp(20), dp(20), dp(40))
        scroll.addView(form)

        heading("الإعدادات")
        if (Prefs.userEmail.isNotBlank()) hint("مسجّل بـ: ${Prefs.userEmail}")

        label("اسم المساعد بتاعك")
        etName = edit(Prefs.assistantName, "مثلاً: جارفيس، نوفا، أو أي اسم تحبه")

        label("شخصيته وتعليماتك الخاصة (اختياري)")
        etPersonality = edit(Prefs.personality, "مثلاً: رد بالعامية المصرية، اختصر، ناديني باسمي…")
        etPersonality.minLines = 3
        etPersonality.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE

        label("الذكاء الاصطناعي المستخدم")
        spProvider = Spinner(this)
        spProvider.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Claude", "Gemini"))
        spProvider.setSelection(if (Prefs.provider == "gemini") 1 else 0)
        form.addView(spProvider)

        label("مفتاح Claude API")
        etClaudeKey = edit(Prefs.claudeKey, "sk-ant-...")
        etClaudeKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        label("موديل Claude")
        etClaudeModel = edit(Prefs.claudeModel, "claude-sonnet-5-5")

        label("مفتاح Gemini API")
        etGeminiKey = edit(Prefs.geminiKey, "AIza...")
        etGeminiKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        label("موديل Gemini")
        etGeminiModel = edit(Prefs.geminiModel, "gemini-2.5-pro")

        hint("المفاتيح بتتخزن مشفّرة على تليفونك بس.")

        label("التحكم في الجهاز")
        accStatus = TextView(this)
        accStatus.textSize = 14f
        form.addView(accStatus)
        button("فتح إعدادات إمكانية الوصول") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        hint("لو أندرويد 13+ وملقيتش الخدمة تتفعّل: من معلومات التطبيق اضغط ⋮ ثم \"السماح بالإعدادات المقيّدة\" وارجع فعّلها.")

        space(16)
        button("حفظ") {
            Prefs.assistantName = etName.text.toString().trim().ifBlank { "مساعدي" }
            Prefs.personality = etPersonality.text.toString().trim()
            Prefs.provider = if (spProvider.selectedItemPosition == 1) "gemini" else "claude"
            Prefs.claudeKey = etClaudeKey.text.toString().trim()
            Prefs.claudeModel = etClaudeModel.text.toString().trim().ifBlank { "claude-sonnet-5-5" }
            Prefs.geminiKey = etGeminiKey.text.toString().trim()
            Prefs.geminiModel = etGeminiModel.text.toString().trim().ifBlank { "gemini-2.5-pro" }
            if (first) {
                startActivity(Intent(this, MainActivity::class.java))
            }
            finish()
        }
        button("مسح ذاكرة المساعد") {
            Prefs.clearMemory()
            Toast.makeText(this, "تم مسح الذاكرة", Toast.LENGTH_SHORT).show()
        }
        button("تسجيل الخروج") {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
            GoogleSignIn.getClient(this, gso).signOut()
            Prefs.signOutLocal()
            AgentRunner.newChat()
            val i = Intent(this, LoginActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(i)
            finish()
        }

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val on = PhoneControlService.instance != null
        accStatus.text = if (on) "✅ مفعّل" else "❌ مش مفعّل"
    }

    private fun heading(t: String) {
        val v = TextView(this)
        v.text = t
        v.textSize = 24f
        v.setTypeface(null, Typeface.BOLD)
        v.setTextColor(Colors.TEXT)
        form.addView(v)
    }

    private fun label(t: String) {
        val v = TextView(this)
        v.text = t
        v.textSize = 14f
        v.setTypeface(null, Typeface.BOLD)
        v.setTextColor(Colors.TEXT)
        v.setPadding(0, dp(18), 0, dp(4))
        form.addView(v)
    }

    private fun hint(t: String) {
        val v = TextView(this)
        v.text = t
        v.textSize = 12f
        v.setTextColor(Colors.MUTED)
        v.setPadding(0, dp(6), 0, 0)
        form.addView(v)
    }

    private fun edit(value: String, hintText: String): EditText {
        val e = EditText(this)
        e.setText(value)
        e.hint = hintText
        e.setTextColor(Colors.TEXT)
        e.setHintTextColor(Colors.MUTED)
        e.background = rounded(Colors.PANEL, 10, Colors.BORDER)
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        form.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return e
    }

    private fun button(t: String, onClick: () -> Unit) {
        val b = MaterialButton(this)
        b.text = t
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        form.addView(b, lp)
    }

    private fun space(h: Int) {
        val v = View(this)
        form.addView(v, LinearLayout.LayoutParams(1, dp(h)))
    }
}
