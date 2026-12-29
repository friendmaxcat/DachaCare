package com.dachacare.app

import android.app.Application
import android.content.Context
import com.dachacare.app.data.CompanionService
import com.dachacare.app.data.GardenDatabaseHelper
import com.dachacare.app.data.GrokApi
import com.dachacare.app.data.Preferences
import com.dachacare.app.data.RemoteApi
import com.dachacare.app.data.WebSearchRepository

class AppContainer(context: Context) {
    val db: GardenDatabaseHelper = GardenDatabaseHelper(context.applicationContext)
    val prefs: Preferences = Preferences(context.applicationContext, db)
    val searchRepository: WebSearchRepository = WebSearchRepository(context.applicationContext)
    val api: RemoteApi = RemoteApi()
    val grok: GrokApi = GrokApi { prefs.grokKey }
    val companionService: CompanionService = CompanionService(searchRepository, grok)
}

class DachaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Инициализируем встроенную базу при запуске (локально, без сети).
        container.db.writableDatabase
    }
}
