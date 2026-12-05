package com.example.automations.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.automations.data.repository.AutomationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.i(TAG, "Device rebooted or app updated. Restoring enabled geofences and alarms...")
            val pendingResult = goAsync()
            val repository = AutomationRepository.getInstance(context.applicationContext)

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    repository.reRegisterAllEnabledGeofences()
                    repository.reScheduleAllEnabledTimeAlarms()
                    Log.i(TAG, "All active geofences and time alarms successfully restored.")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to restore geofences/alarms after boot", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}
