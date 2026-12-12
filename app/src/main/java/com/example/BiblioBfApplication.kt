package com.example

import android.app.Application
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.RemoteApiKeyManager
import com.example.util.AppErrorReporter
import com.example.util.ensureFirebaseApp

class BiblioBfApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppErrorReporter.installUncaughtHandler(this)
        ensureFirebaseApp(this)
        AiEducationalTutor.initAppContext(this)
        RemoteApiKeyManager.prefetchIfNeeded(this)
        AppErrorReporter.flushPendingCrash(this)
    }
}

