package com.markazalkitab.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.markazalkitab.app.MainActivity
import com.markazalkitab.app.R
import java.util.concurrent.atomic.AtomicInteger

object NotificationHelper {
    const val CHANNEL_MESSAGES = "markaz_messages"
    const val CHANNEL_ASSIGNMENTS = "markaz_assignments"
    const val CHANNEL_DAILY_RECORDS = "markaz_daily_records"
    const val CHANNEL_GENERAL = "markaz_general"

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
            },
            NotificationChannel(
                CHANNEL_ASSIGNMENTS,
                "الواجبات والمسابقات",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات الواجبات الجديدة وتحديثات دوري فرسان القرآن"
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_DAILY_RECORDS,
                "التسجيل اليومي والحضور",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "تنبيهات حفظ ومزامنة الحضور والتسميع اليومي للمعلم والطالب"
            },
            NotificationChannel(
                CHANNEL_GENERAL,
                "تنبيهات عامة",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "إشعارات النظام والتحديثات العامة"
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

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        channelKey: String? = null,
        tag: String? = null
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

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "مركز الكتاب للتحفيظ" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (channelId == CHANNEL_MESSAGES || channelId == CHANNEL_ASSIGNMENTS) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                }
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val notifId = tag?.hashCode() ?: idGenerator.incrementAndGet()
        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }
}
