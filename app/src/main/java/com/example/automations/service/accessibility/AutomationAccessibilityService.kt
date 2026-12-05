package com.example.automations.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AutomationAccessibilityService : AccessibilityService() {

    private var dynamicReceiver: BroadcastReceiver? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "AutomationAccessibilityService connected")
        registerDynamicReceivers()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            val previousPkg = currentForegroundPackage
            val appContext = applicationContext
            val engine = AutomationEngine.getInstance(appContext)

            if (previousPkg != null && previousPkg != pkg) {
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        engine.handleTrigger(
                            TriggerEvent(
                                type = TriggerType.APP,
                                payload = AppEventPayload(packageName = previousPkg, isForeground = false)
                            )
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Error dispatching app exit trigger for package $previousPkg", e)
                    }
                }
            }

            currentForegroundPackage = pkg

            // Dispatch AppTrigger event
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    engine.handleTrigger(
                        TriggerEvent(
                            type = TriggerType.APP,
                            payload = AppEventPayload(packageName = pkg, isForeground = true)
                        )
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Error dispatching app trigger for package $pkg", e)
                }
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "AutomationAccessibilityService interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterDynamicReceivers()
        if (instance == this) {
            instance = null
        }
        Log.i(TAG, "AutomationAccessibilityService destroyed")
    }

    private fun registerDynamicReceivers() {
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_HEADSET_PLUG)
            }
            dynamicReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val action = intent.action ?: return
                    val state = when (action) {
                        Intent.ACTION_SCREEN_ON -> {
                            isScreenOnState = true
                            DeviceStateType.SCREEN_ON
                        }
                        Intent.ACTION_SCREEN_OFF -> {
                            isScreenOnState = false
                            DeviceStateType.SCREEN_OFF
                        }
                        Intent.ACTION_USER_PRESENT -> DeviceStateType.DEVICE_UNLOCKED
                        Intent.ACTION_HEADSET_PLUG -> {
                            val st = intent.getIntExtra("state", -1)
                            if (st == 1) DeviceStateType.HEADPHONES_PLUGGED else DeviceStateType.HEADPHONES_UNPLUGGED
                        }
                        else -> null
                    } ?: return

                    val engine = AutomationEngine.getInstance(context.applicationContext)
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            engine.handleTrigger(
                                TriggerEvent(
                                    type = TriggerType.DEVICE_STATE,
                                    payload = DeviceStateEventPayload(state)
                                )
                            )
                        } catch (e: Exception) {
                            Log.e(TAG, "Error handling dynamic receiver event: $action", e)
                        }
                    }
                }
            }
            registerReceiver(dynamicReceiver, filter)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register dynamic receivers in AccessibilityService", e)
        }
    }

    private fun unregisterDynamicReceivers() {
        dynamicReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to unregister dynamic receiver", e)
            }
            dynamicReceiver = null
        }
    }

    suspend fun performGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long
    ): Boolean = suspendCancellableCoroutine { continuation ->
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val clampedDuration = durationMs.coerceIn(50L, 5000L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, clampedDuration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                super.onCompleted(gestureDescription)
                if (continuation.isActive) continuation.resume(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                super.onCancelled(gestureDescription)
                if (continuation.isActive) continuation.resume(false)
            }
        }

        val dispatched = dispatchGesture(gesture, callback, null)
        if (!dispatched && continuation.isActive) {
            continuation.resume(false)
        }
    }

    companion object {
        private const val TAG = "AutomationAccessibility"

        @Volatile
        var instance: AutomationAccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        @Volatile
        var isScreenOnState: Boolean? = true
            private set

        fun isServiceRunning(): Boolean = instance != null
    }
}
