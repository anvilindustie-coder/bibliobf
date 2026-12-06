package com.example

import android.app.Application
import com.example.data.ai.AiEducationalTutor
import com.example.util.configureAppCheck
import com.example.util.ensureFirebaseApp

class BiblioBfApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ensureFirebaseApp(this)
        configureAppCheck(this, null)
        AiEducationalTutor.initAppContext(this)
    }
}
