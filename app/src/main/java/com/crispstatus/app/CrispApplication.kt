package com.crispstatus.app

import android.app.Application
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter

class CrispApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        AppLog.i("App started, version ${BuildConfig.VERSION_NAME}")
        container = AppContainer(this)
    }
}
