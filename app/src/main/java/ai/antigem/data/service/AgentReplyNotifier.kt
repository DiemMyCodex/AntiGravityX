package ai.antigem.data.service

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.LanguageManager
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

object AgentReplyNotifier {
    private const val CHANNEL_ID = "agent_replies"
    private const val REPLY_NOTIF_ID = 4201
    private const val APPROVAL_NOTIF_ID = 4202
    private val startedActivities = AtomicInteger(0)
    @Volatile private var installed = false
    @Volatile private var lastNotifiedMessageId: String? = null
    @Volatile private var lastNotifiedApprovalKey: String? = null

    val isAppVisible: Boolean get() = startedActivities.get() > 0

    fun install(app: Application) {
        if (installed) return
        installed = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                if (startedActivities.incrementAndGet() == 1) {
                    runCatching {
                        NotificationManagerCompat.from(app).apply {
                            cancel(REPLY_NOTIF_ID)
                            cancel(APPROVAL_NOTIF_ID)
                        }
                    }
                }
            }
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                startedActivities.updateAndGet { (it - 1).coerceAtLeast(0) }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun notifyReply(
        context: Context,
        agent: AgentKind,
        messageId: String,
        rawContent: String,
        conversationTitle: String?
    ) {
        if (isAppVisible) return
        if (messageId.isBlank() || messageId == lastNotifiedMessageId) return
        val preview = cleanPreview(rawContent)
        if (preview.isBlank()) return
        if (!canPost(context)) return
        lastNotifiedMessageId = messageId
        val vi = isVietnamese()
        val label = agentName(agent)
        val title = if (vi) "$label đã phản hồi" else "$label replied"
        post(context, REPLY_NOTIF_ID, title, preview, conversationTitle)
    }

    fun notifyApproval(
        context: Context,
        agent: AgentKind,
        detail: String,
        key: String
    ) {
        if (isAppVisible) return
        if (key.isBlank() || key == lastNotifiedApprovalKey) return
        if (!canPost(context)) return
        lastNotifiedApprovalKey = key
        val vi = isVietnamese()
        val label = agentName(agent)
        val title = if (vi) "$label đang chờ xác nhận" else "$label needs approval"
        val body = detail.ifBlank { if (vi) "Chạm để xem và duyệt yêu cầu." else "Tap to review and approve." }
        post(context, APPROVAL_NOTIF_ID, title, body, null)
    }

    private fun canPost(context: Context): Boolean = runCatching {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }.getOrDefault(false)

    private fun post(
        context: Context,
        notifId: Int,
        title: String,
        body: String,
        subText: String?
    ) {
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
                val chName = if (isVietnamese()) "Phản hồi từ AI" else "Agent replies"
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, chName, NotificationManager.IMPORTANCE_HIGH).apply {
                        enableVibration(true)
                        setShowBadge(true)
                    }
                )
            }
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val largeIcon = runCatching {
                BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
            }.getOrNull()
            val style = NotificationCompat.BigTextStyle().bigText(body)
            val cleanSub = subText
                ?.trim()
                ?.takeIf { it.isNotBlank() && it != "New Chat" && it != "Conversation" }
                ?.let { if (it.length > 26) it.take(23).trimEnd() + "…" else it }
            if (cleanSub != null) {
                style.setSummaryText(cleanSub)
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_home_chat)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(style)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
            if (largeIcon != null) builder.setLargeIcon(largeIcon)
            nm.notify(notifId, builder.build())
        }
    }

    private fun isVietnamese(): Boolean {
        val appLang = runCatching { LanguageManager.currentId }.getOrNull().orEmpty()
        return appLang.startsWith("vi", ignoreCase = true) ||
            Locale.getDefault().language.startsWith("vi", ignoreCase = true)
    }

    private fun agentName(agent: AgentKind): String = when (agent) {
        AgentKind.AGY -> "Antigravity"
        AgentKind.CLAUDE -> "Claude"
        AgentKind.OPENCODE -> "OpenCode"
        AgentKind.CODEX -> "Codex"
        AgentKind.LOCAL -> "Local AI"
    }

    private fun cleanPreview(raw: String): String {
        val withoutHidden = raw
            .replace(Regex("<!--\\s*thought\\b[^>]*-->[\\s\\S]*?(?:<!--\\s*/thought\\s*-->|$)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<thought\\b[^>]*>[\\s\\S]*?(?:</thought>|$)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<!--\\s*tool_call:[^>]*-->", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<tool_call\\b[^>]*>[\\s\\S]*?(?:</tool_call>|$)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("```antigem-memory[\\s\\S]*?```", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<!--\\s*/?error\\s*-->", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<!--[\\s\\S]*?-->"), " ")
        val text = withoutHidden
            .replace(Regex("```[a-zA-Z0-9_-]*\\n?"), "")
            .replace("```", "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("[*_`>#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (text.length > 260) text.take(257).trimEnd() + "…" else text
    }
}
