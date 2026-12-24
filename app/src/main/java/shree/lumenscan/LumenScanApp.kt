package shree.lumenscan

import android.app.Application
import shree.lumenscan.utils.CrashLogger

class LumenScanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
    }
}
