package com.markazalkitab.app.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.markazalkitab.app.data.AppPreferences
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object FcmTokenManager {

    fun isFcmActive(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    fun syncTokenWithSupabase(context: Context) {
        if (!isFcmActive(context)) return
        val prefs = AppPreferences(context)
        if (prefs.authToken.isBlank() || prefs.supabaseUrl.isBlank() || prefs.supabaseKey.isBlank()) {
            return
        }
        try {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    prefs.fcmToken = token
                    postRpc(
                        supabaseUrl = prefs.supabaseUrl,
                        supabaseKey = prefs.supabaseKey,
                        rpcName = "app_fcm_register",
                        payload = JSONObject()
                            .put("p_token", prefs.authToken)
                            .put("p_fcm_token", token)
                            .put("p_platform", "android")
                    )
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun registerExistingToken(context: Context, fcmToken: String) {
        if (fcmToken.isBlank()) return
        val prefs = AppPreferences(context)
        prefs.fcmToken = fcmToken
        if (prefs.authToken.isBlank() || prefs.supabaseUrl.isBlank() || prefs.supabaseKey.isBlank()) {
            return
        }
        postRpc(
            supabaseUrl = prefs.supabaseUrl,
            supabaseKey = prefs.supabaseKey,
            rpcName = "app_fcm_register",
            payload = JSONObject()
                .put("p_token", prefs.authToken)
                .put("p_fcm_token", fcmToken)
                .put("p_platform", "android")
        )
    }

    fun unregisterFromSupabase(context: Context) {
        val prefs = AppPreferences(context)
        val fcmToken = prefs.fcmToken
        if (fcmToken.isBlank() || prefs.supabaseUrl.isBlank() || prefs.supabaseKey.isBlank()) {
            return
        }
        postRpc(
            supabaseUrl = prefs.supabaseUrl,
            supabaseKey = prefs.supabaseKey,
            rpcName = "app_fcm_unregister",
            payload = JSONObject().put("p_fcm_token", fcmToken)
        )
    }

    private fun postRpc(
        supabaseUrl: String,
        supabaseKey: String,
        rpcName: String,
        payload: JSONObject
    ) {
        Thread {
            val baseUrl = supabaseUrl.trim().trimEnd('/')
            var conn: HttpURLConnection? = null
            try {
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
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }
                conn.responseCode
            } catch (_: Throwable) {
            } finally {
                conn?.disconnect()
            }
        }.start()
    }
}
