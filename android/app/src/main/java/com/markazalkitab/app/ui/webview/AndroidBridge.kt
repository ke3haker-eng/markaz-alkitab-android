package com.markazalkitab.app.ui.webview

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.widget.Toast
import com.markazalkitab.app.data.AppPreferences
import com.markazalkitab.app.notifications.NotificationHelper
import com.markazalkitab.app.notifications.NotificationMonitorService
import com.markazalkitab.app.notifications.NotificationSyncWorker
import com.markazalkitab.app.utils.FileHelper
import com.markazalkitab.app.utils.PermissionHelper

class AndroidBridge(
    private val context: Context,
    private val prefs: AppPreferences,
    private val onRequestNotificationPermission: () -> Unit,
    private val onOpenNativeSettings: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun openNativeSettings() {
        mainHandler.post {
            onOpenNativeSettings()
        }
    }

    @JavascriptInterface
    fun updateStatusSummary(title: String?, body: String?) {
        if (!title.isNullOrBlank()) prefs.statusSummaryTitle = title.trim()
        if (!body.isNullOrBlank()) prefs.statusSummaryBody = body.trim()
        mainHandler.post {
            NotificationHelper.refreshServiceNotification(context)
        }
    }

    @JavascriptInterface
    fun syncAuthSession(
        supabaseUrl: String?,
        supabaseKey: String?,
        authToken: String?,
        userRole: String?
    ) {
        if (!supabaseUrl.isNullOrBlank()) prefs.supabaseUrl = supabaseUrl.trim()
        if (!supabaseKey.isNullOrBlank()) prefs.supabaseKey = supabaseKey.trim()
        if (!authToken.isNullOrBlank()) {
            prefs.authToken = authToken.trim()
            prefs.userRole = (userRole ?: "").trim()
            if (prefs.notificationsEnabled) {
                NotificationSyncWorker.schedule(context)
                mainHandler.post { NotificationMonitorService.start(context) }
            }
        }
    }

    @JavascriptInterface
    fun clearAuthSession() {
        prefs.clearSession()
        mainHandler.post { NotificationMonitorService.stop(context) }
    }

    @JavascriptInterface
    fun updateNotifiedCounts(chatUnread: Int, asgPending: Int) {
        prefs.lastUnreadCount = chatUnread
        prefs.lastAsgCount = asgPending
    }

    @JavascriptInterface
    fun showNotification(title: String?, body: String?, channel: String?, tag: String?) {
        if (!prefs.notificationsEnabled) return
        mainHandler.post {
            NotificationHelper.showNotification(
                context = context,
                title = title ?: "مركز الكتاب للتحفيظ",
                body = body ?: "",
                channelKey = channel,
                tag = tag
            )
        }
    }

    @JavascriptInterface
    fun hasNotificationPermission(): Boolean {
        return PermissionHelper.hasNotificationPermission(context)
    }

    @JavascriptInterface
    fun requestNotificationPermission() {
        mainHandler.post {
            onRequestNotificationPermission()
        }
    }

    @JavascriptInterface
    fun updateBadgeCount(count: Int) {
        prefs.badgeCount = count
    }

    @JavascriptInterface
    fun shareText(title: String?, text: String?, url: String?) {
        mainHandler.post {
            FileHelper.shareText(context, title, text, url)
        }
    }

    @JavascriptInterface
    fun saveAndShareBase64(
        base64Data: String,
        fileName: String,
        mimeType: String?,
        shareImmediately: Boolean
    ) {
        mainHandler.post {
            val savedFile = FileHelper.saveBase64File(context, base64Data, fileName, mimeType)
            if (savedFile != null) {
                Toast.makeText(
                    context,
                    "تم حفظ الملف في التنزيلات: ${savedFile.name}",
                    Toast.LENGTH_SHORT
                ).show()
                NotificationHelper.showNotification(
                    context = context,
                    title = "تم حفظ الملف",
                    body = savedFile.name,
                    channelKey = "general",
                    tag = "file_saved"
                )
                if (shareImmediately) {
                    FileHelper.shareFile(context, savedFile, mimeType)
                }
            } else {
                Toast.makeText(context, "تعذر حفظ الملف", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JavascriptInterface
    fun copyToClipboard(text: String?) {
        if (text.isNullOrEmpty()) return
        mainHandler.post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("MarkazAlKitab", text))
        }
    }
}
