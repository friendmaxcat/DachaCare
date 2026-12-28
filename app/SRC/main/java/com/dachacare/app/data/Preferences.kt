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

    companion object {
        private const val KEY_REGION = "region"
    }
}
