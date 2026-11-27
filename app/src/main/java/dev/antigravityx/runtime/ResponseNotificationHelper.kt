package dev.antigravityx.runtime

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dev.antigravityx.MainActivity
import dev.antigravityx.R

/**
 * Posts clean, Claude-style heads-up notifications when an AI response completes while
 * AntiGravityX is in the background, and clears them automatically on return to foreground.
 */
object ResponseNotificationHelper {
    const val CHANNEL_ID: String = "agx_response_channel"
    const val EXTRA_OPEN_SESSION_ID: String = "dev.antigravityx.extra.OPEN_SESSION_ID"

    private const val CHANNEL_NAME: String = "Response Alerts"
    private const val BASE_NOTIFICATION_ID: Int = 48100
    private const val MAX_PREVIEW_CHARS: Int = 260

    private val CODE_FENCE_REGEX = Regex("```[a-zA-Z0-9_-]*\\s*")
    private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val MARKDOWN_HEADING_REGEX = Regex("(?m)^\\s{0,3}#{1,6}\\s+")
    private val MARKDOWN_QUOTE_REGEX = Regex("(?m)^\\s*>+\\s?")
    private val MARKDOWN_EMPHASIS_REGEX = Regex("[*_~`]+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun notifyResponseReady(
        context: Context,
        sessionId: String?,
        sessionTitle: String?,
        rawPreview: String,
        isError: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureChannel(manager)

        val cleanTitle = sessionTitle
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("AntiGravityX", ignoreCase = true) && !it.equals("Session", ignoreCase = true) }

        val formattedPreview = formatPreviewText(rawPreview).ifEmpty {
            if (isError) {
                "The task stopped before completing. Open AntiGravityX to inspect."
            } else {
                "Finished processing your request. Tap to view the full response."
            }
        }

        val headline = if (isError) "AntiGravityX couldn't finish" else "AntiGravityX responded"

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sessionId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_SESSION_ID, sessionId)
            }
        }
        val notificationId = notificationIdFor(sessionId)
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
            .setContentTitle(headline)
            .setContentText(formattedPreview)
            .setStyle(
                Notification.BigTextStyle()
                    .setBigContentTitle(headline)
                    .bigText(formattedPreview),
            )
            .setContentIntent(pendingIntent)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())

        if (cleanTitle != null) {
            builder.setSubText(cleanTitle)
        }

        runCatching {
            manager.notify(notificationId, builder.build())
        }
    }

    fun cancelAll(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            val active = manager.activeNotifications
            for (item in active) {
                if (item.notification.channelId == CHANNEL_ID) {
                    manager.cancel(item.tag, item.id)
                }
            }
        }
    }

    internal fun formatPreviewText(raw: String, maxChars: Int = MAX_PREVIEW_CHARS): String {
        if (raw.isBlank()) return ""
        var cleaned = raw
            .replace(CODE_FENCE_REGEX, " ")
            .replace(MARKDOWN_LINK_REGEX, "$1")
            .replace(MARKDOWN_HEADING_REGEX, "")
            .replace(MARKDOWN_QUOTE_REGEX, "")
            .replace(MARKDOWN_EMPHASIS_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        if (cleaned.length > maxChars) {
            val cut = cleaned.take(maxChars)
            val lastSpace = cut.lastIndexOf(' ')
            cleaned = (if (lastSpace > maxChars / 2) cut.substring(0, lastSpace) else cut).trimEnd() + "..."
        }
        return cleaned
    }

    private fun notificationIdFor(sessionId: String?): Int {
        if (sessionId.isNullOrBlank()) return BASE_NOTIFICATION_ID
        return BASE_NOTIFICATION_ID + 1 + (sessionId.hashCode() and 0x0FFF)
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts when AntiGravityX finishes responding while you are outside the app"
            setShowBadge(true)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }
}
