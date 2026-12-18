package com.myai.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity(), AgentRunner.Listener {

    private lateinit var adapter: ChatAdapter
    private lateinit var list: RecyclerView
    private lateinit var input: EditText
    private lateinit var sendBtn: MaterialButton
    private lateinit var banner: TextView
    private lateinit var titleView: TextView
    private var dialog: AlertDialog? = null
    private var built = false

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (t != null) input.setText(t)
        }
    }

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        AgentRunner.init(this)
        if (!Prefs.signedIn) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        buildUi()
        built = true
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Colors.BG)

        // header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setBackgroundColor(Colors.PANEL)
        header.setPadding(dp(16), dp(8), dp(8), dp(8))
        titleView = TextView(this)
        titleView.textSize = 19f
        titleView.setTypeface(null, Typeface.BOLD)
        titleView.setTextColor(Colors.TEXT)
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(headerButton("＋") {
            AgentRunner.newChat()
            adapter.notifyDataSetChanged()
            greet()
        })
        header.addView(headerButton("⚙") { startActivity(Intent(this, SettingsActivity::class.java)) })
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // banner
        banner = TextView(this)
        banner.textSize = 13f
        banner.setTextColor(Color.parseColor("#7A4B00"))
        banner.setBackgroundColor(Color.parseColor("#FFF3D6"))
        banner.setPadding(dp(16), dp(10), dp(16), dp(10))
        banner.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        root.addView(banner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // messages
        list = RecyclerView(this)
        adapter = ChatAdapter(this, AgentRunner.transcript)
        val lm = LinearLayoutManager(this)
        lm.stackFromEnd = true
        list.layoutManager = lm
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // input
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(Colors.PANEL)
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))

        val mic = headerButton("🎤") { startVoice() }
        bar.addView(mic)

        input = EditText(this)
        input.hint = "اكتب أو اتكلم…"
        input.setTextColor(Colors.TEXT)
        input.setHintTextColor(Colors.MUTED)
        input.maxLines = 5
        input.background = rounded(Colors.BG, 20, Colors.BORDER)
        input.setPadding(dp(14), dp(10), dp(14), dp(10))
        bar.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        sendBtn = MaterialButton(this)
        sendBtn.text = "إرسال"
        sendBtn.setOnClickListener { onSend() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginStart = dp(6)
        bar.addView(sendBtn, lp)

        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        if (AgentRunner.transcript.isEmpty()) greet()
    }

    private fun greet() {
        val name = Prefs.assistantName.ifBlank { "مساعدك" }
        val user = Prefs.userName
        val hello = if (user.isBlank()) "أهلاً! أنا $name." else "أهلاً يا $user! أنا $name."
        AgentRunner.addMsg("assistant", "$hello اطلب مني أي حاجة: كود Roblox، أسئلة، أو تنفيذ مهام على تليفونك.")
    }

    private fun headerButton(label: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.textSize = 22f
        t.gravity = Gravity.CENTER
        t.setPadding(dp(12), dp(6), dp(12), dp(6))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun onSend() {
        if (AgentRunner.running) {
            AgentRunner.stop()
            return
        }
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        AgentRunner.send(text)
    }

    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
        try {
            speech.launch(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "التعرف على الصوت مش متاح على جهازك", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!built) return
        titleView.text = Prefs.assistantName.ifBlank { "مساعدي" }
        updateBanner()
        AgentRunner.listener = this
        onState(AgentRunner.running)
        adapter.notifyDataSetChanged()
        scrollToEnd()
    }

    override fun onPause() {
        super.onPause()
        if (AgentRunner.listener === this) AgentRunner.listener = null
        dialog?.dismiss()
    }

    private fun updateBanner() {
        when {
            Prefs.activeKey().isBlank() -> {
                banner.text = "⚠ لسه ماحطّيتش مفتاح API. اضغط ⚙ وأضفه."
                banner.visibility = android.view.View.VISIBLE
            }
            PhoneControlService.instance == null -> {
                banner.text = "عشان أتحكم في تليفونك: اضغط هنا وفعّل الخدمة من إمكانية الوصول."
                banner.visibility = android.view.View.VISIBLE
            }
            else -> banner.visibility = android.view.View.GONE
        }
    }

    private fun scrollToEnd() {
        if (adapter.itemCount > 0) list.scrollToPosition(adapter.itemCount - 1)
    }

    // ----- AgentRunner.Listener -----

    override fun onMessage(m: ChatMsg) {
        adapter.notifyItemInserted(adapter.itemCount - 1)
        scrollToEnd()
    }

    override fun onState(running: Boolean) {
        sendBtn.text = if (running) "⏹ إيقاف" else "إرسال"
    }

    override fun onConfirm(question: String) {
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle("موافقتك مطلوبة")
            .setMessage(question)
            .setCancelable(false)
            .setPositiveButton("موافق") { _, _ -> AgentRunner.answer(true) }
            .setNegativeButton("لا") { _, _ -> AgentRunner.answer(false) }
            .show()
    }

    override fun onConfirmClosed() {
        dialog?.dismiss()
    }
}

class ChatAdapter(private val ctx: Context, private val items: List<ChatMsg>) :
    RecyclerView.Adapter<ChatAdapter.VH>() {

    class VH(val root: FrameLayout, val tv: TextView) : RecyclerView.ViewHolder(root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val root = FrameLayout(ctx)
        root.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.setPadding(ctx.dp(10), ctx.dp(4), ctx.dp(10), ctx.dp(4))
        val tv = TextView(ctx)
        tv.setTextIsSelectable(true)
        tv.maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.86f).toInt()
        tv.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
        root.addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return VH(root, tv)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val m = items[position]
        val tv = holder.tv
        val lp = tv.layoutParams as FrameLayout.LayoutParams
        when (m.role) {
            "user" -> {
                lp.gravity = Gravity.END
                tv.background = ctx.rounded(Colors.PRIMARY, 16)
                tv.setTextColor(Color.WHITE)
                tv.textSize = 15f
                tv.setTypeface(null, Typeface.NORMAL)
            }
            "assistant" -> {
                lp.gravity = Gravity.START
                tv.background = ctx.rounded(Colors.PANEL, 16, Colors.BORDER)
                tv.setTextColor(Colors.TEXT)
                tv.textSize = 15f
                tv.setTypeface(null, Typeface.NORMAL)
            }
            "error" -> {
                lp.gravity = Gravity.CENTER_HORIZONTAL
                tv.background = null
                tv.setTextColor(Colors.ERROR)
                tv.textSize = 13f
                tv.setTypeface(null, Typeface.NORMAL)
            }
            else -> {
                lp.gravity = Gravity.CENTER_HORIZONTAL
                tv.background = null
                tv.setTextColor(Colors.MUTED)
                tv.textSize = 12f
                tv.setTypeface(null, Typeface.ITALIC)
            }
        }
        tv.layoutParams = lp
        tv.text = m.text
    }

    override fun getItemCount(): Int = items.size
}
