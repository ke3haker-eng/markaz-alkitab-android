package com.markazalkitab.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.markazalkitab.app.data.AppPreferences

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = AppPreferences(context)
            if (prefs.notificationsEnabled && prefs.authToken.isNotBlank() && !FcmTokenManager.isFcmActive(context)) {
                NotificationSyncWorker.schedule(context)
                NotificationMonitorService.start(context)
            }
        }
    }
}
