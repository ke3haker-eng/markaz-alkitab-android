package com.markazalkitab.app

import android.app.Application
import com.markazalkitab.app.data.AppPreferences
import com.markazalkitab.app.notifications.NotificationHelper
import com.markazalkitab.app.notifications.NotificationMonitorService
import com.markazalkitab.app.notifications.NotificationSyncWorker

class MarkazApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        val prefs = AppPreferences(this)
        if (prefs.notificationsEnabled) {
            NotificationSyncWorker.schedule(this)
            if (prefs.authToken.isNotBlank()) {
                NotificationMonitorService.start(this)
            }
        }
    }
}
