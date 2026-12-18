package com.myai.assistant

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.material.button.MaterialButton

class LoginActivity : AppCompatActivity() {

    private lateinit var status: TextView

    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(res.data)
        try {
            val acc = task.getResult(ApiException::class.java)
            Prefs.userEmail = acc.email ?: ""
            Prefs.userName = acc.displayName ?: ""
            finishLogin()
        } catch (e: ApiException) {
            status.text = "فشل الدخول بجوجل (كود ${e.statusCode}). لو الكود 10 يبقى لسه معملتش إعداد OAuth في Google Cloud (موضح في README). تقدر تكمل بدون جوجل."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setPadding(dp(28), dp(28), dp(28), dp(28))
        root.setBackgroundColor(Colors.BG)

        val title = TextView(this)
        title.text = "أهلاً بيك 👋"
        title.textSize = 28f
        title.setTypeface(null, Typeface.BOLD)
        title.setTextColor(Colors.TEXT)
        title.gravity = Gravity.CENTER
        root.addView(title)

        val sub = TextView(this)
        sub.text = "مساعدك الشخصي الخاص بيك. سجّل دخولك عشان يعرف إنت مين."
        sub.textSize = 15f
        sub.setTextColor(Colors.MUTED)
        sub.gravity = Gravity.CENTER
        sub.setPadding(0, dp(8), 0, dp(32))
        root.addView(sub)

        val google = MaterialButton(this)
        google.text = "الدخول بحساب جوجل"
        google.setOnClickListener {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .requestProfile()
                .build()
            launcher.launch(GoogleSignIn.getClient(this, gso).signInIntent)
        }
        root.addView(google, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val guest = MaterialButton(this)
        guest.text = "متابعة بدون جوجل"
        guest.setBackgroundColor(Color.TRANSPARENT)
        guest.setTextColor(Colors.PRIMARY)
        guest.elevation = 0f
        guest.stateListAnimator = null
        guest.setOnClickListener { finishLogin() }
        root.addView(guest, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        status = TextView(this)
        status.setTextColor(Color.parseColor("#C0392B"))
        status.textSize = 13f
        status.gravity = Gravity.CENTER
        status.setPadding(0, dp(16), 0, 0)
        root.addView(status)

        setContentView(root)
    }

    private fun finishLogin() {
        Prefs.signedIn = true
        val next = if (Prefs.assistantName.isBlank()) {
            Intent(this, SettingsActivity::class.java).putExtra("first", true)
        } else {
            Intent(this, MainActivity::class.java)
        }
        startActivity(next)
        finish()
    }
}
