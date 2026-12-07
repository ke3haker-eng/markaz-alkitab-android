package com.markazalkitab.app.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.markazalkitab.app.data.AppPreferences

class MarkazFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FcmTokenManager.registerExistingToken(applicationContext, token)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val prefs = AppPreferences(applicationContext)
        if (!prefs.notificationsEnabled) return

        val data = remoteMessage.data
        val title = remoteMessage.notification?.title
            ?: data["title"]
            ?: "الرضوان"
        val body = remoteMessage.notification?.body
            ?: data["body"]
            ?: ""

        if (body.isBlank() && title.isBlank()) return

        val channel = data["channel"] ?: "messages"
        val tag = data["tag"]

        NotificationHelper.showNotification(
            context = applicationContext,
            title = title,
            body = body,
            channelKey = channel,
            tag = tag
        )
    }
}
