package com.visioncore.app

import android.app.Application
import com.google.firebase.FirebaseApp

class VisionCoreApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        }
    }
}
