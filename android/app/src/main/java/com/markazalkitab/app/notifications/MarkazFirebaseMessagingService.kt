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
        val title = data["title"]
            ?: remoteMessage.notification?.title
            ?: "الرضوان"
        val body = data["body"]
            ?: remoteMessage.notification?.body
            ?: ""

        if (body.isBlank() && title.isBlank()) return

        NotificationHelper.showNotification(
            context = applicationContext,
            title = title,
            body = body,
            channelKey = data["channel"] ?: "messages",
            tag = data["tag"],
            navType = data["nav_type"],
            threadKey = data["thread_key"],
            threadTitle = data["thread_title"],
            asgId = data["asg_id"],
            senderName = data["sender_name"]
        )
    }
}
