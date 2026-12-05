package com.example.automations.service.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.os.Build
import android.util.Log
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import com.example.automations.domain.model.WifiEventPayload
import com.example.automations.util.WifiHelper
import com.example.automations.util.WifiNetworkTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WifiNetworkMonitor {
    private const val TAG = "WifiNetworkMonitor"

    @Volatile
    private var isRegistered = false

    @Volatile
    private var lastDispatchedState: Boolean? = null

    @Volatile
    private var lastDispatchedSsid: String? = null

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    fun startMonitoring(context: Context) {
        if (isRegistered) return
        synchronized(this) {
            if (isRegistered) return
            val appContext = context.applicationContext
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm == null) {
                Log.w(TAG, "ConnectivityManager not available")
                return
            }

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    super.onAvailable(network)
                    Log.d(TAG, "Wi-Fi network became available: $network")
                    handleConnection(appContext, null)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    super.onCapabilitiesChanged(network, networkCapabilities)
                    if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        var ssid: String? = null
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val wifiInfo = networkCapabilities.transportInfo as? WifiInfo
                            ssid = WifiHelper.normalizeSsid(wifiInfo?.ssid)
                        }
                        if (ssid == null) {
                            ssid = WifiHelper.getCurrentWifiSsid(appContext)
                        }
                        Log.d(TAG, "Wi-Fi capabilities changed: ssid='$ssid'")
                        handleConnection(appContext, ssid)
                    }
                }

                override fun onLost(network: Network) {
                    super.onLost(network)
                    Log.i(TAG, "Wi-Fi network lost: $network")
                    handleDisconnection(appContext)
                }
            }

            try {
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                cm.registerNetworkCallback(request, callback)
                networkCallback = callback
                isRegistered = true
                Log.i(TAG, "Wi-Fi NetworkCallback registered successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to register Wi-Fi NetworkCallback", e)
            }
        }
    }

    private fun handleConnection(appContext: Context, resolvedSsid: String?) {
        val ssid = resolvedSsid ?: WifiHelper.getCurrentWifiSsid(appContext)
        if (ssid != null) {
            WifiNetworkTracker.recordConnected(appContext, ssid)
        }

        // Avoid repeated duplicate dispatch for identical state and ssid
        if (lastDispatchedState == true && lastDispatchedSsid == ssid && ssid != null) {
            return
        }

        lastDispatchedState = true
        lastDispatchedSsid = ssid

        Log.i(TAG, "Dispatching Wi-Fi connected event: ssid='$ssid'")
        val event = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = ssid, isConnected = true)
        )
        dispatchToEngine(appContext, event)
    }

    private fun handleDisconnection(appContext: Context) {
        val lastSsid = WifiNetworkTracker.getLastConnectedSsid(appContext)
        WifiNetworkTracker.clear(appContext)

        if (lastDispatchedState == false) {
            return
        }

        lastDispatchedState = false
        lastDispatchedSsid = null

        Log.i(TAG, "Dispatching Wi-Fi disconnected event: lastSsid='$lastSsid'")
        val event = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = lastSsid, isConnected = false)
        )
        dispatchToEngine(appContext, event)
    }

    private fun dispatchToEngine(appContext: Context, event: TriggerEvent) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val engine = AutomationEngine.getInstance(appContext)
                engine.handleTrigger(event)
            } catch (e: Exception) {
                Log.e(TAG, "Error handling Wi-Fi event in AutomationEngine", e)
            }
        }
    }

    fun stopMonitoring(context: Context) {
        synchronized(this) {
            if (!isRegistered) return
            val appContext = context.applicationContext
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            networkCallback?.let {
                try {
                    cm?.unregisterNetworkCallback(it)
                } catch (e: Exception) {
                    Log.w(TAG, "Error unregistering Wi-Fi callback", e)
                }
            }
            networkCallback = null
            isRegistered = false
            Log.i(TAG, "Wi-Fi NetworkCallback unregistered")
        }
    }
}
