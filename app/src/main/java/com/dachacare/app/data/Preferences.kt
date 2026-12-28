package com.dachacare.app.data

import android.content.Context

class Preferences(context: Context, private val db: GardenDatabaseHelper) {
    private val prefs = context.applicationContext.getSharedPreferences("dacha_prefs", Context.MODE_PRIVATE)

    var region: String
        get() = prefs.getString(KEY_REGION, "") ?: db.getSetting(KEY_REGION, "")
        set(value) {
            prefs.edit().putString(KEY_REGION, value).apply()
            db.putSetting(KEY_REGION, value)
        }

    var currentUserId: Long
        get() = prefs.getLong(KEY_USER_ID, 0L)
        set(value) {
            prefs.edit().putLong(KEY_USER_ID, value).apply()
        }

    var authToken: String
        get() = prefs.getString(KEY_AUTH_TOKEN, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_AUTH_TOKEN, value).apply()
        }

    companion object {
        private const val KEY_REGION = "region"
        private const val KEY_USER_ID = "current_user_id"
        private const val KEY_AUTH_TOKEN = "auth_token"
    }
}
