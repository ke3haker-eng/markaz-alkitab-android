package com.markazalkitab.app.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.markazalkitab.app.data.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class NotificationSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = AppPreferences(applicationContext)
        if (!prefs.notificationsEnabled) return@withContext Result.success()

        val baseUrl = prefs.supabaseUrl.trimEnd('/')
        val apiKey = prefs.supabaseKey
        val token = prefs.authToken
        val role = prefs.userRole

        if (baseUrl.isBlank() || apiKey.isBlank() || token.isBlank() || role == "masool") {
            return@withContext Result.success()
        }

        NotificationHelper.createChannels(applicationContext)

        try {
            // 1. Check unread messages via chat2_unread RPC
            val chatResp = callRpc(baseUrl, apiKey, "chat2_unread", token)
            if (chatResp != null && chatResp.optBoolean("ok", true)) {
                val unread = chatResp.optInt("unread", 0)
                if (unread > prefs.lastUnreadCount) {
                    val sendersArr: JSONArray? = chatResp.optJSONArray("senders")
                    val senders = buildList {
                        if (sendersArr != null) {
                            for (i in 0 until minOf(2, sendersArr.length())) {
                                val s = sendersArr.optString(i)
                                if (s.isNotBlank()) add(s)
                            }
                        }
                    }.joinToString("، ")

                    val body = if (senders.isNotBlank()) {
                        "لديك $unread رسالة جديدة من $senders"
                    } else {
                        "لديك $unread رسالة جديدة غير مقروءة"
                    }
                    NotificationHelper.showNotification(
                        context = applicationContext,
                        title = "رسالة جديدة",
                        body = body,
                        channelKey = "messages",
                        tag = "bg_messages"
                    )
                }
                prefs.lastUnreadCount = unread
            }

            // 2. For students, check pending assignments via asg_list RPC
            if (role == "student") {
                val asgResp = callRpc(baseUrl, apiKey, "asg_list", token)
                if (asgResp != null && asgResp.optBoolean("ok", true)) {
                    val rows = asgResp.optJSONArray("rows")
                    var pending = 0
                    if (rows != null) {
                        for (i in 0 until rows.length()) {
                            val item = rows.optJSONObject(i) ?: continue
                            val submitted = item.optBoolean("my", false)
                            val status = item.optString("status", "")
                            if (!submitted && status != "closed") {
                                pending++
                            }
                        }
                    }
                    if (pending > prefs.lastAsgCount) {
                        NotificationHelper.showNotification(
                            context = applicationContext,
                            title = "الواجبات والمسابقات",
                            body = "لديك $pending واجب/مهمة بانتظار التنفيذ",
                            channelKey = "assignments",
                            tag = "bg_assignments"
                        )
                    }
                    prefs.lastAsgCount = pending
                }
            }
        } catch (_: Exception) {
            return@withContext Result.retry()
        }

        Result.success()
    }

    private fun callRpc(
        baseUrl: String,
        apiKey: String,
        fnName: String,
        token: String
    ): JSONObject? {
        val url = URL("$baseUrl/rest/v1/rpc/$fnName")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
        }

        return try {
            val payload = JSONObject().put("p_token", token).toString()
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }
            if (conn.responseCode in 200..299) {
                val text = BufferedReader(conn.inputStream.reader(Charsets.UTF_8)).use { it.readText() }
                JSONObject(text)
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val WORK_NAME = "markaz_notification_sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<NotificationSyncWorker>(
                15,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
