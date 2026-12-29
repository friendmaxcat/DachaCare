package com.dachacare.app.data

import android.content.Context
import com.dachacare.app.BuildConfig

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

    var grokKey: String
        get() = if (prefs.contains(KEY_GROK_KEY)) {
            prefs.getString(KEY_GROK_KEY, "") ?: ""
        } else {
            BuildConfig.GROK_API_KEY
        }
        set(value) {
            prefs.edit().putString(KEY_GROK_KEY, value).apply()
        }

    var plotWidth: Float
        get() = prefs.getFloat(KEY_PLOT_WIDTH, 16f)
        set(value) { prefs.edit().putFloat(KEY_PLOT_WIDTH, value).apply() }

    var plotHeight: Float
        get() = prefs.getFloat(KEY_PLOT_HEIGHT, 12f)
        set(value) { prefs.edit().putFloat(KEY_PLOT_HEIGHT, value).apply() }

    companion object {
        private const val KEY_REGION = "region"
        private const val KEY_USER_ID = "current_user_id"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_GROK_KEY = "grok_key"
        private const val KEY_PLOT_WIDTH = "plot_width_m"
        private const val KEY_PLOT_HEIGHT = "plot_height_m"
    }
}
