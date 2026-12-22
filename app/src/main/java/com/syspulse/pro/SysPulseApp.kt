package com.syspulse.pro

import android.app.Application
import com.syspulse.pro.core.SettingsStore
import com.syspulse.pro.telemetry.ShizukuManager
import com.syspulse.pro.telemetry.TelemetryProvider

class SysPulseApp : Application() {

    lateinit var settings: SettingsStore
        private set

    lateinit var telemetry: TelemetryProvider
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        telemetry = TelemetryProvider(this)
        ShizukuManager.init()
        telemetry.start()
    }
}
