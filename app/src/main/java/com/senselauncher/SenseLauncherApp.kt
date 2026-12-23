package com.senselauncher

import android.app.Application
import com.senselauncher.data.apps.AppRepository
import com.senselauncher.data.db.SenseDatabase
import com.senselauncher.data.prefs.UserPreferencesRepository
import com.senselauncher.intelligence.ContextSignalProvider
import com.senselauncher.intelligence.UsageStatsBootstrapper
import com.senselauncher.intelligence.UsageTracker

class SenseLauncherApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(application: Application) {
    val database: SenseDatabase = SenseDatabase.getInstance(application)
    val preferences: UserPreferencesRepository = UserPreferencesRepository(application)
    val contextSignalProvider: ContextSignalProvider = ContextSignalProvider(application)
    val appRepository: AppRepository = AppRepository(application)
    val usageTracker: UsageTracker = UsageTracker(
        dao = database.usageDao(),
        contextSignalProvider = contextSignalProvider
    )
    val usageStatsBootstrapper: UsageStatsBootstrapper = UsageStatsBootstrapper(
        context = application,
        dao = database.usageDao()
    )
}
