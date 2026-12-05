package com.example.automations.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.automations.domain.model.AlarmClockSubType
import com.example.automations.domain.model.CallSubType
import com.example.automations.domain.model.DeviceStateType
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GestureType
import com.example.automations.domain.model.GlobalActionType
import com.example.automations.domain.model.LocationActionType
import com.example.automations.domain.model.MessageAppType
import com.example.automations.domain.model.SmsSubType
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundPlayType
import com.example.automations.domain.model.TriggerType
import com.example.automations.domain.model.VolumeStreamType
import com.example.automations.ui.component.*
import com.example.automations.ui.theme.*
import com.example.automations.ui.viewmodel.CreateEditViewModel
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateEditAutomationScreen(
    viewModel: CreateEditViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToMap: (Double, Double, Float, String, String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    Scaffold(
        topBar = {
            val stepSubtitle = when (uiState.currentStep) {
                1 -> "Step 1: Choose When"
                2 -> "Step 2: Configure Details"
                3 -> "Step 3: What To Do"
                4 -> "Step 4: Conditions (Optional)"
                else -> "Step 5: Review & Save"
            }
            HudTopBar(
                title = if (uiState.isEditMode) "Edit Automation" else "Create Automation",
                subtitle = stepSubtitle,
                onBackClick = {
                    if (uiState.currentStep > 1) {
                        viewModel.previousStep()
                    } else {
                        onNavigateBack()
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Back / Cancel
                    OutlinedButton(
                        onClick = {
                            if (uiState.currentStep > 1) {
                                viewModel.previousStep()
                            } else {
                                onNavigateBack()
                            }
                        },
                        shape = ShapeSmall,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text(if (uiState.currentStep == 1) "Cancel" else "Back")
                    }

                    // Next / Save
                    if (uiState.currentStep < 5) {
                        HudActionButton(
                            text = "Next",
                            onClick = { viewModel.nextStep() },
                            icon = Icons.AutoMirrored.Filled.ArrowForward,
                            modifier = Modifier.weight(1.4f)
                        )
                    } else {
                        HudActionButton(
                            text = if (uiState.isEditMode) "Save Changes" else "Save Automation",
                            onClick = { viewModel.saveAutomation() },
                            icon = Icons.Default.Check,
                            enabled = !uiState.isSaving,
                            isLoading = uiState.isSaving,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                }
            }
        }
    ) { padding ->
        HudBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
            // Step Indicator Header
            StepProgressIndicator(
                currentStep = uiState.currentStep,
                stepLabels = listOf("When", "Configure", "Then do", "Only if", "Save"),
                onStepClick = { step -> viewModel.goToStep(step) }
            )

            // Content Area
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Error banner
                if (uiState.errorMessage != null) {
                    InfoBanner(
                        message = uiState.errorMessage!!,
                        variant = BannerVariant.Error,
                        onDismiss = { viewModel.clearError() }
                    )
                }

                when (uiState.currentStep) {
                    1 -> Step1ChooseTrigger(viewModel = viewModel, uiState = uiState)
                    2 -> Step2ConfigureTrigger(
                        viewModel = viewModel,
                        uiState = uiState,
                        onNavigateToMap = onNavigateToMap
                    )
                    3 -> Step3ConfigureActions(viewModel = viewModel, uiState = uiState)
                    4 -> Step4ConfigureConditions(viewModel = viewModel, uiState = uiState)
                    5 -> Step5ReviewAndSave(viewModel = viewModel, uiState = uiState)
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// STEP 1: Choose When
// ═══════════════════════════════════════════════════════════════

@Composable
private fun Step1ChooseTrigger(
    viewModel: CreateEditViewModel,
    uiState: com.example.automations.ui.viewmodel.CreateEditUiState
) {
    Text(
        text = "When should this happen?",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Select what event starts your automation.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TriggerSelectionCard(
            title = "Location",
            subtitle = "When I arrive at or leave a place",
            icon = Icons.Default.LocationOn,
            isSelected = uiState.selectedTriggerType == TriggerType.GEOFENCE,
            onClick = { viewModel.setTriggerType(TriggerType.GEOFENCE) }
        )

        TriggerSelectionCard(
            title = "Time or Schedule",
            subtitle = "At a specific time or on recurring days",
            icon = Icons.Default.Schedule,
            isSelected = uiState.selectedTriggerType == TriggerType.TIME,
            onClick = { viewModel.setTriggerType(TriggerType.TIME) }
        )

        TriggerSelectionCard(
            title = "Wi-Fi Connection",
            subtitle = "When connecting to or disconnecting from Wi-Fi",
            icon = Icons.Default.Wifi,
            isSelected = uiState.selectedTriggerType == TriggerType.WIFI,
            onClick = { viewModel.setTriggerType(TriggerType.WIFI) }
        )

        TriggerSelectionCard(
            title = "Bluetooth Device",
            subtitle = "When connecting to a car, headphones, or speaker",
            icon = Icons.Default.Bluetooth,
            isSelected = uiState.selectedTriggerType == TriggerType.BLUETOOTH,
            onClick = { viewModel.setTriggerType(TriggerType.BLUETOOTH) }
        )

        TriggerSelectionCard(
            title = "Battery & Power",
            subtitle = "When charger is plugged in or unplugged",
            icon = Icons.Default.BatteryChargingFull,
            isSelected = uiState.selectedTriggerType == TriggerType.BATTERY,
            onClick = { viewModel.setTriggerType(TriggerType.BATTERY) }
        )

        TriggerSelectionCard(
            title = "Phone State",
            subtitle = "Screen on/off, unlocked, headphones, airplane mode",
            icon = Icons.Default.Smartphone,
            isSelected = uiState.selectedTriggerType == TriggerType.DEVICE_STATE,
            onClick = { viewModel.setTriggerType(TriggerType.DEVICE_STATE) }
        )

        TriggerSelectionCard(
            title = "Incoming Notification",
            subtitle = "When a notification arrives from a specific app or with keywords",
            icon = Icons.Default.NotificationsActive,
            isSelected = uiState.selectedTriggerType == TriggerType.NOTIFICATION,
            onClick = { viewModel.setTriggerType(TriggerType.NOTIFICATION) }
        )
    }
}

@Composable
private fun TriggerSelectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    SelectableOptionCard(
        title = title,
        subtitle = subtitle,
        icon = icon,
        isSelected = isSelected,
        onClick = onClick
    )
}

// ═══════════════════════════════════════════════════════════════
// STEP 2: Configure Details
// ═══════════════════════════════════════════════════════════════

@Composable
private fun Step2ConfigureTrigger(
    viewModel: CreateEditViewModel,
    uiState: com.example.automations.ui.viewmodel.CreateEditUiState,
    onNavigateToMap: (Double, Double, Float, String, String) -> Unit
) {
    Text(
        text = "Configure Trigger",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )

    when (uiState.selectedTriggerType) {
        TriggerType.GEOFENCE -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "1. Choose Location & Radius",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Coordinates: ${String.format(Locale.US, "%.4f", uiState.latitude)}, ${String.format(Locale.US, "%.4f", uiState.longitude)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Radius: ${uiState.radiusMeters.toInt()} meters",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                onNavigateToMap(
                                    uiState.latitude,
                                    uiState.longitude,
                                    uiState.radiusMeters,
                                    uiState.transitionType.name,
                                    uiState.radiusPreset
                                )
                            },
                            shape = ShapeSmall
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Open Map")
                            }
                        }
                    }

                    SpacedDivider()

                    Text(
                        text = "Radius Presets",
                        style = MaterialTheme.typography.labelLarge
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("100m", "250m", "500m", "1km", "Custom").forEach { preset ->
                            FilterChip(
                                selected = uiState.radiusPreset == preset,
                                onClick = { viewModel.selectRadiusPreset(preset) },
                                label = {
                                    Text(
                                        text = preset,
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }

                    if (uiState.radiusPreset == "Custom") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = "Custom Radius:", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "${uiState.radiusMeters.toInt()} meters",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = uiState.radiusMeters,
                                onValueChange = { viewModel.updateCustomRadius(it) },
                                valueRange = 50f..3000f,
                                steps = 58
                            )
                        }
                    }
                }
            }

            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "2. When does it trigger?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SelectableCard(
                            title = "When I Arrive",
                            subtitle = "Entering region",
                            icon = Icons.AutoMirrored.Filled.Login,
                            isSelected = uiState.transitionType == GeofenceTransitionType.ENTER,
                            onClick = { viewModel.updateTransitionType(GeofenceTransitionType.ENTER) },
                            modifier = Modifier.weight(1f)
                        )

                        SelectableCard(
                            title = "When I Leave",
                            subtitle = "Exiting region",
                            icon = Icons.AutoMirrored.Filled.Logout,
                            isSelected = uiState.transitionType == GeofenceTransitionType.EXIT,
                            onClick = { viewModel.updateTransitionType(GeofenceTransitionType.EXIT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        TriggerType.TIME -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Schedule Time",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextFieldWrapper(
                            value = uiState.timeHour.toString(),
                            onValueChange = { str ->
                                val h = str.toIntOrNull() ?: 0
                                viewModel.updateTime(h.coerceIn(0, 23), uiState.timeMinute)
                            },
                            label = "Hour (0-23)",
                            modifier = Modifier.weight(1f)
                        )

                        OutlinedTextFieldWrapper(
                            value = uiState.timeMinute.toString(),
                            onValueChange = { str ->
                                val m = str.toIntOrNull() ?: 0
                                viewModel.updateTime(uiState.timeHour, m.coerceIn(0, 59))
                            },
                            label = "Minute (0-59)",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = "Recurring Days (leave unselected for daily):",
                        style = MaterialTheme.typography.labelMedium
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            Calendar.SUNDAY to "Sun",
                            Calendar.MONDAY to "Mon",
                            Calendar.TUESDAY to "Tue",
                            Calendar.WEDNESDAY to "Wed",
                            Calendar.THURSDAY to "Thu",
                            Calendar.FRIDAY to "Fri",
                            Calendar.SATURDAY to "Sat"
                        ).forEach { (dayInt, dayName) ->
                            FilterChip(
                                selected = uiState.timeDaysOfWeek.contains(dayInt),
                                onClick = { viewModel.toggleTimeDay(dayInt) },
                                label = { Text(dayName) }
                            )
                        }
                    }
                }
            }
        }

        TriggerType.WIFI -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Wi-Fi Configuration",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextFieldWrapper(
                        value = uiState.wifiSsid,
                        onValueChange = { viewModel.updateWifiTrigger(it, uiState.wifiIsConnected) },
                        label = "Network Name / SSID (leave empty for any Wi-Fi)",
                        placeholder = "e.g. Home_Wi-Fi_5G"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SelectableCard(
                            title = "When Connecting",
                            subtitle = "Joined network",
                            icon = Icons.Default.Wifi,
                            isSelected = uiState.wifiIsConnected,
                            onClick = { viewModel.updateWifiTrigger(uiState.wifiSsid, true) },
                            modifier = Modifier.weight(1f)
                        )

                        SelectableCard(
                            title = "When Disconnecting",
                            subtitle = "Left network",
                            icon = Icons.Default.WifiOff,
                            isSelected = !uiState.wifiIsConnected,
                            onClick = { viewModel.updateWifiTrigger(uiState.wifiSsid, false) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        TriggerType.BLUETOOTH -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Bluetooth Configuration",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextFieldWrapper(
                        value = uiState.bluetoothDeviceName,
                        onValueChange = { viewModel.updateBluetoothTrigger(it, uiState.bluetoothIsConnected) },
                        label = "Device Name (leave empty for any Bluetooth)",
                        placeholder = "e.g. Car Audio, Sony XM5"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SelectableCard(
                            title = "When Connected",
                            subtitle = "Device connected",
                            icon = Icons.Default.BluetoothConnected,
                            isSelected = uiState.bluetoothIsConnected,
                            onClick = { viewModel.updateBluetoothTrigger(uiState.bluetoothDeviceName, true) },
                            modifier = Modifier.weight(1f)
                        )

                        SelectableCard(
                            title = "When Disconnected",
                            subtitle = "Device disconnected",
                            icon = Icons.Default.BluetoothDisabled,
                            isSelected = !uiState.bluetoothIsConnected,
                            onClick = { viewModel.updateBluetoothTrigger(uiState.bluetoothDeviceName, false) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        TriggerType.BATTERY -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Battery & Power Trigger",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SelectableCard(
                            title = "Power Plugged",
                            subtitle = "Charging starts",
                            icon = Icons.Default.Power,
                            isSelected = uiState.batteryIsCharging == true,
                            onClick = { viewModel.updateBatteryTrigger(uiState.batteryThresholdPercent, true) },
                            modifier = Modifier.weight(1f)
                        )

                        SelectableCard(
                            title = "Power Unplugged",
                            subtitle = "Charging stops",
                            icon = Icons.Default.PowerOff,
                            isSelected = uiState.batteryIsCharging == false,
                            onClick = { viewModel.updateBatteryTrigger(uiState.batteryThresholdPercent, false) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        TriggerType.DEVICE_STATE -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Device Event",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    listOf(
                        DeviceStateType.SCREEN_ON to "Screen Turned On",
                        DeviceStateType.SCREEN_OFF to "Screen Turned Off",
                        DeviceStateType.DEVICE_UNLOCKED to "Phone Unlocked",
                        DeviceStateType.HEADPHONES_PLUGGED to "Headphones Connected",
                        DeviceStateType.HEADPHONES_UNPLUGGED to "Headphones Disconnected",
                        DeviceStateType.AIRPLANE_ON to "Airplane Mode Turned On",
                        DeviceStateType.AIRPLANE_OFF to "Airplane Mode Turned Off"
                    ).forEach { (state, title) ->
                        FilterChip(
                            selected = uiState.deviceStateType == state,
                            onClick = { viewModel.updateDeviceStateTrigger(state) },
                            label = { Text(title) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        TriggerType.NOTIFICATION -> {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                shape = ShapeCard
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Notification Filter",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Matches incoming notifications. Leave fields blank to match any notification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextFieldWrapper(
                        value = uiState.notificationPackage,
                        onValueChange = { viewModel.updateNotificationTrigger(it, uiState.notificationTitleKeyword, uiState.notificationTextKeyword) },
                        label = "App Package Name (optional)",
                        placeholder = "e.g. com.whatsapp"
                    )

                    OutlinedTextFieldWrapper(
                        value = uiState.notificationTitleKeyword,
                        onValueChange = { viewModel.updateNotificationTrigger(uiState.notificationPackage, it, uiState.notificationTextKeyword) },
                        label = "Title Keyword (optional)",
                        placeholder = "e.g. Urgent, Mom"
                    )

                    OutlinedTextFieldWrapper(
                        value = uiState.notificationTextKeyword,
                        onValueChange = { viewModel.updateNotificationTrigger(uiState.notificationPackage, uiState.notificationTitleKeyword, it) },
                        label = "Content Keyword (optional)",
                        placeholder = "e.g. OTP, code, reminder"
                    )
                }
            }
        }
        else -> {}
    }
}

// ═══════════════════════════════════════════════════════════════
// STEP 3: Configure Actions
// ═══════════════════════════════════════════════════════════════

@Composable
private fun Step3ConfigureActions(
    viewModel: CreateEditViewModel,
    uiState: com.example.automations.ui.viewmodel.CreateEditUiState
) {
    Text(
        text = "What should your phone do?",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Select the actions to run when this automation triggers. You can combine multiple actions.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // Action 1: Sound Mode
    ActionCard(
        title = "Change Sound Mode",
        subtitle = "Set ringtone to Silent, Vibrate, or Ring",
        icon = Icons.Default.VolumeUp,
        isEnabled = uiState.actionSoundEnabled,
        onToggle = { viewModel.setActionSoundEnabled(it) }
    ) {
        if (uiState.actionSoundEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectableCard(
                    title = "Silent",
                    subtitle = "Mute sounds",
                    icon = Icons.AutoMirrored.Filled.VolumeOff,
                    isSelected = uiState.soundMode == SoundMode.SILENT,
                    onClick = { viewModel.updateSoundMode(SoundMode.SILENT) },
                    modifier = Modifier.weight(1f)
                )

                SelectableCard(
                    title = "Vibrate",
                    subtitle = "Vibrate only",
                    icon = Icons.Default.Vibration,
                    isSelected = uiState.soundMode == SoundMode.VIBRATE,
                    onClick = { viewModel.updateSoundMode(SoundMode.VIBRATE) },
                    modifier = Modifier.weight(1f)
                )

                SelectableCard(
                    title = "Ring",
                    subtitle = "Normal ring",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    isSelected = uiState.soundMode == SoundMode.RING,
                    onClick = { viewModel.updateSoundMode(SoundMode.RING) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Action 2: Notification
    ActionCard(
        title = "Show Notification",
        subtitle = "Display a banner message on phone",
        icon = Icons.Default.Notifications,
        isEnabled = uiState.actionNotificationEnabled,
        onToggle = { viewModel.setActionNotification(it) }
    ) {
        if (uiState.actionNotificationEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextFieldWrapper(
                    value = uiState.notificationTitle,
                    onValueChange = { viewModel.setActionNotification(true, title = it) },
                    label = "Notification Title"
                )
                OutlinedTextFieldWrapper(
                    value = uiState.notificationMessage,
                    onValueChange = { viewModel.setActionNotification(true, message = it) },
                    label = "Notification Message"
                )
            }
        }
    }

    // Action 3: Non-blocking Delay
    ActionCard(
        title = "Wait A Moment (Delay)",
        subtitle = "Wait before completing action",
        icon = Icons.Default.Timer,
        isEnabled = uiState.actionDelayEnabled,
        onToggle = { viewModel.setActionDelay(it) }
    ) {
        if (uiState.actionDelayEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Wait ${uiState.delaySeconds} seconds",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = uiState.delaySeconds.toFloat(),
                    onValueChange = { viewModel.setActionDelay(true, it.toInt()) },
                    valueRange = 1f..60f,
                    steps = 58
                )
            }
        }
    }

    // Action 4: Phone Calls
    ActionCard(
        title = "Phone Call",
        subtitle = "Open dialer or place direct phone call",
        icon = Icons.Default.Phone,
        isEnabled = uiState.actionCallEnabled,
        onToggle = { viewModel.setActionCall(it) }
    ) {
        if (uiState.actionCallEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectableCard(
                        title = "Open Dialer",
                        subtitle = "Pre-fill number",
                        icon = Icons.Default.Phone,
                        isSelected = uiState.callSubType == CallSubType.OPEN_DIALER,
                        onClick = { viewModel.setActionCall(true, CallSubType.OPEN_DIALER) },
                        modifier = Modifier.weight(1f)
                    )
                    SelectableCard(
                        title = "Direct Call",
                        subtitle = "Calls instantly",
                        icon = Icons.Default.Call,
                        isSelected = uiState.callSubType == CallSubType.DIRECT_CALL,
                        onClick = { viewModel.setActionCall(true, CallSubType.DIRECT_CALL) },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextFieldWrapper(
                    value = uiState.callPhoneNumber,
                    onValueChange = { viewModel.setActionCall(true, phoneNumber = it) },
                    label = "Phone Number",
                    placeholder = "+1234567890"
                )
            }
        }
    }

    // Action 5: SMS Text Messaging
    ActionCard(
        title = "SMS Text Message",
        subtitle = "Compose or send SMS text message",
        icon = Icons.Default.Message,
        isEnabled = uiState.actionSmsEnabled,
        onToggle = { viewModel.setActionSms(it) }
    ) {
        if (uiState.actionSmsEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectableCard(
                        title = "Open Composer",
                        subtitle = "Pre-fill SMS app",
                        icon = Icons.Default.Message,
                        isSelected = uiState.smsSubType == SmsSubType.COMPOSE,
                        onClick = { viewModel.setActionSms(true, SmsSubType.COMPOSE) },
                        modifier = Modifier.weight(1f)
                    )
                    SelectableCard(
                        title = "Send Direct",
                        subtitle = "Sends SMS in background",
                        icon = Icons.AutoMirrored.Filled.Send,
                        isSelected = uiState.smsSubType == SmsSubType.DIRECT_SEND,
                        onClick = { viewModel.setActionSms(true, SmsSubType.DIRECT_SEND) },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextFieldWrapper(
                    value = uiState.smsPhoneNumber,
                    onValueChange = { viewModel.setActionSms(true, phoneNumber = it) },
                    label = "Recipient Phone Number",
                    placeholder = "+1234567890"
                )
                OutlinedTextFieldWrapper(
                    value = uiState.smsMessage,
                    onValueChange = { viewModel.setActionSms(true, message = it) },
                    label = "Message Body",
                    placeholder = "I am on my way!"
                )
            }
        }
    }

    // Action 6: Messaging Apps
    ActionCard(
        title = "Chat & Social Messaging",
        subtitle = "Send message via WhatsApp, Signal, or Share Sheet",
        icon = Icons.Default.Chat,
        isEnabled = uiState.actionMessageAppEnabled,
        onToggle = { viewModel.setActionMessageApp(it) }
    ) {
        if (uiState.actionMessageAppEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        MessageAppType.WHATSAPP to "WhatsApp",
                        MessageAppType.SIGNAL to "Signal",
                        MessageAppType.SHARE_SHEET to "Share Sheet"
                    ).forEach { (plat, label) ->
                        FilterChip(
                            selected = uiState.messageAppType == plat,
                            onClick = { viewModel.setActionMessageApp(true, appType = plat) },
                            label = { Text(label) }
                        )
                    }
                }
                if (uiState.messageAppType != MessageAppType.SHARE_SHEET) {
                    OutlinedTextFieldWrapper(
                        value = uiState.messageAppRecipient,
                        onValueChange = { viewModel.setActionMessageApp(true, recipient = it) },
                        label = "Recipient (phone number or ID)",
                        placeholder = "+1234567890"
                    )
                }
                OutlinedTextFieldWrapper(
                    value = uiState.messageAppText,
                    onValueChange = { viewModel.setActionMessageApp(true, text = it) },
                    label = "Message Text"
                )
            }
        }
    }

    // Action 7: Launch App / URL / Settings
    ActionCard(
        title = "Open App, Link, or Settings",
        subtitle = "Launch target package, browser URL, or device page",
        icon = Icons.Default.Apps,
        isEnabled = uiState.actionLaunchAppEnabled,
        onToggle = { viewModel.setActionLaunchApp(it) }
    ) {
        if (uiState.actionLaunchAppEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextFieldWrapper(
                    value = uiState.launchAppPackage,
                    onValueChange = { viewModel.setActionLaunchApp(true, targetPackage = it) },
                    label = "App Package Name (optional)",
                    placeholder = "e.g. com.spotify.music"
                )
                OutlinedTextFieldWrapper(
                    value = uiState.launchAppUrl,
                    onValueChange = { viewModel.setActionLaunchApp(true, url = it) },
                    label = "Web URL or Deep Link (optional)",
                    placeholder = "https://maps.google.com"
                )
                OutlinedTextFieldWrapper(
                    value = uiState.launchAppSettingsAction,
                    onValueChange = { viewModel.setActionLaunchApp(true, settingsAction = it) },
                    label = "Settings Action (optional)",
                    placeholder = "android.settings.SETTINGS"
                )
            }
        }
    }

    // Action 8: Accessibility Global Navigation
    ActionCard(
        title = "Global Navigation Actions",
        subtitle = "Simulate system keys (Home, Back, Recents, Notifications, Screenshot)",
        icon = Icons.Default.KeyboardArrowRight,
        isEnabled = uiState.actionGlobalNavEnabled,
        onToggle = { viewModel.setActionGlobalNav(it) }
    ) {
        if (uiState.actionGlobalNavEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    GlobalActionType.HOME to "Home",
                    GlobalActionType.BACK to "Back",
                    GlobalActionType.RECENTS to "Recents",
                    GlobalActionType.NOTIFICATIONS to "Notifications",
                    GlobalActionType.SCREENSHOT to "Screenshot"
                ).forEach { (act, label) ->
                    FilterChip(
                        selected = uiState.globalNavAction == act,
                        onClick = { viewModel.setActionGlobalNav(true, act) },
                        label = { Text(label) }
                    )
                }
            }
        }
    }

    // Action 9: Accessibility Gestures
    ActionCard(
        title = "Screen Touch Gesture",
        subtitle = "Automate screen taps, double taps, or swipes via Accessibility",
        icon = Icons.Default.TouchApp,
        isEnabled = uiState.actionGestureEnabled,
        onToggle = { viewModel.setActionGesture(it) }
    ) {
        if (uiState.actionGestureEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        GestureType.TAP to "Tap",
                        GestureType.DOUBLE_TAP to "Double Tap",
                        GestureType.LONG_PRESS to "Long Press",
                        GestureType.SWIPE to "Swipe Up"
                    ).forEach { (type, label) ->
                        FilterChip(
                            selected = uiState.gestureType == type,
                            onClick = { viewModel.setActionGesture(true, type = type) },
                            label = { Text(label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("X Position: ${uiState.gestureStartX.toInt()}", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = uiState.gestureStartX,
                            onValueChange = { viewModel.setActionGesture(true, startX = it) },
                            valueRange = 0f..1080f
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Y Position: ${uiState.gestureStartY.toInt()}", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = uiState.gestureStartY,
                            onValueChange = { viewModel.setActionGesture(true, startY = it) },
                            valueRange = 0f..2400f
                        )
                    }
                }
            }
        }
    }

    // Action 10: Volume Control
    ActionCard(
        title = "Adjust Volume",
        subtitle = "Set exact volume percentage for media, ring, or alarm",
        icon = Icons.Default.VolumeUp,
        isEnabled = uiState.actionVolumeEnabled,
        onToggle = { viewModel.setActionVolume(it) }
    ) {
        if (uiState.actionVolumeEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        VolumeStreamType.MEDIA to "Media",
                        VolumeStreamType.RING to "Ring",
                        VolumeStreamType.ALARM to "Alarm",
                        VolumeStreamType.NOTIFICATION to "Notification"
                    ).forEach { (stream, label) ->
                        FilterChip(
                            selected = uiState.volumeStreamType == stream,
                            onClick = { viewModel.setActionVolume(true, streamType = stream) },
                            label = { Text(label) }
                        )
                    }
                }
                Text("Volume Level: ${uiState.volumePercent}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = uiState.volumePercent.toFloat(),
                    onValueChange = { viewModel.setActionVolume(true, percent = it.toInt()) },
                    valueRange = 0f..100f,
                    steps = 19
                )
            }
        }
    }

    // Action 11: Vibration
    ActionCard(
        title = "Haptic Vibration",
        subtitle = "Trigger custom vibration duration on device",
        icon = Icons.Default.Vibration,
        isEnabled = uiState.actionVibrateEnabled,
        onToggle = { viewModel.setActionVibrate(it) }
    ) {
        if (uiState.actionVibrateEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Duration: ${uiState.vibrationDurationMs} ms", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = uiState.vibrationDurationMs.toFloat(),
                    onValueChange = { viewModel.setActionVibrate(true, durationMs = it.toLong()) },
                    valueRange = 100f..2000f,
                    steps = 18
                )
            }
        }
    }

    // Action 12: Sound Playback
    ActionCard(
        title = "Play Ringtone or Alert",
        subtitle = "Play system alert tone, ringtone, or alarm sound",
        icon = Icons.Default.AudioFile,
        isEnabled = uiState.actionPlaySoundEnabled,
        onToggle = { viewModel.setActionPlaySound(it) }
    ) {
        if (uiState.actionPlaySoundEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    SoundPlayType.NOTIFICATION to "Notification Tone",
                    SoundPlayType.RINGTONE to "Phone Ringtone",
                    SoundPlayType.ALARM to "Alarm Tone"
                ).forEach { (type, label) ->
                    FilterChip(
                        selected = uiState.soundPlayType == type,
                        onClick = { viewModel.setActionPlaySound(true, soundType = type) },
                        label = { Text(label) }
                    )
                }
            }
        }
    }

    // Action 13: Alarm or Timer
    ActionCard(
        title = "Alarms & Timers",
        subtitle = "Set alarm clock or start countdown timer",
        icon = Icons.Default.Alarm,
        isEnabled = uiState.actionAlarmClockEnabled,
        onToggle = { viewModel.setActionAlarmClock(it) }
    ) {
        if (uiState.actionAlarmClockEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectableCard(
                        title = "Alarm Clock",
                        subtitle = "Specific time",
                        icon = Icons.Default.Alarm,
                        isSelected = uiState.alarmSubType == AlarmClockSubType.SET_ALARM,
                        onClick = { viewModel.setActionAlarmClock(true, AlarmClockSubType.SET_ALARM) },
                        modifier = Modifier.weight(1f)
                    )
                    SelectableCard(
                        title = "Timer",
                        subtitle = "Countdown seconds",
                        icon = Icons.Default.Timer,
                        isSelected = uiState.alarmSubType == AlarmClockSubType.SET_TIMER,
                        onClick = { viewModel.setActionAlarmClock(true, AlarmClockSubType.SET_TIMER) },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextFieldWrapper(
                    value = uiState.alarmMessage,
                    onValueChange = { viewModel.setActionAlarmClock(true, message = it) },
                    label = "Alarm / Timer Label",
                    placeholder = "e.g. Leave home"
                )
            }
        }
    }

    // Action 14: Show Toast
    ActionCard(
        title = "Popup Toast Message",
        subtitle = "Show brief on-screen toast popup",
        icon = Icons.Default.LiveHelp,
        isEnabled = uiState.actionShowToastEnabled,
        onToggle = { viewModel.setActionToast(it) }
    ) {
        if (uiState.actionShowToastEnabled) {
            OutlinedTextFieldWrapper(
                value = uiState.toastMessage,
                onValueChange = { viewModel.setActionToast(true, it) },
                label = "Toast Message",
                placeholder = "Automation executed successfully!"
            )
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        elevation = 1.dp,
        shape = ShapeCard
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBadge(
                        icon = icon,
                        size = 40.dp,
                        iconSize = 20.dp,
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        iconColor = MaterialTheme.colorScheme.primary,
                        shape = ShapeSmall
                    )
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(
                    checked = isEnabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            if (isEnabled) {
                content()
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// STEP 4: Configure Conditions (Optional)
// ═══════════════════════════════════════════════════════════════

@Composable
private fun Step4ConfigureConditions(
    viewModel: CreateEditViewModel,
    uiState: com.example.automations.ui.viewmodel.CreateEditUiState
) {
    Text(
        text = "Only do this if… (Optional)",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "Add conditions to limit when this runs. If you add multiple conditions, all must match.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        elevation = 1.dp,
        shape = ShapeCard
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Days of week
            Text("1. Specific days of the week:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    Calendar.SUNDAY to "Sun",
                    Calendar.MONDAY to "Mon",
                    Calendar.TUESDAY to "Tue",
                    Calendar.WEDNESDAY to "Wed",
                    Calendar.THURSDAY to "Thu",
                    Calendar.FRIDAY to "Fri",
                    Calendar.SATURDAY to "Sat"
                ).forEach { (dayInt, dayName) ->
                    FilterChip(
                        selected = uiState.conditionDaysOfWeek.contains(dayInt),
                        onClick = { viewModel.toggleConditionDay(dayInt) },
                        label = { Text(dayName) }
                    )
                }
            }

            SpacedDivider()

            // Time window
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("2. Time window", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Only run between certain hours", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = uiState.conditionHasTimeRange,
                    onCheckedChange = { viewModel.setConditionTimeRange(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            SpacedDivider()

            // Charging
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("3. Charging state", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Only run while the phone is plugged in", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = uiState.conditionHasCharging,
                    onCheckedChange = { viewModel.setConditionCharging(it, true) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            SpacedDivider()

            // Wi-Fi
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("4. Wi-Fi connected", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Only run while connected to Wi-Fi", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = uiState.conditionHasWifi,
                    onCheckedChange = { viewModel.setConditionWifi(it, true) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }

            SpacedDivider()

            // Screen State Condition
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("5. Screen state condition", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Only run when screen is turned ${if (uiState.conditionScreenOn) "ON" else "OFF"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = uiState.conditionHasScreen,
                    onCheckedChange = { viewModel.setConditionScreen(it, uiState.conditionScreenOn) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
            if (uiState.conditionHasScreen) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.conditionScreenOn,
                        onClick = { viewModel.setConditionScreen(true, screenOn = true) },
                        label = { Text("Screen is ON") }
                    )
                    FilterChip(
                        selected = !uiState.conditionScreenOn,
                        onClick = { viewModel.setConditionScreen(true, screenOn = false) },
                        label = { Text("Screen is OFF") }
                    )
                }
            }

            SpacedDivider()

            // Location Condition
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("6. Location area condition", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Only run if phone is currently ${if (uiState.conditionLocationInside) "inside" else "outside"} area", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = uiState.conditionHasLocation,
                    onCheckedChange = { viewModel.setConditionLocation(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
            if (uiState.conditionHasLocation) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.conditionLocationInside,
                        onClick = { viewModel.setConditionLocation(true, isInside = true) },
                        label = { Text("Inside area") }
                    )
                    FilterChip(
                        selected = !uiState.conditionLocationInside,
                        onClick = { viewModel.setConditionLocation(true, isInside = false) },
                        label = { Text("Outside area") }
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// STEP 5: Review & Save
// ═══════════════════════════════════════════════════════════════

@Composable
private fun Step5ReviewAndSave(
    viewModel: CreateEditViewModel,
    uiState: com.example.automations.ui.viewmodel.CreateEditUiState
) {
    var showAdvanced by remember { mutableStateOf(false) }

    Text(
        text = "Review & Save",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )

    // Summary Card
    TonalCard(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCard,
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // WHEN
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("WHEN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(uiState.getWhenSummary(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { viewModel.goToStep(1) }) {
                    Text("Edit")
                }
            }

            SpacedDivider()

            // ONLY IF
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ONLY IF", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(uiState.getConditionsSummary(), style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = { viewModel.goToStep(4) }) {
                    Text("Edit")
                }
            }

            SpacedDivider()

            // THEN
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("THEN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(uiState.getThenSummary(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { viewModel.goToStep(3) }) {
                    Text("Edit")
                }
            }
        }
    }

    // Name input
    OutlinedTextFieldWrapper(
        value = uiState.name,
        onValueChange = { viewModel.updateName(it) },
        label = "Automation Name",
        placeholder = "e.g. Arrive Home, Work Focus",
        leadingIcon = {
            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null)
        }
    )

    // Collapsible Advanced Settings
    ExpandableSection(
        title = "Advanced Options",
        leadingIcon = Icons.Default.Tune,
        initiallyExpanded = false,
        onToggle = { showAdvanced = !showAdvanced }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SpacedDivider()

            // Cooldown
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cooldown between triggers", style = MaterialTheme.typography.bodyMedium)
                Text("${uiState.cooldownMinutes} min", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            Text(
                text = "Prevents repeated runs if the phone triggers repeatedly in a short period.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(5, 10, 15, 30, 60).forEach { mins ->
                    FilterChip(
                        selected = uiState.cooldownMinutes == mins,
                        onClick = { viewModel.updateCooldown(mins) },
                        label = { Text("${mins}m") }
                    )
                }
            }

            SpacedDivider()

            // Enable Immediately
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Turn on immediately", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("Starts listening as soon as saved", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = uiState.isEnabled,
                    onCheckedChange = { viewModel.updateEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        }
    }
}

@Composable
private fun SelectableCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SelectableOptionCard(
        title = title,
        subtitle = subtitle,
        icon = icon,
        isSelected = isSelected,
        onClick = onClick,
        modifier = modifier
    )
}