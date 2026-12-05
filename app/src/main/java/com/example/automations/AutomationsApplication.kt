package com.example.automations

import android.app.Application
import com.example.automations.service.system.WifiNetworkMonitor
import org.maplibre.android.MapLibre

class AutomationsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        WifiNetworkMonitor.startMonitoring(this)
    }
}
