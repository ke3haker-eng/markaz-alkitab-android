package com.markazalkitab.app

import com.markazalkitab.app.notifications.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationHelperTest {

    @Test
    fun resolvesNotificationChannelsCorrectly() {
        assertEquals(NotificationHelper.CHANNEL_MESSAGES, NotificationHelper.resolveChannelId("messages"))
        assertEquals(NotificationHelper.CHANNEL_MESSAGES, NotificationHelper.resolveChannelId("chat"))
        assertEquals(NotificationHelper.CHANNEL_ASSIGNMENTS, NotificationHelper.resolveChannelId("assignments"))
        assertEquals(NotificationHelper.CHANNEL_ASSIGNMENTS, NotificationHelper.resolveChannelId("competition"))
        assertEquals(NotificationHelper.CHANNEL_DAILY_RECORDS, NotificationHelper.resolveChannelId("daily_records"))
        assertEquals(NotificationHelper.CHANNEL_DAILY_RECORDS, NotificationHelper.resolveChannelId("attendance"))
        assertEquals(NotificationHelper.CHANNEL_GENERAL, NotificationHelper.resolveChannelId("unknown"))
        assertEquals(NotificationHelper.CHANNEL_GENERAL, NotificationHelper.resolveChannelId(null))
    }
}
