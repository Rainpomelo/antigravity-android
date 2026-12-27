package com.antigravity.mobile

import android.app.Application
import com.antigravity.mobile.core.DiagnosticsHelper

class AgyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticsHelper.installCrashHandler(this)
    }
}
