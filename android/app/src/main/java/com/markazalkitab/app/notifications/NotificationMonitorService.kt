package com.markazalkitab.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.markazalkitab.app.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NotificationMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(SERVICE_NOTIFICATION_ID, NotificationHelper.buildServiceNotification(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = AppPreferences(this)
        if (FcmTokenManager.isFcmActive(this) || !prefs.notificationsEnabled || prefs.authToken.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (pollingJob?.isActive != true) {
            pollingJob = serviceScope.launch {
                while (isActive) {
                    NotificationSyncWorker.checkOnce(applicationContext)
                    delay(POLL_INTERVAL_MS)
                }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val prefs = AppPreferences(this)
        if (prefs.notificationsEnabled && prefs.authToken.isNotBlank()) {
            val restartIntent = Intent(applicationContext, NotificationMonitorService::class.java)
            val pendingIntent = PendingIntent.getService(
                applicationContext,
                2002,
                restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 2000L,
                pendingIntent
            )
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val SERVICE_NOTIFICATION_ID = 9001
        private const val POLL_INTERVAL_MS = 5_000L

        fun start(context: Context) {
            if (FcmTokenManager.isFcmActive(context)) {
                stop(context)
                return
            }
            val prefs = AppPreferences(context)
            if (!prefs.notificationsEnabled || prefs.authToken.isBlank()) return
            val intent = Intent(context, NotificationMonitorService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, NotificationMonitorService::class.java))
            } catch (_: Exception) {}
        }
    }
}
