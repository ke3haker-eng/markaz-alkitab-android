package com.markazalkitab.app.data

import android.content.Context
import android.content.SharedPreferences

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ARABIC("ar", true),
    ENGLISH("en", false);

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ARABIC
    }
}

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, value).apply()

    var language: AppLanguage
        get() = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.ARABIC.code))
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.code).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.key).apply()

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, value).apply()

    var badgeCount: Int
        get() = prefs.getInt(KEY_BADGE_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_BADGE_COUNT, value.coerceAtLeast(0)).apply()

    var userRole: String
        get() = prefs.getString(KEY_USER_ROLE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER_ROLE, value).apply()

    var supabaseUrl: String
        get() = prefs.getString(KEY_SUPABASE_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SUPABASE_URL, value).apply()

    var supabaseKey: String
        get() = prefs.getString(KEY_SUPABASE_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SUPABASE_KEY, value).apply()

    var authToken: String
        get() = prefs.getString(KEY_AUTH_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AUTH_TOKEN, value).apply()

    var fcmToken: String
        get() = prefs.getString(KEY_FCM_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_FCM_TOKEN, value).apply()

    var lastUnreadCount: Int
        get() = prefs.getInt(KEY_LAST_UNREAD, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_UNREAD, value.coerceAtLeast(0)).apply()

    var lastAsgCount: Int
        get() = prefs.getInt(KEY_LAST_ASG, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_ASG, value.coerceAtLeast(0)).apply()

    var statusSummaryTitle: String
        get() = prefs.getString(KEY_SUMMARY_TITLE, "مركز الكتاب للتحفيظ") ?: "مركز الكتاب للتحفيظ"
        set(value) = prefs.edit().putString(KEY_SUMMARY_TITLE, value).apply()

    var statusSummaryBody: String
        get() = prefs.getString(KEY_SUMMARY_BODY, "متصل لاستقبال الرسائل والواجبات") ?: "متصل لاستقبال الرسائل والواجبات"
        set(value) = prefs.edit().putString(KEY_SUMMARY_BODY, value).apply()

    fun clearSession() {
        prefs.edit()
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_USER_ROLE)
            .remove(KEY_SUMMARY_TITLE)
            .remove(KEY_SUMMARY_BODY)
            .putInt(KEY_LAST_UNREAD, 0)
            .putInt(KEY_LAST_ASG, 0)
            .putInt(KEY_BADGE_COUNT, 0)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "markaz_alkitab_prefs"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_BADGE_COUNT = "badge_count"
        private const val KEY_USER_ROLE = "user_role"
        private const val KEY_SUPABASE_URL = "supabase_url"
        private const val KEY_SUPABASE_KEY = "supabase_key"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_FCM_TOKEN = "fcm_token"
        private const val KEY_LAST_UNREAD = "last_unread_count"
        private const val KEY_LAST_ASG = "last_asg_count"
        private const val KEY_SUMMARY_TITLE = "status_summary_title"
        private const val KEY_SUMMARY_BODY = "status_summary_body"
    }
}
