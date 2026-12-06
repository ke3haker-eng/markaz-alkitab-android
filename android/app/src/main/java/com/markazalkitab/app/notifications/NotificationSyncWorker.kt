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

    override suspend fun doWork(): Result {
        val ok = checkOnce(applicationContext)
        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "markaz_notification_sync"

        suspend fun checkOnce(context: Context): Boolean = withContext(Dispatchers.IO) {
            val prefs = AppPreferences(context)
            if (!prefs.notificationsEnabled) return@withContext true

            val baseUrl = prefs.supabaseUrl.trimEnd('/')
            val apiKey = prefs.supabaseKey
            val token = prefs.authToken
            val role = prefs.userRole

            if (baseUrl.isBlank() || apiKey.isBlank() || token.isBlank() || role == "masool") {
                return@withContext true
            }

            NotificationHelper.createChannels(context)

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
                            "لديك $unread رسالة غير مقروءة من $senders"
                        } else {
                            "لديك $unread رسالة جديدة غير مقروءة"
                        }
                        NotificationHelper.showNotification(
                            context = context,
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
                        var latestTitle = ""
                        if (rows != null) {
                            for (i in 0 until rows.length()) {
                                val item = rows.optJSONObject(i) ?: continue
                                val hasSubmission = !item.isNull("my")
                                val status = item.optString("status", "")
                                if (!hasSubmission && status != "closed") {
                                    pending++
                                    if (latestTitle.isBlank()) {
                                        latestTitle = item.optString("title", "")
                                    }
                                }
                            }
                        }
                        if (pending > prefs.lastAsgCount) {
                            val body = if (latestTitle.isNotBlank()) {
                                "هناك واجب جديد: $latestTitle (الإجمالي: $pending)"
                            } else {
                                "هناك واجب جديد بانتظار التنفيذ ($pending)"
                            }
                            NotificationHelper.showNotification(
                                context = context,
                                title = "واجب جديد",
                                body = body,
                                channelKey = "assignments",
                                tag = "bg_assignments"
                            )
                        }
                        prefs.lastAsgCount = pending
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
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
