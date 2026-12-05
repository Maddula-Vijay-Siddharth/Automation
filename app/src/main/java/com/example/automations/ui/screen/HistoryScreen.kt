package com.example.automations.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.automations.data.local.entity.ExecutionHistoryEntity
import com.example.automations.ui.component.*
import com.example.automations.ui.theme.*
import com.example.automations.ui.viewmodel.HistoryViewModel
import com.example.automations.util.AutomationSummaryHelper
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Execution History") },
            text = { Text("Are you sure you want to clear all execution history records?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            HudTopBar(
                title = "Execution History",
                subtitle = "See when your automations ran or were skipped",
                onBackClick = onNavigateBack,
                actions = {
                    if (uiState.records.isNotEmpty()) {
                        HudIconBoxButton(
                            icon = Icons.Default.DeleteSweep,
                            contentDescription = "Clear History",
                            onClick = { showClearDialog = true },
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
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
                uiState.records.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Default.History,
                        title = "No history yet",
                        message = "When an automation runs, is skipped due to conditions, or is ignored due to cooldown, it will appear here.",
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(uiState.records, key = { _, it -> it.id }) { _, record ->
                            HistoryItemCard(record = record)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryItemCard(record: ExecutionHistoryEntity) {
    val sdf = SimpleDateFormat("MMM dd, yyyy  hh:mm:ss a", Locale.getDefault())
    val formattedTime = sdf.format(Date(record.timestamp))
    val displayStatus = AutomationSummaryHelper.formatStatusForDisplay(
        eventStatus = record.eventStatus,
        rejectionReason = record.rejectionReason,
        errorMessage = record.errorMessage
    )
    var showTechDetails by remember { mutableStateOf(false) }

    val statusVariant = when {
        displayStatus.isSuccess -> StatusVariant.Success
        displayStatus.isNeutral -> StatusVariant.Info
        displayStatus.isWarning -> StatusVariant.Warning
        else -> StatusVariant.Error
    }
    val statusIcon = when {
        displayStatus.isSuccess -> Icons.Default.CheckCircle
        displayStatus.isNeutral -> Icons.Default.Timer
        displayStatus.isWarning -> Icons.Default.Block
        else -> Icons.Default.Error
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        elevation = 1.dp,
        shape = ShapeCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Automation Name + Status Chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = record.automationName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                StatusChip(
                    text = displayStatus.title,
                    variant = statusVariant,
                    icon = statusIcon
                )
            }

            // Explanation / Outcome
            displayStatus.explanation?.let { exp ->
                Text(
                    text = exp,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Timestamp + Technical details toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )

                Text(
                    text = if (showTechDetails) "Hide details" else "Technical details",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { showTechDetails = !showTechDetails }
                )
            }

            // Collapsible Technical details
            AnimatedVisibility(visible = showTechDetails) {
                TonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ShapeMedium,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TechnicalDetailRow(label = "Event type", value = record.triggerType)
                        if (record.actionExecuted.isNotBlank() && record.actionExecuted != "NONE") {
                            TechnicalDetailRow(label = "Action executed", value = record.actionExecuted)
                        }
                        if (record.locationAccuracyMeters != null) {
                            TechnicalDetailRow(label = "GPS accuracy", value = "±${record.locationAccuracyMeters.toInt()}m")
                        }
                        if (!record.errorMessage.isNullOrEmpty()) {
                            TechnicalDetailRow(
                                label = "Error",
                                value = record.errorMessage,
                                valueColor = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TechnicalDetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = TechnicalDetailStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = TechnicalDetailStyle,
            color = valueColor,
            fontWeight = FontWeight.Medium
        )
    }
}