package com.callthread.app

import android.app.Application
import android.content.Context
import com.callthread.app.data.AppDatabase
import com.callthread.app.data.Prefs
import com.callthread.app.data.Repository
import com.callthread.app.security.AppLock
import com.callthread.app.work.Notifier
import com.callthread.app.work.Workers

/** Process-wide object graph (a small manual DI container), shared by UI, workers and the share-sheet entry point. */
class AppGraph private constructor(val app: Context) {
    val prefs: Prefs by lazy { Prefs(app) }
    val db: AppDatabase by lazy { AppDatabase.build(app) }
    val repo: Repository by lazy { Repository(app, db, prefs) }

    companion object {
        @Volatile private var instance: AppGraph? = null
        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: AppGraph(context.applicationContext).also { instance = it }
        }
    }
}

class CallThreadApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLock.registerScreenOffWatcher(this)
        Notifier.ensureChannels(this)
        Workers.schedule(this)
    }
}
