package com.lumenscan.app

import android.app.Application
import com.lumenscan.app.utils.CrashLogger

class LumenScanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
    }
}
