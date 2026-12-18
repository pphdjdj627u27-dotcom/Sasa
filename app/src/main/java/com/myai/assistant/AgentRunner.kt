package com.myai.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

data class ChatMsg(val role: String, val text: String)

object AgentRunner {

    interface Listener {
        fun onMessage(m: ChatMsg)
        fun onState(running: Boolean)
        fun onConfirm(question: String)
        fun onConfirmClosed()
    }

    private const val CHANNEL = "agent"
    private const val ACT_STOP = "com.myai.assistant.STOP"
    private const val ACT_YES = "com.myai.assistant.YES"
    private const val ACT_NO = "com.myai.assistant.NO"
    private const val N_RUN = 1
    private const val N_ASK = 2

    val transcript = ArrayList<ChatMsg>()
    var listener: Listener? = null

    @Volatile
    var running = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private lateinit var app: Context

    private val claude = ClaudeProvider()
    private val gemini = GeminiProvider()

    @Volatile
    private var pending: CompletableDeferred<Boolean>? = null

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        val ch = NotificationChannel(CHANNEL, "نشاط المساعد", NotificationManager.IMPORTANCE_HIGH)
        (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
    }

    fun addMsg(role: String, text: String) {
        main.post {
            val m = ChatMsg(role, text)
            transcript.add(m)
            listener?.onMessage(m)
        }
    }

    private fun setRunning(v: Boolean) {
        running = v
        main.post { listener?.onState(v) }
    }

    fun newChat() {
        stop()
        claude.reset()
        gemini.reset()
        transcript.clear()
    }

    fun stop() {
        job?.cancel()
        pending?.complete(false)
    }

    fun answer(yes: Boolean) {
        pending?.complete(yes)
    }

    fun send(text: String) {
        if (running) return
        if (Prefs.activeKey().isBlank()) {
            addMsg("error", "لازم تحط مفتاح الـ API في الإعدادات الأول.")
            return
        }
        addMsg("user", text)
        setRunning(true)
        val provider: Provider = if (Prefs.provider == "gemini") gemini else claude
        job = scope.launch {
            try {
                postRunning()
                val reply = provider.chat(
                    text,
                    SystemPrompt.build(),
                    { name, args ->
                        addMsg("tool", describe(name, args))
                        exec(name, args)
                    },
                    { t -> addMsg("assistant", t) }
                )
                if (reply.isNotBlank()) addMsg("assistant", reply)
            } catch (e: CancellationException) {
                addMsg("info", "اتوقف.")
                throw e
            } catch (e: Exception) {
                addMsg("error", "حصل خطأ: ${e.message}")
            } finally {
                setRunning(false)
                cancelNotif(N_RUN)
            }
        }
    }

    private fun describe(name: String, args: JSONObject): String {
        val a = args.toString()
        return "⚙ $name " + (if (a.length > 120) a.take(120) + "…" else a)
    }

    private suspend fun exec(name: String, args: JSONObject): String {
        return when (name) {
            "remember" -> {
                Prefs.addMemory(args.optString("fact"))
                "تم الحفظ."
            }
            "ask_user" -> {
                if (confirm(args.optString("question"))) "المستخدم وافق."
                else "المستخدم رفض أو ماردش. متنفّذش الإجراء ده."
            }
            "wait" -> {
                delay(args.optInt("seconds", 1).coerceIn(1, 15) * 1000L)
                "تم."
            }
            else -> Tools.runPhoneTool(name, args)
        }
    }

    private suspend fun confirm(question: String): Boolean {
        val d = CompletableDeferred<Boolean>()
        pending = d
        postAsk(question)
        main.post { listener?.onConfirm(question) }
        val r = withTimeoutOrNull(120_000L) { d.await() } ?: false
        pending = null
        cancelNotif(N_ASK)
        main.post { listener?.onConfirmClosed() }
        return r
    }

    // ---------- notifications ----------

    private fun pi(action: String, code: Int): PendingIntent {
        val i = Intent(app, AgentReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(app, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun postNotif(id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(app).notify(id, n)
        } catch (e: SecurityException) {
            // notification permission not granted - ignore
        }
    }

    private fun cancelNotif(id: Int) {
        NotificationManagerCompat.from(app).cancel(id)
    }

    private fun postRunning() {
        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("المساعد شغّال")
            .setContentText("اضغط إيقاف لو عايز توقفه")
            .setOngoing(true)
            .addAction(0, "إيقاف", pi(ACT_STOP, 1))
            .build()
        postNotif(N_RUN, n)
    }

    private fun postAsk(q: String) {
        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("المساعد عايز موافقتك")
            .setContentText(q)
            .setStyle(NotificationCompat.BigTextStyle().bigText(q))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "موافق", pi(ACT_YES, 2))
            .addAction(0, "لا", pi(ACT_NO, 3))
            .build()
        postNotif(N_ASK, n)
    }

    fun handleAction(action: String?) {
        when (action) {
            ACT_STOP -> stop()
            ACT_YES -> answer(true)
            ACT_NO -> answer(false)
        }
    }
}

class AgentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AgentRunner.handleAction(intent.action)
    }
}
