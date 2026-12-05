package com.example.automations.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.automations.data.repository.AutomationRepository
import com.example.automations.util.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PermissionUiState(
    val hasFineLocation: Boolean = false,
    val hasCoarseLocation: Boolean = false,
    val hasBackgroundLocation: Boolean = false,
    val hasDndAccess: Boolean = false,
    val hasPostNotifications: Boolean = false,
    val hasAccessibilityService: Boolean = false,
    val hasNotificationListenerAccess: Boolean = false,
    val hasCallPhone: Boolean = false,
    val hasSendSms: Boolean = false,
    val canScheduleExactAlarms: Boolean = false,
    val isReRegistering: Boolean = false,
    val message: String? = null
)

class PermissionViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AutomationRepository.getInstance(application)

    private val _uiState = MutableStateFlow(PermissionUiState())
    val uiState: StateFlow<PermissionUiState> = _uiState.asStateFlow()

    init {
        checkPermissions()
    }

    fun checkPermissions() {
        val context = getApplication<Application>()
        _uiState.value = _uiState.value.copy(
            hasFineLocation = PermissionHelper.hasFineLocation(context),
            hasCoarseLocation = PermissionHelper.hasCoarseLocation(context),
            hasBackgroundLocation = PermissionHelper.hasBackgroundLocation(context),
            hasDndAccess = PermissionHelper.hasNotificationPolicyAccess(context),
            hasPostNotifications = PermissionHelper.hasPostNotifications(context),
            hasAccessibilityService = PermissionHelper.hasAccessibilityService(context),
            hasNotificationListenerAccess = PermissionHelper.hasNotificationListenerAccess(context),
            hasCallPhone = PermissionHelper.hasCallPhone(context),
            hasSendSms = PermissionHelper.hasSendSms(context),
            canScheduleExactAlarms = PermissionHelper.canScheduleExactAlarms(context)
        )
    }

    fun reRegisterAllGeofences() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isReRegistering = true, message = null)
            try {
                repository.reRegisterAllEnabledGeofences()
                _uiState.value = _uiState.value.copy(
                    isReRegistering = false,
                    message = "Active geofences refreshed and re-registered successfully."
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isReRegistering = false,
                    message = "Failed to re-register geofences: ${e.message}"
                )
            }
        }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }
}
