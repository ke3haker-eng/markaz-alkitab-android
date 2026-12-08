package com.markazalkitab.app.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.markazalkitab.app.MainActivity
import com.markazalkitab.app.R
import com.markazalkitab.app.data.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

object NotificationHelper {
    const val CHANNEL_MESSAGES = "markaz_messages"
    const val CHANNEL_ASSIGNMENTS = "markaz_assignments"
    const val CHANNEL_DAILY_RECORDS = "markaz_daily_records"
    const val CHANNEL_GENERAL = "markaz_general"
    const val CHANNEL_SERVICE = "markaz_bg_service"
    const val SERVICE_NOTIFICATION_ID = 9001

    const val EXTRA_NAV_TYPE = "extra_nav_type"
    const val EXTRA_THREAD_KEY = "extra_thread_key"
    const val EXTRA_THREAD_TITLE = "extra_thread_title"
    const val EXTRA_ASG_ID = "extra_asg_id"

    private const val HISTORY_PREFS = "markaz_notif_history"
    private const val BRAND_EMERALD = 0xFF0F766E.toInt()
    private val idGenerator = AtomicInteger(1000)

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val channels = listOf(
            NotificationChannel(
                CHANNEL_MESSAGES,
                "الرسائل والمحادثات",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات الرسائل الجديدة والمحادثات الصوتية والمرئية"
                enableVibration(true)
                enableLights(true)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_ASSIGNMENTS,
                "الواجبات والمسابقات",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات الواجبات الجديدة وتحديثات دوري فرسان القرآن"
                enableVibration(true)
                enableLights(true)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_DAILY_RECORDS,
                "التسجيل اليومي والحضور",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيهات الحضور والتسميع اليومي والملاحظات"
                enableVibration(true)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_GENERAL,
                "تنبيهات عامة",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "إشعارات النظام والتحديثات العامة"
            },
            NotificationChannel(
                CHANNEL_SERVICE,
                "ملخص المتابعة السريع",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "عرض آخر تسميع ونقاط المسابقة في شريط الإشعارات"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun resolveChannelId(rawChannel: String?): String = when (rawChannel?.lowercase()?.trim()) {
        "messages", "chat", CHANNEL_MESSAGES -> CHANNEL_MESSAGES
        "assignments", "competition", "competitions", CHANNEL_ASSIGNMENTS -> CHANNEL_ASSIGNMENTS
        "daily", "daily_records", "attendance", "recitation", CHANNEL_DAILY_RECORDS -> CHANNEL_DAILY_RECORDS
        else -> CHANNEL_GENERAL
    }

    fun buildServiceNotification(context: Context): Notification {
        createChannels(context)
        val prefs = AppPreferences(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = prefs.statusSummaryTitle.ifBlank { "الرضوان" }
        val body = prefs.statusSummaryBody.ifBlank { "متصل لاستقبال الرسائل والواجبات" }
        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_markaz)
            .setColor(BRAND_EMERALD)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun refreshServiceNotification(context: Context) {
        if (FcmTokenManager.isFcmActive(context)) return
        val prefs = AppPreferences(context)
        if (!prefs.notificationsEnabled || prefs.authToken.isBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        NotificationManagerCompat.from(context).notify(
            SERVICE_NOTIFICATION_ID,
            buildServiceNotification(context)
        )
    }

    fun appendLocalReplyToHistory(context: Context, tag: String, replyText: String) {
        pushHistoryItem(context, tag, "أنت", replyText)
    }

    fun clearThreadNotification(context: Context, tag: String) {
        context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(tag)
            .apply()
        NotificationManagerCompat.from(context).cancel(tag.hashCode())
    }

    fun clearAllHistory(context: Context) {
        context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    private fun pushHistoryItem(context: Context, tag: String, sender: String, text: String): List<Triple<String, String, Long>> {
        val sp = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
        val arr = try { JSONArray(sp.getString(tag, "[]") ?: "[]") } catch (_: Throwable) { JSONArray() }
        val now = System.currentTimeMillis()
        arr.put(JSONObject().put("s", sender).put("t", text).put("ts", now))
        val list = mutableListOf<Triple<String, String, Long>>()
        val start = (arr.length() - 5).coerceAtLeast(0)
        val trimmed = JSONArray()
        for (i in start until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            trimmed.put(obj)
            list.add(Triple(obj.optString("s"), obj.optString("t"), obj.optLong("ts", now)))
        }
        sp.edit().putString(tag, trimmed.toString()).apply()
        return list
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        channelKey: String? = null,
        tag: String? = null,
        navType: String? = null,
        threadKey: String? = null,
        threadTitle: String? = null,
        asgId: String? = null,
        senderName: String? = null,
        silentUpdate: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        createChannels(context)
        val channelId = resolveChannelId(channelKey)
        val effectiveTag = tag?.takeIf { it.isNotBlank() } ?: ("msg_" + idGenerator.incrementAndGet())
        val notifId = effectiveTag.hashCode()

        val prefs = AppPreferences(context)
        if (!silentUpdate) {
            prefs.badgeCount = prefs.badgeCount + 1
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!navType.isNullOrBlank()) putExtra(EXTRA_NAV_TYPE, navType)
            if (!threadKey.isNullOrBlank()) putExtra(EXTRA_THREAD_KEY, threadKey)
            if (!threadTitle.isNullOrBlank()) putExtra(EXTRA_THREAD_TITLE, threadTitle)
            if (!asgId.isNullOrBlank()) putExtra(EXTRA_ASG_ID, asgId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIcon = BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        val subText = when (channelId) {
            CHANNEL_MESSAGES -> "الرسائل والمحادثات"
            CHANNEL_ASSIGNMENTS -> "الواجبات والمسابقات"
            CHANNEL_DAILY_RECORDS -> "التسجيل اليومي"
            else -> "الرضوان"
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_markaz)
            .setLargeIcon(largeIcon)
            .setColor(BRAND_EMERALD)
            .setSubText(subText)
            .setContentTitle(title.ifBlank { "الرضوان" })
            .setContentText(body)
            .setNumber(prefs.badgeCount.coerceAtLeast(1))
            .setSilent(silentUpdate)
            .setGroup(channelId)
            .setCategory(
                if (channelId == CHANNEL_MESSAGES) NotificationCompat.CATEGORY_MESSAGE
                else NotificationCompat.CATEGORY_EVENT
            )
            .setPriority(
                if (channelId == CHANNEL_MESSAGES || channelId == CHANNEL_ASSIGNMENTS || channelId == CHANNEL_DAILY_RECORDS) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                }
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (channelId == CHANNEL_MESSAGES && !threadKey.isNullOrBlank()) {
            val history = if (silentUpdate) {
                // Already appended via appendLocalReplyToHistory
                val sp = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
                val arr = try { JSONArray(sp.getString(effectiveTag, "[]") ?: "[]") } catch (_: Throwable) { JSONArray() }
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { Triple(it.optString("s"), it.optString("t"), it.optLong("ts")) }
                }
            } else {
                pushHistoryItem(context, effectiveTag, senderName?.ifBlank { title } ?: title, body)
            }

            val me = Person.Builder().setName("أنت").build()
            val style = NotificationCompat.MessagingStyle(me)
                .setConversationTitle(threadTitle?.takeIf { it.isNotBlank() } ?: title)
                .setGroupConversation(threadKey.startsWith("g:"))
            history.forEach { (s, t, ts) ->
                val p = if (s == "أنت") me else Person.Builder().setName(s.ifBlank { "مستخدم" }).build()
                style.addMessage(t, ts, p)
            }
            builder.setStyle(style)

            // Quick Reply action
            val remoteInput = RemoteInput.Builder(NotificationActionReceiver.KEY_TEXT_REPLY)
                .setLabel("اكتب ردك هنا...")
                .build()
            val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_QUICK_REPLY
                putExtra(NotificationActionReceiver.EXTRA_THREAD_KEY, threadKey)
                putExtra(NotificationActionReceiver.EXTRA_THREAD_TITLE, threadTitle ?: title)
                putExtra(NotificationActionReceiver.EXTRA_TAG, effectiveTag)
            }
            val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPi = PendingIntent.getBroadcast(context, notifId + 1, replyIntent, replyFlags)
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_stat_markaz, "رد", replyPi)
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(true)
                    .build()
            )

            // Mark As Read action
            val readIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_MARK_READ
                putExtra(NotificationActionReceiver.EXTRA_THREAD_KEY, threadKey)
                putExtra(NotificationActionReceiver.EXTRA_TAG, effectiveTag)
            }
            val readPi = PendingIntent.getBroadcast(
                context,
                notifId + 2,
                readIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_stat_markaz, "تحديد كمقروء", readPi).build()
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }
}
