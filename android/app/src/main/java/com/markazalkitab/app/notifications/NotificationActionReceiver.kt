package com.markazalkitab.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.markazalkitab.app.data.AppPreferences
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val threadKey = intent.getStringExtra(EXTRA_THREAD_KEY) ?: return
        val tag = intent.getStringExtra(EXTRA_TAG) ?: ("chat_" + threadKey)
        val threadTitle = intent.getStringExtra(EXTRA_THREAD_TITLE) ?: "المحادثة"

        val pendingResult = goAsync()
        Thread {
            try {
                val prefs = AppPreferences(context)
                if (prefs.authToken.isBlank() || prefs.supabaseUrl.isBlank() || prefs.supabaseKey.isBlank()) {
                    return@Thread
                }

                when (action) {
                    ACTION_QUICK_REPLY -> {
                        val results = RemoteInput.getResultsFromIntent(intent)
                        val replyText = results?.getCharSequence(KEY_TEXT_REPLY)?.toString()?.trim().orEmpty()
                        if (replyText.isNotEmpty()) {
                            val ok = postRpc(
                                prefs.supabaseUrl,
                                prefs.supabaseKey,
                                "chat2_send",
                                JSONObject()
                                    .put("p_token", prefs.authToken)
                                    .put("p_key", threadKey)
                                    .put("p_kind", "text")
                                    .put("p_body", replyText)
                            )
                            if (ok) {
                                NotificationHelper.appendLocalReplyToHistory(context, tag, replyText)
                                NotificationHelper.showNotification(
                                    context = context,
                                    title = threadTitle,
                                    body = "أنت: $replyText",
                                    channelKey = "messages",
                                    tag = tag,
                                    navType = "chat",
                                    threadKey = threadKey,
                                    threadTitle = threadTitle,
                                    senderName = "أنت",
                                    silentUpdate = true
                                )
                            }
                        }
                    }

                    ACTION_MARK_READ -> {
                        postRpc(
                            prefs.supabaseUrl,
                            prefs.supabaseKey,
                            "chat2_get",
                            JSONObject()
                                .put("p_token", prefs.authToken)
                                .put("p_key", threadKey)
                                .put("p_limit", 1)
                        )
                        NotificationHelper.clearThreadNotification(context, tag)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    private fun postRpc(
        supabaseUrl: String,
        supabaseKey: String,
        rpcName: String,
        payload: JSONObject
    ): Boolean {
        val baseUrl = supabaseUrl.trim().trimEnd('/')
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$baseUrl/rest/v1/rpc/$rpcName")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("apikey", supabaseKey)
                setRequestProperty("Authorization", "Bearer $supabaseKey")
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                w.write(payload.toString())
                w.flush()
            }
            conn.responseCode in 200..299
        } catch (_: Throwable) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val ACTION_QUICK_REPLY = "com.markazalkitab.app.ACTION_QUICK_REPLY"
        const val ACTION_MARK_READ = "com.markazalkitab.app.ACTION_MARK_READ"
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val EXTRA_THREAD_KEY = "extra_thread_key"
        const val EXTRA_THREAD_TITLE = "extra_thread_title"
        const val EXTRA_TAG = "extra_tag"
    }
}
