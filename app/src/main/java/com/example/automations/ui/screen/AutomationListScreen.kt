package com.example.automations.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automations.data.local.entity.ExecutionHistoryEntity
import com.example.automations.domain.model.*
import com.example.automations.ui.component.*
import com.example.automations.ui.theme.*
import com.example.automations.ui.viewmodel.AutomationListViewModel
import com.example.automations.util.AutomationSummaryHelper
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationListScreen(
    viewModel: AutomationListViewModel,
    onNavigateToCreate: () -> Unit,
    onNavigateToCreateWithAi: () -> Unit,
    onNavigateToEdit: (String) -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToPermissions: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var automationToDelete by remember { mutableStateOf<Automation?>(null) }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUserMessage()
        }
    }

    if (automationToDelete != null) {
        AlertDialog(
            onDismissRequest = { automationToDelete = null },
            title = { Text("Delete Automation") },
            text = { Text("Are you sure you want to delete '${automationToDelete?.name}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        automationToDelete?.let { viewModel.deleteAutomation(it) }
                        automationToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { automationToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val hasPermissionWarning = remember(uiState.automations) {
        uiState.automations.any { it.status == AutomationStatus.PERMISSION_REQUIRED }
    }

    Scaffold(
        topBar = {
            val activeCount = uiState.automations.count { it.isEnabled }
            val subtitleText = if (uiState.automations.isEmpty()) {
                "Make your phone work automatically"
            } else {
                "$activeCount active of ${uiState.automations.size}"
            }
            HudTopBar(
                title = "Automations",
                subtitle = subtitleText,
                actions = {
                    HudIconBoxButton(
                        icon = Icons.Default.History,
                        contentDescription = "Execution History",
                        onClick = onNavigateToHistory,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HudIconBoxButton(
                        icon = Icons.Default.Security,
                        contentDescription = "Permission Status",
                        onClick = onNavigateToPermissions,
                        tint = if (hasPermissionWarning) MaterialTheme.colorScheme.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCreateWithAi,
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "AI Create") },
                text = { Text("Create with AI") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = ShapeFull,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        HudBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                uiState.isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                uiState.automations.isEmpty() -> {
                    EmptyAutomationView(
                        modifier = Modifier.align(Alignment.Center),
                        onCreateClick = onNavigateToCreate,
                        onCreateWithAiClick = onNavigateToCreateWithAi
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Permission warning banner
                        if (hasPermissionWarning) {
                            item {
                                InfoBanner(
                                    message = "Some automations need permissions to work. Tap to fix.",
                                    variant = BannerVariant.Warning,
                                    action = {
                                        TextButton(onClick = onNavigateToPermissions) {
                                            Text("Fix Permissions", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                )
                            }
                        }

                        // AI Create Promo Card — Futuristic Holographic Gradient
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onNavigateToCreateWithAi),
                                shape = ShapeCard,
                                border = BorderStroke(
                                    1.dp,
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                                        )
                                    )
                                ),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                                )
                                            )
                                        )
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        IconBadge(
                                            icon = Icons.Default.AutoAwesome,
                                            size = 48.dp,
                                            iconSize = 24.dp,
                                            backgroundColor = MaterialTheme.colorScheme.primary,
                                            iconColor = MaterialTheme.colorScheme.onPrimary,
                                            shape = ShapeMedium
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "Create with AI",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Describe in plain words and Gemini will configure it.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        items(uiState.automations, key = { it.id }) { automation ->
                            AutomationCard(
                                automation = automation,
                                onToggleEnabled = { viewModel.toggleEnabled(automation) },
                                onRunNow = { viewModel.runNow(automation) },
                                onEdit = { onNavigateToEdit(automation.id) },
                                onDuplicate = { viewModel.duplicateAutomation(automation) },
                                onDelete = { automationToDelete = automation },
                                onFixPermission = onNavigateToPermissions
                            )
                        }
                        item {
                            Spacer(modifier = Modifier.height(88.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutomationCard(
    automation: Automation,
    onToggleEnabled: () -> Unit,
    onRunNow: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onFixPermission: () -> Unit
) {
    val statusVariant = when (automation.status) {
        AutomationStatus.ACTIVE -> StatusVariant.Active
        AutomationStatus.DISABLED -> StatusVariant.Disabled
        AutomationStatus.PERMISSION_REQUIRED -> StatusVariant.Warning
        AutomationStatus.ERROR -> StatusVariant.Error
    }

    val triggerIcon = when (automation.trigger.type) {
        TriggerType.GEOFENCE -> Icons.Default.LocationOn
        TriggerType.TIME -> Icons.Default.Schedule
        TriggerType.WIFI -> Icons.Default.Wifi
        TriggerType.BLUETOOTH -> Icons.Default.Bluetooth
        TriggerType.BATTERY -> Icons.Default.BatteryChargingFull
        TriggerType.DEVICE_STATE -> Icons.Default.Smartphone
        TriggerType.NOTIFICATION -> Icons.Default.NotificationsActive
        else -> Icons.Default.Bolt
    }

    val cardBorderColor = when {
        automation.status == AutomationStatus.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        automation.status == AutomationStatus.PERMISSION_REQUIRED -> MaterialTheme.colorScheme.warning.copy(alpha = 0.5f)
        automation.isEnabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ShapeCard,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Name + Status badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = automation.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusChip(
                    text = automation.status.displayName,
                    variant = statusVariant
                )
            }

            // Plain-English sentence summary
            val plainEnglishSummary = AutomationSummaryHelper.getFullSentenceSummary(automation)
            TonalCard(
                modifier = Modifier.fillMaxWidth(),
                shape = ShapeMedium,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconBadge(
                        icon = triggerIcon,
                        size = 36.dp,
                        iconSize = 18.dp,
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        iconColor = MaterialTheme.colorScheme.primary,
                        shape = ShapeSmall
                    )
                    Text(
                        text = plainEnglishSummary,
                        style = PlainEnglishStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Conditions summary if any
            if (automation.conditions.isNotEmpty()) {
                val conditionsSummary = AutomationSummaryHelper.getConditionsDescription(automation.conditions)
                Text(
                    text = conditionsSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Last Triggered info
            val lastTriggerText = automation.lastTriggeredAt?.let {
                val sdf = SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault())
                "Last ran: ${sdf.format(Date(it))}"
            } ?: "Never ran"

            Text(
                text = lastTriggerText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Error/Permission banner
            if (automation.status == AutomationStatus.PERMISSION_REQUIRED || automation.status == AutomationStatus.ERROR) {
                automation.lastErrorMessage?.let { err ->
                    InfoBanner(
                        message = err,
                        variant = if (automation.status == AutomationStatus.PERMISSION_REQUIRED) BannerVariant.Warning else BannerVariant.Error,
                        action = {
                            if (automation.status == AutomationStatus.PERMISSION_REQUIRED) {
                                TextButton(onClick = onFixPermission) {
                                    Text("Fix", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    )
                }
            }

            SpacedDivider(verticalPadding = 4.dp)

            // Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Switch(
                        checked = automation.isEnabled,
                        onCheckedChange = { onToggleEnabled() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                    Text(
                        text = if (automation.isEnabled) "On" else "Off",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Run Now
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clickable(onClick = onRunNow),
                        shape = ShapeSmall,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = "Run Now",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                "RUN",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Duplicate
                    HudIconBoxButton(
                        icon = Icons.Default.ContentCopy,
                        contentDescription = "Duplicate",
                        onClick = onDuplicate,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )

                    // Edit
                    HudIconBoxButton(
                        icon = Icons.Default.Edit,
                        contentDescription = "Edit",
                        onClick = onEdit,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )

                    // Delete
                    HudIconBoxButton(
                        icon = Icons.Default.Delete,
                        contentDescription = "Delete",
                        onClick = onDelete,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyAutomationView(
    modifier: Modifier = Modifier,
    onCreateClick: () -> Unit,
    onCreateWithAiClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        val ringPrimary = MaterialTheme.colorScheme.primary
        val ringSecondary = MaterialTheme.colorScheme.secondary
        Box(
            modifier = Modifier
                .size(136.dp)
                .drawBehind {
                    drawCircle(
                        color = ringPrimary.copy(alpha = 0.22f),
                        radius = size.minDimension * 0.48f,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    drawCircle(
                        color = ringSecondary.copy(alpha = 0.16f),
                        radius = size.minDimension * 0.39f,
                        style = Stroke(width = 1.dp.toPx())
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            IconBadge(
                icon = Icons.Default.AutoAwesome,
                size = 84.dp,
                iconSize = 40.dp,
                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                iconColor = MaterialTheme.colorScheme.primary,
                shape = ShapeCircle
            )
        }
        Text(
            text = "No automations yet",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Text(
            text = "Create automations using Google Gemini AI in plain English, or build one manually step-by-step.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onCreateWithAiClick,
                shape = ShapeSmall,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Create with AI", style = MaterialTheme.typography.labelLarge)
                }
            }

            OutlinedButton(
                onClick = onCreateClick,
                shape = ShapeSmall,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Manual", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}