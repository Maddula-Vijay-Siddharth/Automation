package com.example.automations.ui.screen

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.automations.ui.component.*
import com.example.automations.ui.theme.*
import com.example.automations.ui.viewmodel.PermissionViewModel
import com.example.automations.util.PermissionHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionStatusScreen(
    viewModel: PermissionViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Launchers for system runtime permissions
    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.checkPermissions()
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.checkPermissions()
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.checkPermissions()
    }

    // Auto-refresh on resume / re-entry
    LaunchedEffect(Unit) {
        viewModel.checkPermissions()
    }

    LaunchedEffect(uiState.message) {
        uiState.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            HudTopBar(
                title = "App Setup & Permissions",
                subtitle = "Ensure your phone allows automations to run smoothly",
                onBackClick = onNavigateBack,
                actions = {
                    HudIconBoxButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        onClick = { viewModel.checkPermissions() },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        HudBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val checks = buildList {
                    add(uiState.hasFineLocation)
                    add(uiState.hasBackgroundLocation)
                    add(uiState.hasDndAccess)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(uiState.hasPostNotifications)
                    add(uiState.hasAccessibilityService)
                    add(uiState.hasNotificationListenerAccess)
                    add(uiState.hasCallPhone)
                    add(uiState.hasSendSms)
                }
                val grantedCount = checks.count { it }
                val totalCount = checks.size
                val readiness = if (totalCount > 0) grantedCount.toFloat() / totalCount else 1f

                TonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ShapeCard,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SYSTEM READINESS",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusChip(
                                text = "$grantedCount / $totalCount Ready",
                                variant = if (grantedCount == totalCount) StatusVariant.Success else StatusVariant.Warning
                            )
                        }
                        LinearProgressIndicator(
                            progress = { readiness },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = if (grantedCount == totalCount) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }

                SectionHeader(title = "Required Features")

            // 1. Foreground Location
            PermissionCard(
                title = "Location Access",
                description = "Used to detect places you define (like Home or Work) and trigger automations.",
                isGranted = uiState.hasFineLocation,
                buttonText = "Allow Location",
                onGrantClick = {
                    locationLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                }
            )

            // 2. Background Location
            PermissionCard(
                title = "Background Location (\"Allow all the time\")",
                description = "Allows your automations to trigger even when your phone is in your pocket or the screen is turned off.",
                isGranted = uiState.hasBackgroundLocation,
                buttonText = "Allow in Background",
                onGrantClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else {
                        context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                    }
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                }
            )

            // 3. Do Not Disturb (DND) / Sound Modification
            PermissionCard(
                title = "Sound & Volume Control",
                description = "Allows the app to change your phone's sound mode between Silent, Vibrate, and Ring.",
                isGranted = uiState.hasDndAccess,
                buttonText = "Allow Sound Control",
                onGrantClick = {
                    context.startActivity(PermissionHelper.getNotificationPolicySettingsIntent())
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getNotificationPolicySettingsIntent())
                }
            )

            // 4. Notifications
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionCard(
                    title = "Notifications",
                    description = "Informs you when an automation triggers or if an action was skipped.",
                    isGranted = uiState.hasPostNotifications,
                    buttonText = "Allow Notifications",
                    onGrantClick = {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    onSettingsClick = {
                        context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                    }
                )
            }

            // 5. Accessibility Service
            PermissionCard(
                title = "Accessibility Service",
                description = "Required to detect when apps open or close, perform screen gestures (taps/swipes), and execute Back/Home navigation.",
                isGranted = uiState.hasAccessibilityService,
                buttonText = "Enable Accessibility",
                onGrantClick = {
                    context.startActivity(PermissionHelper.getAccessibilitySettingsIntent())
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getAccessibilitySettingsIntent())
                }
            )

            // 6. Notification Access (NotificationListener)
            PermissionCard(
                title = "Notification Access",
                description = "Required to trigger automations when incoming notifications arrive from selected messaging and other apps.",
                isGranted = uiState.hasNotificationListenerAccess,
                buttonText = "Enable Notification Access",
                onGrantClick = {
                    context.startActivity(PermissionHelper.getNotificationListenerSettingsIntent())
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getNotificationListenerSettingsIntent())
                }
            )

            // 7. Phone Calls
            PermissionCard(
                title = "Phone Calls (Direct Call)",
                description = "Allows automations to place direct outbound phone calls. (Not needed for opening dialer)",
                isGranted = uiState.hasCallPhone,
                buttonText = "Allow Calls",
                onGrantClick = {
                    context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                }
            )

            // 8. SMS (Direct Send)
            PermissionCard(
                title = "SMS (Direct Send)",
                description = "Allows automations to send text messages automatically. (Not needed for composing in SMS app)",
                isGranted = uiState.hasSendSms,
                buttonText = "Allow SMS",
                onGrantClick = {
                    context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                },
                onSettingsClick = {
                    context.startActivity(PermissionHelper.getAppSettingsIntent(context))
                }
            )

            SpacedDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Background & Boot Reliability Information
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconBadge(
                            icon = Icons.Default.RestartAlt,
                            size = 40.dp,
                            iconSize = 20.dp,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            iconColor = MaterialTheme.colorScheme.primary,
                            shape = ShapeSmall
                        )
                        Text(
                            text = "Automatic Restart Reliability",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Your automations are saved securely on your phone. Whenever your phone restarts, your active automations are automatically restored.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HudActionButton(
                        text = "Re-sync Active Automations",
                        onClick = { viewModel.reRegisterAllGeofences() },
                        icon = Icons.Default.Sync,
                        enabled = !uiState.isReRegistering,
                        isLoading = uiState.isReRegistering,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}